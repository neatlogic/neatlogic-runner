package com.neatlogic.autoexecrunner.api.job.node;

import com.alibaba.fastjson.JSONObject;
import com.neatlogic.autoexecrunner.common.config.Config;
import com.neatlogic.autoexecrunner.util.FileSafeUtil;
import com.neatlogic.autoexecrunner.util.JobUtil;
import org.apache.commons.lang3.StringUtils;

import java.io.File;
import java.io.IOException;

/** 拼接作业节点文件路径。 */
final class JobPhaseNodeFile {
    private JobPhaseNodeFile() {
    }

    /** 由调用方交给文件安全工具校验的根目录和相对路径。 */
    record NodePath(String root, String relativePath) {
    }

    /** 有阶段的文件以阶段目录为根；指定 SQL 时再进入节点目录。输出目录没有阶段层。 */
    static NodePath buildNodePath(JSONObject request, String directory, String phase, boolean decodeRootSegments,
                                  String suffix, String sqlSuffix) throws IOException {
        String root = jobDirectory(request, directory);
        if (phase != null) {
            // 移入根目录的路径段需沿用调用方原有的解码方式，再进行单段校验。
            String phaseDirectory = decodeRootSegments ? FileSafeUtil.decode(phase) : phase;
            root += File.separator + FileSafeUtil.requirePathSegment(phaseDirectory, "phase");
        }
        String mode = request.getString("execMode");
        String sqlName = request.getString("sqlName");
        String node = nodeName(request);
        if ("sqlfile".equals(mode) && StringUtils.isNotBlank(sqlName)) {
            String sqlNode = decodeRootSegments ? FileSafeUtil.decode(node) : node;
            return new NodePath(nodeDirectory(root, sqlNode), sqlName + sqlSuffix);
        }
        String name = "target".equals(mode) || "runner_target".equals(mode) ? node : "local-0-0";
        return new NodePath(root, name + suffix);
    }

    /**
     *  发布节点目录可以是软链接，节点标识必须是单个路径段。
     *  比如/app/autoexec/data/job/179/216/754/809/242/7/status/执行SQL/192.168.0.21-3306-1116636202254337 -> /app/systems/autoexec/data/verdata/669482179420161/669491121676288/artifact/2.0.0/env/SIT/db.status
     * */
    static String nodeDirectory(String parent, String node) {
        return parent + File.separator + FileSafeUtil.requirePathSegment(node, "节点标识");
    }

    /** 更新和重置请求使用节点内的 host、port 和 sqlFile，磁盘文件名保留原始编码。 */
    static NodePath sqlStatusPath(JSONObject request, JSONObject node) {
        String root = jobDirectory(request, "status") + File.separator
                + FileSafeUtil.requirePathSegment(request.getString("phaseName"), "phaseName");
        Integer port = node.getInteger("port");
        String nodeName = node.getString("host") + "-" + (port == null ? "" : port)
                + "-" + node.getString("resourceId");
        return new NodePath(nodeDirectory(root, nodeName), node.getString("sqlFile") + ".txt");
    }

    /** 拼接作业的业务子目录。 */
    static String jobDirectory(JSONObject jsonObj, String directory) {
        Long jobId = jsonObj.getLong("jobId");
        return Config.AUTOEXEC_HOME() + File.separator
                + JobUtil.getJobPath(jobId.toString(), new StringBuilder()) + File.separator + directory;
    }

    /** 拼接节点标识，端口为空时保留分隔符。 */
    static String nodeName(JSONObject jsonObj) {
        String port = StringUtils.defaultString(jsonObj.getString("port"));
        return jsonObj.getString("ip") + "-" + port + "-" + jsonObj.getString("resourceId");
    }
}
