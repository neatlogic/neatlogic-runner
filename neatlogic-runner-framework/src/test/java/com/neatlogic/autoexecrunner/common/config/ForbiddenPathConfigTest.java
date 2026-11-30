package com.neatlogic.autoexecrunner.common.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.BeanInitializationException;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 覆盖 Runner 初始化时的禁访路径配置。 */
class ForbiddenPathConfigTest {
    @TempDir Path temp;

    /** 空配置和空条目有效，多个尚未创建的绝对路径可提前配置。 */
    @Test
    void parsesAbsolutePathsWithoutRequiringExistingFiles() {
        assertEquals(List.of(), Config.parseForbiddenPaths(""));
        assertEquals(List.of(), Config.parseForbiddenPaths(" ,  ,"));
        Path first = temp.resolve("private");
        Path second = temp.resolve("archive");
        assertEquals(List.of(first, second), Config.parseForbiddenPaths(" " + first + " , , " + second + " "));
    }

    /** 混填时启动校验直接报错，并指明配置键和错误条目。 */
    @Test
    void rejectsRelativeEntryInAbsolutePathList() {
        var error = assertThrows(BeanInitializationException.class,
                () -> Config.parseForbiddenPaths(temp + ", relative-dir , " + temp.resolve("archive")));
        assertTrue(error.getMessage().contains("file.safe.forbidden.path"));
        assertTrue(error.getMessage().contains("relative-dir"));
    }
}
