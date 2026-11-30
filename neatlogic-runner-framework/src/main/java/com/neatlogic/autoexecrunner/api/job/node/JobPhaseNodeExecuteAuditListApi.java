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
import com.neatlogic.autoexecrunner.dto.FileVo;
import com.neatlogic.autoexecrunner.restful.annotation.Input;
import com.neatlogic.autoexecrunner.restful.annotation.Output;
import com.neatlogic.autoexecrunner.restful.annotation.Param;
import com.neatlogic.autoexecrunner.restful.core.privateapi.PrivateApiComponentBase;
import com.neatlogic.autoexecrunner.util.FileSafeUtil;
import com.neatlogic.autoexecrunner.util.FileUtil;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.List;

/**
 * @author lvzk
 * @since 2021/5/28 10:31
 **/
@Component
public class JobPhaseNodeExecuteAuditListApi extends PrivateApiComponentBase {
    @Override
    public String getName() {
        return "获取作业节点执行记录";
    }

    /** 在节点审计目录内列出执行记录，保留磁盘文件名的原始编码。 */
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
        String phase = String.valueOf(jsonObj.getString("phase"));
        JobPhaseNodeFile.NodePath path = JobPhaseNodeFile.buildNodePath(jsonObj, "log", phase, false, ".hislog", ".hislog");
        File directory = FileSafeUtil.getChildPath(path.root(), path.relativePath());
        List<FileVo> records = FileUtil.readFileList(directory.getPath());
        for (FileVo record : records) {
            FileSafeUtil.getValidatedChildFile(directory, record.getFileName(), path.root());
        }
        return records;
    }

    @Override
    public String getToken() {
        return "/job/phase/node/execute/audit/list";
    }
}
