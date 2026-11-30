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

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.neatlogic.autoexecrunner.constvalue.ApiParamType;
import com.neatlogic.autoexecrunner.dto.FileVo;
import com.neatlogic.autoexecrunner.exception.core.UserMessageException;
import com.neatlogic.autoexecrunner.restful.annotation.Input;
import com.neatlogic.autoexecrunner.restful.annotation.Output;
import com.neatlogic.autoexecrunner.restful.annotation.Param;
import com.neatlogic.autoexecrunner.restful.core.privateapi.PrivateApiComponentBase;
import com.neatlogic.autoexecrunner.util.FileSafeUtil;
import com.neatlogic.autoexecrunner.util.FileUtil;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.File;
import java.net.URLDecoder;
import java.util.List;

/**
 * @author lvzk
 * @since 2021/5/13 14:31
 **/
@Component
public class JobPhaseNodeSqlListApi extends PrivateApiComponentBase {
    private static final Logger logger = LoggerFactory.getLogger(JobPhaseNodeSqlListApi.class);

    @Override
    public String getName() {
        return "获取作业节点sql列表";
    }

    /** 通过节点目录列出 SQL 状态，文件的真实路径必须位于该节点内。 */
    @Input({
            @Param(name = "jobId", type = ApiParamType.LONG, desc = "作业Id", isRequired = true),
            @Param(name = "nodeId", type = ApiParamType.LONG, desc = "作业nodeId", isRequired = true),
            @Param(name = "resourceId", type = ApiParamType.LONG, desc = "资源id"),
            @Param(name = "phase", type = ApiParamType.STRING, desc = "作业剧本Name", isRequired = true),
            @Param(name = "ip", type = ApiParamType.STRING, desc = "ip"),
            @Param(name = "port", type = ApiParamType.INTEGER, desc = "端口"),
            @Param(name = "execMode", type = ApiParamType.STRING, desc = "执行方式", isRequired = true),
    })
    @Output({
    })
    @Override
    public Object myDoService(JSONObject jsonObj) throws Exception {
        String phase = FileSafeUtil.requirePathSegment(FileSafeUtil.decode(jsonObj.getString("phase")), "phase");
        String parent = JobPhaseNodeFile.jobDirectory(jsonObj, "status") + File.separator + phase;
        String root = JobPhaseNodeFile.nodeDirectory(parent, FileSafeUtil.decode(JobPhaseNodeFile.nodeName(jsonObj)));
        File sqlStatusDirectory = FileSafeUtil.getPath(".", root);
        List<FileVo> fileVoList = FileUtil.readFileList(sqlStatusDirectory.getPath());
        JSONArray resultArray = new JSONArray();
        if (CollectionUtils.isNotEmpty(fileVoList)) {
            for (FileVo fileVo : fileVoList) {
                if (fileVo.getIsDirectory() == 0) {
                    File sqlStatusFile;
                    try {
                        // 枚举得到的文件名已是磁盘原名，直接按节点根校验，并跳过不可访问的条目。
                        sqlStatusFile = FileSafeUtil.getValidatedChildFile(sqlStatusDirectory, fileVo.getFileName(), root);
                    } catch (UserMessageException ex) {
                        logger.error("跳过不允许访问的节点状态文件 {}", fileVo.getFileName(), ex);
                        continue;
                    }
                    String sqlStatusContent = FileUtil.getReadFileContent(sqlStatusFile.getPath());
                    JSONObject sqlStatus = JSONObject.parseObject(sqlStatusContent);
                    sqlStatus.put("sqlName", URLDecoder.decode(fileVo.getFileName().replaceAll(".txt", StringUtils.EMPTY), "UTF-8"));
                    Long startTime = sqlStatus.getLong("startTime");
                    if (startTime != null) {
                        sqlStatus.put("startTime", startTime * 1000);
                    }
                    Long endTime = sqlStatus.getLong("endTime");
                    if (endTime != null) {
                        sqlStatus.put("endTime", endTime * 1000);
                    }
                    resultArray.add(sqlStatus);
                }
            }
        }
        return resultArray;
    }

    @Override
    public String getToken() {
        return "/job/phase/node/sql/list";
    }
}
