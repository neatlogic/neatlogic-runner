package com.neatlogic.autoexecrunner.util;

import com.alibaba.fastjson.JSONObject;
import com.neatlogic.autoexecrunner.api.job.node.JobPhaseNodeSubmitWaitInputApi;
import com.neatlogic.autoexecrunner.common.config.Config;
import com.neatlogic.autoexecrunner.common.config.ForbiddenPathTestConfig;
import com.neatlogic.autoexecrunner.exception.core.ApiRuntimeException;
import com.neatlogic.autoexecrunner.exception.core.UserMessageException;
import jnr.constants.platform.OpenFlags;
import jnr.posix.POSIX;
import jnr.posix.POSIXFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 覆盖 Runner 接口的原始路径、消息格式及作业边界。 */
class WaitInputPipeApiTest {
    @TempDir Path root;

    /** 区分真实路径和 URL 编码；验证旧请求及带作业标识的请求。 */
    @Test
    void preservesWireFormatAndChecksWorkRoot() throws Exception {
        Path actualRoot = Files.createDirectories(root.resolve("systems/autoexec/data/job")).toRealPath();
        Path alias = Files.createSymbolicLink(root.resolve("autoexec"), root.resolve("systems/autoexec").toAbsolutePath());
        Path configuredRoot = alias.resolve("data/job");
        Path path = Files.createDirectories(actualRoot.resolve("180/743/458/816/000/5/log/interact_mselect")).resolve("a+b%20.pipe");
        assertEquals(0, new ProcessBuilder("mkfifo", path.toString()).start().waitFor());
        POSIX posix = POSIXFactory.getNativePOSIX();
        int reader = posix.open(path.toString(), OpenFlags.O_RDONLY.intValue() | OpenFlags.O_NONBLOCK.intValue(), 0);
        assertTrue(reader >= 0);
        Field home = Config.class.getDeclaredField("AUTOEXEC_HOME");
        home.setAccessible(true);
        Object previous = home.get(null);
        try {
            home.set(null, configuredRoot.toString());
            JobPhaseNodeSubmitWaitInputApi api = new JobPhaseNodeSubmitWaitInputApi();
            JSONObject params = new JSONObject();
            params.put("pipeFile", configuredRoot.resolve(actualRoot.relativize(path)).toString());
            for (String text : new String[]{"[user]# Yes", "[user]# No", "[user]# 中文 % ' &", "[user]# [\"3\"]"}) {
                params.put("option", text);
                assertNull(api.myDoService(params));
                byte[] expected = (text + System.lineSeparator()).getBytes(StandardCharsets.UTF_8);
                byte[] actual = new byte[expected.length];
                assertEquals(expected.length, posix.read(reader, actual, actual.length));
                assertArrayEquals(expected, actual);
                params.put("jobId", 1807434588160005L);
                // 同一作业可通过配置路径和引擎上报的真实路径提交。
                params.put("pipeFile", path.toString());
            }
            params.put("jobId", 43L);
            assertThrows(ApiRuntimeException.class, () -> api.myDoService(params));
            // 普通作业目录链接到工作根外时，同一条上报路径仍定位到该作业的 FIFO。
            Path jobDirectory = actualRoot.resolve("180/743/458/816/000/5");
            Path linkedTarget = Files.move(jobDirectory, root.resolve("linked-job"));
            Files.createSymbolicLink(jobDirectory, linkedTarget);
            params.put("jobId", 1807434588160005L);
            params.put("pipeFile", actualRoot.relativize(path).toString());
            params.put("option", "继续");
            assertNull(api.myDoService(params));
            byte[] expected = ("继续" + System.lineSeparator()).getBytes(StandardCharsets.UTF_8);
            byte[] actual = new byte[expected.length];
            assertEquals(expected.length, posix.read(reader, actual, actual.length));
            assertArrayEquals(expected, actual);
            params.remove("jobId");
            assertThrows(ApiRuntimeException.class, () -> api.myDoService(params));
            params.put("pipeFile", root.resolve("../other/input.pipe").toString());
            assertThrows(ApiRuntimeException.class, () -> api.myDoService(params));
        } finally {
            home.set(null, previous);
            posix.close(reader);
        }
    }

    /** 通过工作根和日志节点两层软链接投递 SQL 输入，并验证作业、节点及禁访边界。 */
    @Test
    void writesSqlPipeThroughLinkedNode() throws Exception {
        Path work = Files.createDirectories(root.resolve("systems/data/job")).toRealPath();
        Path alias = Files.createSymbolicLink(root.resolve("job"), work);
        Path job = Path.of("179/216/754/809/242/7");
        Path phase = Path.of("log/执行SQL");
        Path node = job.resolve(phase).resolve("192.168.0.21-3306-1116636202254337");
        Path release = Files.createDirectory(root.resolve("release"));
        Files.createDirectories(work.resolve(node.getParent()));
        Files.createSymbolicLink(work.resolve(node), release);
        Path child = Path.of("bsm.root/2+%20.sql.txt.run.pipe");
        Files.createDirectory(release.resolve(child.getParent()));
        assertEquals(0, new ProcessBuilder("mkfifo", release.resolve(child).toString()).start().waitFor());

        Field home = Config.class.getDeclaredField("AUTOEXEC_HOME");
        home.setAccessible(true);
        Object previous = home.get(null);
        POSIX posix = POSIXFactory.getNativePOSIX();
        int reader = posix.open(release.resolve(child).toString(), OpenFlags.O_RDONLY.intValue() | OpenFlags.O_NONBLOCK.intValue(), 0);
        assertTrue(reader >= 0);
        try {
            home.set(null, alias.toString());
            JSONObject params = new JSONObject();
            params.put("jobId", 1792167548092427L);
            params.put("phase", "执行SQL");
            params.put("execMode", "sqlfile");
            params.put("ip", "192.168.0.21");
            params.put("port", 3306);
            params.put("resourceId", 1116636202254337L);
            params.put("sqlName", "bsm.root/2+%20.sql");
            params.put("option", "[user]# 继续");
            JobPhaseNodeSubmitWaitInputApi api = new JobPhaseNodeSubmitWaitInputApi();
            Path relative = node.resolve(child);
            for (Path reported : List.of(alias.resolve(relative), work.resolve(relative), relative)) {
                params.put("pipeFile", reported.toString());
                assertNull(api.myDoService(params));
                byte[] expected = ("[user]# 继续" + System.lineSeparator()).getBytes(StandardCharsets.UTF_8);
                byte[] actual = new byte[expected.length];
                assertEquals(expected.length, posix.read(reader, actual, actual.length));
                assertArrayEquals(expected, actual);
            }

            // 业务目录和发布真实目录的绝对禁访项均能阻止管道投递。
            for (Path forbidden : List.of(alias.resolve(node), release)) {
                try (var ignored = new ForbiddenPathTestConfig(forbidden)) {
                    assertThrows(UserMessageException.class, () -> api.myDoService(params));
                }
            }
            params.put("jobId", 43L);
            assertThrows(UserMessageException.class, () -> api.myDoService(params));
            params.put("jobId", 1792167548092427L);
            params.put("resourceId", 10L);
            assertThrows(UserMessageException.class, () -> api.myDoService(params));
            params.remove("resourceId");
            assertThrows(UserMessageException.class, () -> api.myDoService(params));
            params.put("resourceId", 1116636202254337L);
            Path outside = Files.createDirectory(root.resolve("outside"));
            Files.createSymbolicLink(release.resolve("other"), outside);
            params.put("pipeFile", node.resolve("other/input.pipe").toString());
            assertThrows(UserMessageException.class, () -> api.myDoService(params));
        } finally {
            home.set(null, previous);
            posix.close(reader);
        }
    }
}
