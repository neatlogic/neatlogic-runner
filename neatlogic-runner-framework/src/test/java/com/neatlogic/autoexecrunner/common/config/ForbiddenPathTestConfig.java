package com.neatlogic.autoexecrunner.common.config;

import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.util.List;

/** 单个用例临时设置与启动时相同的禁访列表，结束后恢复先前配置。 */
public final class ForbiddenPathTestConfig implements AutoCloseable {
    private final List<Path> previous = Config.FILE_SAFE_FORBIDDEN_PATHS();

    /** 使用启动解析规则安装临时绝对路径。 */
    public ForbiddenPathTestConfig(Path path) {
        ReflectionTestUtils.setField(Config.class, "FILE_SAFE_FORBIDDEN_PATHS", Config.parseForbiddenPaths(path.toString()));
    }

    /** 恢复用例进入前的列表。 */
    @Override
    public void close() {
        ReflectionTestUtils.setField(Config.class, "FILE_SAFE_FORBIDDEN_PATHS", previous);
    }
}
