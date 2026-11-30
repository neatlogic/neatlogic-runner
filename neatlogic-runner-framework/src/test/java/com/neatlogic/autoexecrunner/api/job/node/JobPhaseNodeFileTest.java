package com.neatlogic.autoexecrunner.api.job.node;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.neatlogic.autoexecrunner.common.config.Config;
import com.neatlogic.autoexecrunner.common.config.ForbiddenPathTestConfig;
import com.neatlogic.autoexecrunner.dto.FileTailerVo;
import com.neatlogic.autoexecrunner.dto.FileVo;
import com.neatlogic.autoexecrunner.exception.core.ApiRuntimeException;
import com.neatlogic.autoexecrunner.exception.file.FileNotFoundException;
import com.neatlogic.autoexecrunner.restful.core.privateapi.PrivateBinaryStreamApiComponentBase;
import com.neatlogic.autoexecrunner.util.TimeUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletResponse;

import java.lang.reflect.Field;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 通过节点接口验证磁盘布局、发布软链接和文件操作范围。 */
class JobPhaseNodeFileTest {
    @TempDir Path home;
    private Field homeField;
    private Object oldHome;
    private final JSONObject request = new JSONObject();

    /** 将测试作业定位到临时目录，使用空端口节点。 */
    @BeforeEach
    void setUp() throws Exception {
        homeField = Config.class.getDeclaredField("AUTOEXEC_HOME");
        homeField.setAccessible(true);
        oldHome = homeField.get(null);
        homeField.set(null, home.toString());
        request.put("jobId", 1234L);
        request.put("ip", "db");
        request.put("resourceId", 99);
        request.put("phase", "执行SQL");
        request.put("execMode", "sqlfile");
        request.put("sqlName", "schema/001.sql");
        request.put("status", "success");
        request.put("encoding", "UTF-8");
    }

    /** 恢复其他测试使用的 Runner 目录。 */
    @AfterEach
    void restoreHome() throws Exception {
        homeField.set(null, oldHome);
    }

    /** 创建指向临时发布目录的节点软链接，返回其真实目标。 */
    private Path linkedNode(String directory, String phase) throws Exception {
        Path parent = Files.createDirectories(home.resolve("123/4").resolve(directory).resolve(phase));
        Path release = Files.createDirectory(home.resolve(directory + "-release"));
        Files.createSymbolicLink(parent.resolve("db--99"), release);
        return release;
    }

    /** 从接口的响应流读取实际输出。 */
    private String response(PrivateBinaryStreamApiComponentBase api, JSONObject params) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        api.myDoService(params, null, response);
        return response.getContentAsString(StandardCharsets.UTF_8);
    }

    /** 日志、输出、状态和审计都能通过发布链接定位到嵌套 SQL 文件。 */
    @Test
    void readsLinkedSqlFilesThroughApis() throws Exception {
        Path logs = Files.createDirectory(linkedNode("log", "执行SQL").resolve("schema"));
        Path status = Files.createDirectory(linkedNode("status", "执行SQL").resolve("schema"));
        Path output = Files.createDirectory(linkedNode("output", "").resolve("schema"));
        Files.writeString(logs.resolve("001.sql.txt"), "12:00:00 SQL日志");
        Files.writeString(status.resolve("001.sql.txt"), "状态");
        Files.writeString(output.resolve("001.sql.json"), "输出");
        request.put("startTime", 0L);
        request.put("execUser", "user");
        String record = TimeUtil.convertDateToString(new Date(0), TimeUtil.YYYYMMDD_HHMMSS) + ".success.user.txt";
        Files.writeString(Files.createDirectory(logs.resolve("001.sql.hislog")).resolve(record), "审计");

        FileTailerVo tail = (FileTailerVo) new JobPhaseNodeLogTailApi().myDoService(request);
        assertEquals("12:00:00 SQL日志", tail.getLastLine());
        assertEquals("状态", new JobPhaseNodeStatusGetApi().myDoService(request));
        JSONObject batch = new JSONObject();
        batch.put("nodeList", List.of(request));
        batch.put("wordCountLimit", 100);
        String result = response(new TailJobPhaseBatchNodeLogApi(), batch);
        assertEquals("12:00:00 SQL日志", JSONArray.parseArray(result).getJSONObject(0).getString("content"));
        assertEquals("输出", response(new JobPhaseNodeOutPutDownloadApi(), request));
        List<?> records = (List<?>) new JobPhaseNodeExecuteAuditListApi().myDoService(request);
        assertEquals(record, ((FileVo) records.get(0)).getFileName());
        assertEquals("审计", response(new JobPhaseNodeExecuteAuditDownloadApi(), request));
        request.put("phase", "%25E6%2589%25A7%25E8%25A1%258CSQL");
        assertEquals("12:00:00 SQL日志", response(new JobPhaseNodeLogDownloadApi(), request));
    }

    /** 普通目录和发布阶段软链接均按请求编码读取多级目录下的 SQL 原文。 */
    @Test
    void readsSqlSourceFromPhaseDirectory() throws Exception {
        Path sqlRoot = Files.createDirectories(home.resolve("123/4/sqlfile"));
        Path ordinary = Files.createDirectory(sqlRoot.resolve("普通阶段"));
        Path db = Files.createDirectory(home.resolve("db"));
        Files.createSymbolicLink(sqlRoot.resolve("执行SQL"), db);
        String sql = "SELECT '中文内容';";
        request.put("encoding", "GBK");
        request.put("sqlName", "bsm.root/%30%30%31.sql");
        for (Path directory : List.of(ordinary, db)) {
            Files.writeString(Files.createDirectory(directory.resolve("bsm.root")).resolve("001.sql"),
                    sql, Charset.forName("GBK"));
        }
        JobPhaseNodeSqlContentGetApi api = new JobPhaseNodeSqlContentGetApi();
        for (String phase : List.of("普通阶段", "%E6%89%A7%E8%A1%8CSQL")) {
            request.put("phase", phase);
            FileTailerVo result = (FileTailerVo) api.myDoService(request);
            assertEquals(1, result.getLineList().size());
            assertEquals(sql, result.getLineList().get(0).getContent());
        }
    }

    /** 阶段链接内的文件仍受阶段真实目录边界和绝对禁访路径约束。 */
    @Test
    void enforcesSqlSourcePhaseBoundaryAndForbiddenPaths() throws Exception {
        Path sqlRoot = Files.createDirectories(home.resolve("123/4/sqlfile"));
        Path db = Files.createDirectory(home.resolve("db"));
        Files.createSymbolicLink(sqlRoot.resolve("执行SQL"), db);
        Path schema = Files.createDirectory(db.resolve("schema"));
        Files.createSymbolicLink(schema.resolve("link.sql"), Files.writeString(home.resolve("other.sql"), "SELECT 1"));
        JobPhaseNodeSqlContentGetApi api = new JobPhaseNodeSqlContentGetApi();
        request.put("sqlName", "schema/link.sql");
        assertThrows(ApiRuntimeException.class, () -> api.myDoService(request));

        Files.writeString(schema.resolve("001.sql"), "SELECT 2");
        request.put("phase", "执行SQL%2Fschema");
        request.put("sqlName", "001.sql");
        assertThrows(ApiRuntimeException.class, () -> api.myDoService(request));

        request.put("phase", "执行SQL");
        request.put("sqlName", "schema/001.sql");
        try (var ignored = new ForbiddenPathTestConfig(sqlRoot.resolve("执行SQL/schema/001.sql"))) {
            assertThrows(ApiRuntimeException.class, () -> api.myDoService(request));
        }
    }

    /** 验证普通模式的节点命名、空 SQL 名回落和状态后缀。 */
    @Test
    void readsLocalAndTargetFiles() throws Exception {
        Path log = Files.createDirectories(home.resolve("123/4/log/执行SQL"));
        Path output = Files.createDirectories(home.resolve("123/4/output"));
        Path status = Files.createDirectories(home.resolve("123/4/status/执行SQL"));
        Files.writeString(log.resolve("local-0-0.txt"), "本地日志");
        Files.writeString(output.resolve("local-0-0.json"), "本地输出");
        Files.writeString(status.resolve("db--99.json"), "节点状态");
        for (String sqlName : new String[]{null, "", "  "}) {
            request.remove("sqlName");
            if (sqlName != null) {
                request.put("sqlName", sqlName);
            }
            assertEquals("本地日志", response(new JobPhaseNodeLogDownloadApi(), request));
            assertEquals("本地输出", response(new JobPhaseNodeOutPutDownloadApi(), request));
        }
        for (String mode : List.of("target", "runner_target")) {
            request.put("execMode", mode);
            assertEquals("节点状态", new JobPhaseNodeStatusGetApi().myDoService(request));
        }
    }

    /** 请求携带阶段名时，查询与下载在各执行模式下读取同一份作业输出。 */
    @Test
    void outputIgnoresRequestPhase() throws Exception {
        request.put("phase", "另一个阶段");
        Path sql = Files.createDirectory(linkedNode("output", "").resolve("schema"));
        Path root = home.resolve("123/4/output");
        Files.writeString(sql.resolve("001.sql.json"), "SQL输出");
        Files.writeString(root.resolve("db--99.json"), "目标输出");
        Files.writeString(root.resolve("local-0-0.json"), "本地输出");
        JobPhaseNodeOutPutDownloadApi api = new JobPhaseNodeOutPutDownloadApi();

        JobPhaseNodeOutputParamGetApi query = new JobPhaseNodeOutputParamGetApi();
        request.put("ip", "%64b");
        assertEquals("SQL输出", response(api, request));
        assertEquals("SQL输出", query.myDoService(request));
        // 节点内的子链接指向 output 下的同级文件，也已越出 SQL 节点根。
        Files.createSymbolicLink(sql.resolve("other.sql.json"), root.resolve("db--99.json"));
        request.put("sqlName", "schema/other.sql");
        assertThrows(ApiRuntimeException.class, () -> response(api, request));
        assertThrows(ApiRuntimeException.class, () -> query.myDoService(request));
        request.put("ip", "db");
        for (String mode : List.of("target", "runner_target")) {
            request.put("execMode", mode);
            assertEquals("目标输出", response(api, request));
            assertEquals("目标输出", query.myDoService(request));
        }
        request.put("execMode", "runner");
        assertEquals("本地输出", response(api, request));
        assertEquals("本地输出", query.myDoService(request));
        request.put("execMode", "sqlfile");
        request.remove("sqlName");
        assertEquals("本地输出", query.myDoService(request));
        for (String blankName : List.of("", "  ")) {
            request.put("sqlName", blankName);
            assertEquals("本地输出", response(api, request));
            assertEquals("本地输出", query.myDoService(request));
        }
        request.put("sqlName", "schema/missing.sql");
        assertEquals("", query.myDoService(request));
        assertThrows(FileNotFoundException.class, () -> response(api, request));
    }

    /** 实时日志与下载保留各自的解码顺序，普通文件在阶段目录内校验。 */
    @Test
    void readsOrdinaryFilesFromPhaseRoot() throws Exception {
        Path log = Files.createDirectories(home.resolve("123/4/log"));
        Path phase = Files.createDirectory(home.resolve("outside-phase"));
        Files.createSymbolicLink(log.resolve("a+b"), phase);
        Files.writeString(phase.resolve("local-0-0.txt"), "来自阶段根");
        Path decodedPhase = Files.createDirectory(log.resolve("a b"));
        Files.writeString(decodedPhase.resolve("local-0-0.txt"), "来自已解码的阶段");
        request.put("execMode", "runner");
        request.put("phase", "a+b");
        assertEquals("来自阶段根", ((FileTailerVo) new JobPhaseNodeLogTailApi().myDoService(request)).getLastLine());
        assertEquals("来自已解码的阶段", response(new JobPhaseNodeLogDownloadApi(), request));
        request.put("phase", "linked");
        Files.createSymbolicLink(log.resolve("linked"), phase);
        assertEquals("来自阶段根", response(new JobPhaseNodeLogDownloadApi(), request));
        JSONObject batch = new JSONObject();
        batch.put("nodeList", List.of(request));
        batch.put("wordCountLimit", 100);
        String result = response(new TailJobPhaseBatchNodeLogApi(), batch);
        assertEquals("来自阶段根", JSONArray.parseArray(result).getJSONObject(0).getString("content"));

        Path outside = Files.writeString(home.resolve("outside-log.txt"), "阶段外日志");
        Files.createSymbolicLink(phase.resolve("db--99.txt"), outside);
        request.put("execMode", "target");
        assertThrows(ApiRuntimeException.class, () -> response(new JobPhaseNodeLogDownloadApi(), request));
        request.put("phase", "missing");
        assertThrows(FileNotFoundException.class,
                () -> response(new JobPhaseNodeLogDownloadApi(), request));
    }

    /** 通过节点链接列举、更新、重置状态，越界文件保持原样。 */
    @Test
    void listsUpdatesAndResetsOnlyNodeStatusFiles() throws Exception {
        Path release = linkedNode("status", "执行SQL");
        Files.writeString(release.resolve("a%20b.sql.txt"), "{\"startTime\":1}");
        Path outside = Files.writeString(home.resolve("outside.txt"), "{\"status\":\"outside\"}");
        Files.createSymbolicLink(release.resolve("external.sql.txt"), outside);
        JSONArray list = (JSONArray) new JobPhaseNodeSqlListApi().myDoService(request);
        assertEquals(1, list.size());
        assertEquals("a b.sql", list.getJSONObject(0).getString("sqlName"));
        assertEquals(1000, list.getJSONObject(0).getLongValue("startTime"));

        Path file = Files.writeString(Files.createDirectory(release.resolve("schema")).resolve("a%20b.sql.txt"), "{\"status\":\"old\"}");
        JSONObject node = new JSONObject();
        node.put("host", "db");
        node.put("resourceId", 99);
        node.put("sqlFile", "schema/a%20b.sql");
        JSONArray nodes = new JSONArray();
        nodes.add(node);
        request.put("phaseName", "执行SQL");
        request.put("nodeStatus", "new");
        request.put("phaseNodeList", nodes);
        UpdateJobPhaseNodeStatusApi update = new UpdateJobPhaseNodeStatusApi();
        update.myDoService(request);
        assertEquals("new", JSONObject.parseObject(Files.readString(file)).getString("status"));
        node.put("sqlFile", "external.sql");
        assertThrows(ApiRuntimeException.class, () -> update.myDoService(request));

        request.remove("phaseNodeList");
        request.put("jobPhaseNodeSqlList", nodes);
        JobPhaseNodeStatusResetApi reset = new JobPhaseNodeStatusResetApi();
        assertThrows(ApiRuntimeException.class, () -> reset.myDoService(request));
        assertEquals("{\"status\":\"outside\"}", Files.readString(outside));
        node.put("sqlFile", "schema/a%20b.sql");
        reset.myDoService(request);
        assertFalse(Files.exists(file));
        assertTrue(Files.exists(release.resolve("a%20b.sql.txt")));
    }
}
