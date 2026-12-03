/*
 * Copyright (C) 2026 TechSure Co., Ltd. All Rights Reserved.
 */
package com.neatlogic.autoexecrunner.api.autoexec;

import com.alibaba.fastjson.JSONObject;
import com.neatlogic.autoexecrunner.asynchronization.threadlocal.TenantContext;
import com.neatlogic.autoexecrunner.asynchronization.threadlocal.UserContext;
import com.neatlogic.autoexecrunner.constvalue.SystemUser;
import com.neatlogic.autoexecrunner.dto.FileTailerVo;
import com.neatlogic.autoexecrunner.common.config.Config;
import com.neatlogic.autoexecrunner.restful.annotation.Input;
import com.neatlogic.autoexecrunner.restful.annotation.Param;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletResponse;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class ExecRToolApiTest {

    @Test
    void shouldKeepIpOptionalForRunnerExecution() throws Exception {
        Method method = ExecRToolApi.class.getMethod("myDoService", com.alibaba.fastjson.JSONObject.class);
        Input input = method.getAnnotation(Input.class);
        Param ipParam = Arrays.stream(input.value())
                .filter(param -> "ip".equals(param.name()))
                .findFirst()
                .orElseThrow();

        Assertions.assertFalse(ipParam.isRequired());
    }

    /** 从真实直执行接口验证作业的整行读取、字节游标和终态补读。 */
    @Test
    void shouldReadJobLinesThroughTailApi(@TempDir Path root) throws Exception {
        Field homeDirectory = Config.class.getDeclaredField("AUTOEXEC_HOME");
        Field bufferLength = Config.class.getDeclaredField("LOGTAIL_BUFLEN");
        homeDirectory.setAccessible(true);
        bufferLength.setAccessible(true);
        Object originalHome = homeDirectory.get(null);
        Object originalLength = bufferLength.get(null);
        TenantContext tenant = TenantContext.init("test");
        UserContext user = UserContext.init(SystemUser.SYSTEM.getUserVo(), "+8:00");
        try {
            homeDirectory.set(null, root.toString());
            bufferLength.set(null, 16L);
            Path path = ExecRToolLog.path("test", 1L);
            var api = new ExecRToolLogTailApi();
            JSONObject request = new JSONObject().fluentPut("auditId", 1L);
            JSONObject missing = (JSONObject) api.myDoService(request);
            Assertions.assertFalse(missing.getBooleanValue("exists"));
            Files.createDirectories(path.getParent());
            String firstBody = "WARN: " + "中文".repeat(32);
            Files.writeString(path, "16:11:03 " + firstBody + "\n16:11:04 \n16:11:05 ------START--[probe] 执行");
            ExecRToolLog.begin(path);
            try {
                JSONObject response = (JSONObject) api.myDoService(request);
                Assertions.assertTrue(response.getBooleanValue("active"));
                var tail = (FileTailerVo) response.get("tail");
                Assertions.assertEquals(1, tail.getLineList().size());
                Assertions.assertEquals(firstBody, tail.getLineList().get(0).getContent());
                Assertions.assertEquals("WARN", tail.getLineList().get(0).getType());
                request.put("logPos", tail.getLogPos());
            } finally {
                ExecRToolLog.end(path);
            }
            JSONObject response = (JSONObject) api.myDoService(request);
            Assertions.assertFalse(response.getBooleanValue("active"));
            var remaining = (FileTailerVo) response.get("tail");
            Assertions.assertEquals(Files.size(path), remaining.getLogPos().longValue());
            Assertions.assertEquals(2, remaining.getLineList().size());
            Assertions.assertEquals("", remaining.getLineList().get(0).getContent());
            Assertions.assertEquals("probe", remaining.getLineList().get(1).getAnchor());
            // 模拟超过读取窗口的日志，确认可从末尾向上翻页并读取文件头。
            List<String> bodies = List.of("第一行-000", "第二行-111", "第三行-222", "第四行-333");
            Files.writeString(path, "16:11:03 " + String.join("\n16:11:04 ", bodies) + "\n");
            request.fluentPut("direction", "down").fluentPut("logPos", -1L);
            JSONObject latest = (JSONObject) api.myDoService(request);
            var lastPage = (FileTailerVo) latest.get("tail");
            Assertions.assertTrue(lastPage.getStartPos() > 0);
            Assertions.assertEquals(bodies.get(3), lastPage.getLineList().get(0).getContent());

            List<String> paged = new ArrayList<>(lastPage.getLineList().stream().map(line -> line.getContent()).toList());
            long startPos = lastPage.getStartPos();
            while (startPos > 0) {
                request.fluentPut("direction", "up").fluentPut("logPos", startPos);
                JSONObject earlier = (JSONObject) api.myDoService(request);
                var previousPage = (FileTailerVo) earlier.get("tail");
                Assertions.assertTrue(previousPage.getStartPos() < startPos);
                paged.addAll(0, previousPage.getLineList().stream().map(line -> line.getContent()).toList());
                startPos = previousPage.getStartPos();
            }
            Assertions.assertEquals(bodies, paged);

            request.fluentPut("direction", "down").fluentPut("logPos", 0L);
            JSONObject beginning = (JSONObject) api.myDoService(request);
            var wholeLog = (FileTailerVo) beginning.get("tail");
            Assertions.assertEquals(bodies, wholeLog.getLineList().stream().map(line -> line.getContent()).toList());

            // 追加发生在下载读取文件之后，首次响应只包含原文件长度。
            var download = new ExecRToolLogDownloadApi();
            byte[] snapshot = Files.readAllBytes(path);
            var firstDownload = new MockHttpServletResponse() {
                @Override
                public void setContentLengthLong(long length) {
                    super.setContentLengthLong(length);
                    Assertions.assertDoesNotThrow(() -> Files.writeString(path, "16:11:06 后续\n", StandardOpenOption.APPEND));
                }
            };
            download.myDoService(request, null, firstDownload);
            Assertions.assertArrayEquals(snapshot, firstDownload.getContentAsByteArray());
            var nextDownload = new MockHttpServletResponse();
            download.myDoService(request, null, nextDownload);
            Assertions.assertArrayEquals(Files.readAllBytes(path), nextDownload.getContentAsByteArray());
            var missingDownload = new MockHttpServletResponse();
            download.myDoService(new JSONObject().fluentPut("auditId", 2L), null, missingDownload);
            Assertions.assertEquals(404, missingDownload.getStatus());
            Assertions.assertEquals(0, missingDownload.getContentAsByteArray().length);
        } finally {
            user.release();
            tenant.release();
            bufferLength.set(null, originalLength);
            homeDirectory.set(null, originalHome);
        }
    }

    /** 进程尚未建文件及仍持有登记时均不可清理，终止后重复清理安全。 */
    @Test
    void shouldRetainActiveLogAndPurgeIdempotently(@TempDir Path root) throws Exception {
        Path path = root.resolve("output.log");
        ExecRToolLog.begin(path);
        try {
            Assertions.assertFalse(ExecRToolLog.purge(path));
            Files.writeString(path, "line");
            Assertions.assertFalse(ExecRToolLog.purge(path));
            Assertions.assertTrue(Files.exists(path));
        } finally {
            ExecRToolLog.end(path);
        }
        Assertions.assertTrue(ExecRToolLog.purge(path));
        Assertions.assertFalse(Files.exists(path));
        Assertions.assertTrue(ExecRToolLog.purge(path));
    }
}
