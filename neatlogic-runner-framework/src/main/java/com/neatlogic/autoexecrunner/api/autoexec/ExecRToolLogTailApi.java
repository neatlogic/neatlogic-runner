package com.neatlogic.autoexecrunner.api.autoexec;

import com.alibaba.fastjson.JSONObject;
import com.neatlogic.autoexecrunner.constvalue.ApiParamType;
import com.neatlogic.autoexecrunner.dto.FileTailerVo;
import com.neatlogic.autoexecrunner.restful.annotation.Input;
import com.neatlogic.autoexecrunner.restful.annotation.Param;
import com.neatlogic.autoexecrunner.restful.core.privateapi.PrivateApiComponentBase;
import com.neatlogic.autoexecrunner.util.FileUtil;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;

/** 使用作业日志读取方法获取本租户目标的执行日志。 */
@Component
public class ExecRToolLogTailApi extends PrivateApiComponentBase {
    /** 注册 Runner 内部日志读取入口。 */
    @Override
    public String getToken() {
        return "/execrtool/log/tail";
    }

    /** 返回接口名称的翻译键。 */
    @Override
    public String getName() {
        return "runnerframework.execrtoollog.tail";
    }

    /** 按作业的方向和字节游标读取日志，向下传 -1 从末尾窗口开始。 */
    @Input({
            @Param(name = "auditId", type = ApiParamType.LONG, desc = "runnerframework.execrtoollog.auditid", isRequired = true),
            @Param(name = "direction", type = ApiParamType.ENUM, rule = "up,down", desc = "runnerframework.execrtoollog.direction"),
            @Param(name = "logPos", type = ApiParamType.LONG, desc = "runnerframework.execrtoollog.logpos")
    })
    @Override
    public Object myDoService(JSONObject input) throws Exception {
        var path = ExecRToolLog.path(ExecRToolLog.requireSystemTenant(), input.getLong("auditId"));
        boolean active = ExecRToolLog.active(path);
        // 运行中按作业窗口读取，进程退出后用作业终态分支读完剩余行。
        FileTailerVo tail = null;
        if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            String direction = "up".equals(input.getString("direction")) ? "up" : "down";
            long logPos = Math.max("up".equals(direction) ? 0L : -1L, input.getLongValue("logPos"));
            tail = FileUtil.tailLogWithoutHtml(path.toString(), logPos, direction, StandardCharsets.UTF_8.name(),
                    active ? "running" : "success", false);
        }
        return new JSONObject().fluentPut("active", active).fluentPut("exists", tail != null).fluentPut("tail", tail);
    }
}
