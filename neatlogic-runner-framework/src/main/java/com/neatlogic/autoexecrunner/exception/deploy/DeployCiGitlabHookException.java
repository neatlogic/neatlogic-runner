package com.neatlogic.autoexecrunner.exception.deploy;

import com.neatlogic.autoexecrunner.exception.core.ApiRuntimeException;

/** 提供可定位的 GitLab 同步错误，不暴露认证 URL 或请求参数。 */
public class DeployCiGitlabHookException extends ApiRuntimeException {
    /** 用 CI 标识和 HTTP 状态定位外部失败。 */
    public DeployCiGitlabHookException(Long ciId, int status) {
        super("GitLab Webhook 同步失败，CI ID=" + ciId + "，HTTP 状态=" + status);
    }
}
