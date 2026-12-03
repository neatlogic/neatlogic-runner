package com.neatlogic.autoexecrunner.api.autoexec;

import com.neatlogic.autoexecrunner.asynchronization.threadlocal.TenantContext;
import com.neatlogic.autoexecrunner.asynchronization.threadlocal.UserContext;
import com.neatlogic.autoexecrunner.common.config.Config;
import com.neatlogic.autoexecrunner.constvalue.SystemUser;
import com.neatlogic.autoexecrunner.exception.core.UserMessageException;
import com.neatlogic.autoexecrunner.util.FileSafeUtil;
import com.neatlogic.autoexecrunner.util.RunnerMessages;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;

/** 统一管理 execrtool 的日志位置及执行进程与清理之间的互斥。 */
final class ExecRToolLog {
    private static final Map<Path, Integer> ACTIVE = new HashMap<>();

    private ExecRToolLog() {
    }

    /** Runner 只接受内置系统用户代已经过业务鉴权的用户访问日志。 */
    static String requireSystemTenant() {
        TenantContext context = TenantContext.get();
        String tenant = context == null ? null : context.getTenantUuid();
        UserContext user = UserContext.get();
        if (tenant == null || user == null || !SystemUser.SYSTEM.getUserUuid().equals(user.getUserUuid())
                || !tenant.equals(user.getTenant())) {
            throw new UserMessageException("execrtool log access denied",
                    RunnerMessages.t("runnerframework.execrtoollog.denied"), null);
        }
        return tenant;
    }

    /** 租户目录和目标审计文件均禁止软链接，避免串租户与覆盖执行文件。 */
    static Path path(String tenant, Long auditId) throws IOException {
        if (tenant == null || !tenant.matches("[a-zA-Z0-9_-]+") || auditId == null || auditId <= 0) {
            throw new UserMessageException("Invalid execrtool log identity",
                    RunnerMessages.t("runnerframework.execrtoollog.invalididentity"), null);
        }
        Path path = FileSafeUtil.getPath("execrtool-logs/" + tenant + "/" + auditId + ".log",
                Config.AUTOEXEC_HOME()).toPath();
        if (Files.isSymbolicLink(path) || Files.isSymbolicLink(path.getParent())
                || Files.isSymbolicLink(path.getParent().getParent())) {
            throw new UserMessageException("Symbolic link in execrtool log path",
                    RunnerMessages.t("runnerframework.execrtoollog.invalididentity"), null);
        }
        return path;
    }

    /** 启动进程前登记，覆盖目标已经领取但尚未创建日志文件的窗口。 */
    static synchronized void begin(Path path) {
        ACTIVE.merge(path, 1, Integer::sum);
    }

    /** 进程结束后释放登记，兼容同一编号的并发重放请求。 */
    static synchronized void end(Path path) {
        ACTIVE.computeIfPresent(path, (key, count) -> count == 1 ? null : count - 1);
    }

    /** 返回当前 Runner 是否仍在处理该目标。 */
    static synchronized boolean active(Path path) {
        return ACTIVE.containsKey(path);
    }

    /** 保持登记、文件锁检查和删除互斥；进程锁覆盖 Runner 重启。 */
    static synchronized boolean purge(Path path) throws IOException {
        if (active(path)) {
            return false;
        }
        try (var channel = FileChannel.open(path, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
             var lock = channel.tryLock()) {
            if (lock == null) return false;
            Files.deleteIfExists(path);
            return true;
        } catch (NoSuchFileException ex) {
            // 文件已经清理，相同目标可以安全重试。
            return true;
        }
    }
}
