/*
 *
 * Copyright (C) 2025  TechSure Co., Ltd.  All Rights Reserved.
 * This file is part of the NeatLogic software.
 * Licensed under the NeatLogic Sustainable Use License (NSUL), Version 4.x – 2025.
 * You may use this file only in compliance with the License.
 * See the LICENSE file distributed with this work for the full license text.
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *
 */
package com.neatlogic.autoexecrunner.api.job.node;

import com.alibaba.fastjson.JSONObject;
import com.neatlogic.autoexecrunner.constvalue.ApiParamType;
import com.neatlogic.autoexecrunner.restful.annotation.Input;
import com.neatlogic.autoexecrunner.restful.annotation.Output;
import com.neatlogic.autoexecrunner.restful.annotation.Param;
import com.neatlogic.autoexecrunner.restful.core.privateapi.PrivateApiComponentBase;
import com.neatlogic.autoexecrunner.common.config.Config;
import com.neatlogic.autoexecrunner.exception.core.ApiRuntimeException;
import com.neatlogic.autoexecrunner.exception.job.FifoWriteException;
import com.neatlogic.autoexecrunner.util.FifoWriter;
import com.neatlogic.autoexecrunner.util.FileSafeUtil;
import com.neatlogic.autoexecrunner.util.JobUtil;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * 校验交互管道的工作目录并投递输入。
 * @author lvzk
 * @since 2021/8/17 14:31
 **/
@Component
public class JobPhaseNodeSubmitWaitInputApi extends PrivateApiComponentBase {
    private static final Logger logger = LoggerFactory.getLogger(JobPhaseNodeSubmitWaitInputApi.class);

    @Override
    public String getName() {
        return "提交作业节点waitInput";
    }

    /** 保留历史请求格式，成功表示本次输入已完整写入。 */
    @Input({
            @Param(name = "option", type = ApiParamType.STRING, desc = "waitInput 选项", isRequired = true),
            @Param(name = "pipeFile", type = ApiParamType.STRING, desc = "waitInput 管道文件路径", isRequired = true)
    })
    @Output({
    })
    @Override
    public Object myDoService(JSONObject jsonObj) throws Exception {
        String option = jsonObj.getString("option");
        Long jobId = jsonObj.getLong("jobId");
        Long nodeId = jsonObj.getLong("nodeId");
        try {
            File file = getPipeFile(jsonObj, jobId);
            FifoWriter.write(file.toPath(), (option + System.lineSeparator()).getBytes(StandardCharsets.UTF_8));
        } catch (ApiRuntimeException ex) {
            logger.error("交互管道投递失败，jobId={}，nodeId={}", jobId, nodeId, ex);
            throw ex;
        } catch (IOException | RuntimeException ex) {
            logger.error("访问交互管道失败，jobId={}，nodeId={}", jobId, nodeId, ex);
            throw new FifoWriteException("IO_ERROR", ex);
        }
        return null;
    }

    /** 以当前 SQL 节点校验发布管道，缺少节点上下文的旧请求沿用工作根和作业根。 */
    private static File getPipeFile(JSONObject request, Long jobId) throws IOException {
        Path workRoot = Path.of(Config.AUTOEXEC_HOME()).toAbsolutePath().normalize();
        Path reported = Path.of(request.getString("pipeFile")).normalize();
        if (reported.isAbsolute() && !reported.startsWith(workRoot)) {
            Path realRoot = workRoot.toRealPath();
            if (reported.startsWith(realRoot)) {
                // 仅替换工作根前缀，保留节点软链接和管道原名中的 +、百分号。
                reported = realRoot.relativize(reported);
            }
        }
        String pipePath = workRoot.resolve(reported).toString();
        if (jobId == null) {
            return FileSafeUtil.getChildPath(workRoot.toString(), pipePath);
        }
        File jobDirectory = workRoot.resolve(JobUtil.getJobPath(jobId.toString(), new StringBuilder())).toFile();
        String phase = request.getString("phase");
        if ("sqlfile".equals(request.getString("execMode")) && StringUtils.isNoneBlank(
                request.getString("sqlName"), phase, request.getString("ip"), request.getString("resourceId"))) {
            File phaseDirectory = new File(new File(jobDirectory, "log"), FileSafeUtil.requirePathSegment(phase, "phase"));
            String nodeRoot = JobPhaseNodeFile.nodeDirectory(phaseDirectory.getPath(), JobPhaseNodeFile.nodeName(request));
            File file = FileSafeUtil.getChildPath(nodeRoot, pipePath);
            // 发布节点可以指向作业外，原工作根和作业根的禁访配置仍适用于该管道。
            FileSafeUtil.validateForbiddenPaths(file, workRoot.toFile(), jobDirectory);
            return file;
        }
        File file = FileSafeUtil.getChildPath(workRoot.toString(), pipePath);
        FileSafeUtil.validateFilePathAllowed(jobDirectory, file);
        return file;
    }

    @Override
    public String getToken() {
        return "/job/phase/node/submit/waitInput";
    }
}
