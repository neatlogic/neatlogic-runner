package com.neatlogic.autoexecrunner.api.autoexec;

import com.alibaba.fastjson.JSONObject;
import com.neatlogic.autoexecrunner.constvalue.ApiParamType;
import com.neatlogic.autoexecrunner.restful.annotation.Description;
import com.neatlogic.autoexecrunner.restful.annotation.Input;
import com.neatlogic.autoexecrunner.restful.annotation.Param;
import com.neatlogic.autoexecrunner.restful.core.privateapi.PrivateBinaryStreamApiComponentBase;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.EOFException;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.StandardOpenOption;

/** 提供当前租户目标日志在下载开始时的快照。 */
@Component
public class ExecRToolLogDownloadApi extends PrivateBinaryStreamApiComponentBase {
    private static final Logger logger = LoggerFactory.getLogger(ExecRToolLogDownloadApi.class);

    /** 注册 Runner 内部二进制下载入口。 */
    @Override
    public String getToken() {
        return "/execrtool/log/download";
    }

    /** 返回接口名称翻译键。 */
    @Override
    public String getName() {
        return "runnerframework.execrtoollog.download";
    }

    /** 取得已打开文件的字节长度，忽略之后追加的内容。 */
    @Input(@Param(name = "auditId", type = ApiParamType.LONG, desc = "runnerframework.execrtoollog.auditid", isRequired = true))
    @Description(desc = "runnerframework.execrtoollog.download")
    @Override
    public Object myDoService(JSONObject input, HttpServletRequest request, HttpServletResponse response) throws Exception {
        Long auditId = input.getLong("auditId");
        var path = ExecRToolLog.path(ExecRToolLog.requireSystemTenant(), auditId);
        try (var file = FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            long size = file.size();
            response.setContentType("application/octet-stream");
            response.setContentLengthLong(size);
            if (IOUtils.copyLarge(Channels.newInputStream(file), response.getOutputStream(), 0, size) != size) {
                throw new EOFException("execrtool 审计 " + auditId + " 的日志在下载期间被截断");
            }
            response.flushBuffer();
        } catch (NoSuchFileException ex) {
            // 运行中可能尚未创建文件，结束后也可能已按保留期清理。
            logger.debug("execrtool 审计 {} 的日志文件不存在", auditId, ex);
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            response.setContentLengthLong(0);
            response.flushBuffer();
        } catch (IOException ex) {
            logger.error("读取 execrtool 审计 {} 的日志快照失败", auditId, ex);
            throw ex;
        }
        return null;
    }
}
