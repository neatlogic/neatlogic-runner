package com.neatlogic.autoexecrunner.api.autoexec;

import com.alibaba.fastjson.JSONObject;
import com.neatlogic.autoexecrunner.constvalue.ApiParamType;
import com.neatlogic.autoexecrunner.restful.annotation.Input;
import com.neatlogic.autoexecrunner.restful.annotation.Param;
import com.neatlogic.autoexecrunner.restful.core.privateapi.PrivateApiComponentBase;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONArray;
import com.neatlogic.autoexecrunner.exception.core.UserMessageException;
import com.neatlogic.autoexecrunner.util.RunnerMessages;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/** 批量清理本租户 execrtool 日志，逐个报告成功的审计编号。 */
@Component
public class ExecRToolLogPurgeApi extends PrivateApiComponentBase {
    private static final Logger logger = LoggerFactory.getLogger(ExecRToolLogPurgeApi.class);

    /** 注册 Runner 内部日志清理入口。 */
    @Override
    public String getToken() {
        return "/execrtool/log/purge";
    }

    /** 返回接口名称的翻译键。 */
    @Override
    public String getName() {
        return "runnerframework.execrtoollog.purge";
    }

    /** 保持批量请求有界，单个目标失败不影响其余目标。 */
    @Input(@Param(name = "auditIds", type = ApiParamType.JSONARRAY, desc = "runnerframework.execrtoollog.auditids", isRequired = true))
    @Override
    public Object myDoService(JSONObject input) {
        String tenant = ExecRToolLog.requireSystemTenant();
        JSONArray ids = input.getJSONArray("auditIds");
        if (ids.size() > 200) {
            throw new UserMessageException("execrtool log purge batch larger than 200",
                    RunnerMessages.t("runnerframework.execrtoollog.batchlimit"), null);
        }
        List<String> purged = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            try {
                long auditId = ids.getLongValue(i);
                if (ExecRToolLog.purge(ExecRToolLog.path(tenant, auditId))) {
                    purged.add(Long.toString(auditId));
                }
            } catch (Exception ex) {
                logger.error("清理 execrtool 日志失败，租户 {}，批内位置 {}", tenant, i, ex);
            }
        }
        return purged;
    }
}
