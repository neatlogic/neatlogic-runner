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
import com.alibaba.fastjson.JSONWriter;
import com.neatlogic.autoexecrunner.constvalue.ApiParamType;
import com.neatlogic.autoexecrunner.restful.annotation.Input;
import com.neatlogic.autoexecrunner.restful.annotation.Output;
import com.neatlogic.autoexecrunner.restful.annotation.Param;
import com.neatlogic.autoexecrunner.restful.core.privateapi.PrivateBinaryStreamApiComponentBase;
import com.neatlogic.autoexecrunner.util.FileSafeUtil;
import com.neatlogic.autoexecrunner.util.FileUtil;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

@Component
public class TailJobPhaseBatchNodeLogApi extends PrivateBinaryStreamApiComponentBase {

    @Override
    public String getToken() {
        return "/job/phase/batchnode/log/tail";
    }

    @Override
    public String getName() {
        return "实时批量获取剧本节点执行日志";
    }

    @Input({
            @Param(name = "nodeList", type = ApiParamType.JSONARRAY, desc = "节点列表", isRequired = true),
            @Param(name = "wordCountLimit", type = ApiParamType.INTEGER, desc = "限制字符数", isRequired = true),
            @Param(name = "nodeList.id", type = ApiParamType.LONG, desc = "节点id"),
            @Param(name = "nodeList.jobId", type = ApiParamType.LONG, desc = "作业Id"),
            @Param(name = "nodeList.resourceId", type = ApiParamType.LONG, desc = "资源id"),
            @Param(name = "nodeList.sqlName", type = ApiParamType.STRING, desc = "sql名"),
            @Param(name = "nodeList.phase", type = ApiParamType.STRING, desc = "作业剧本Name"),
            @Param(name = "nodeList.ip", type = ApiParamType.STRING, desc = "ip"),
            @Param(name = "nodeList.port", type = ApiParamType.INTEGER, desc = "端口"),
            @Param(name = "nodeList.execMode", type = ApiParamType.STRING, desc = "执行方式"),
    })
    @Output({
    })
    @Override
    public Object myDoService(JSONObject jsonObj, HttpServletRequest request, HttpServletResponse response) throws Exception {
        JSONArray nodeList = jsonObj.getJSONArray("nodeList");
        int wordCountLimit = jsonObj.getIntValue("wordCountLimit");
        OutputStreamWriter outputStreamWriter = new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8);
        JSONWriter jsonWriter = new JSONWriter(outputStreamWriter);
        jsonWriter.startArray();
        for (int i = 0; i < nodeList.size(); i++) {
            JSONObject obj = nodeList.getJSONObject(i);
            String filePath = getFilePath(obj);
            String content = FileUtil.getFileContentWithLimit(filePath, wordCountLimit);
            JSONObject node = new JSONObject();
            node.put("id", obj.getLong("id"));
            node.put("content", content);
            jsonWriter.writeObject(node);
        }
        jsonWriter.endArray();
        jsonWriter.close();
        outputStreamWriter.close();
        return null;
    }

    /** 根据作业和阶段定位批量读取的节点日志。 */
    private String getFilePath(JSONObject jsonObj) throws IOException {
        String phase = String.valueOf(jsonObj.getString("phase"));
        JobPhaseNodeFile.NodePath path = JobPhaseNodeFile.buildNodePath(jsonObj, "log", phase, true, ".txt", ".txt");
        return FileSafeUtil.getPath(path.relativePath(), path.root()).getPath();
    }

    public static void main(String[] args) throws IOException {
        String path = "C:\\Users\\Aieano\\Desktop\\user.xml";
        String content = FileUtil.getFileContentWithLimit(path, 10);
        //System.out.println(content);
    }


}
