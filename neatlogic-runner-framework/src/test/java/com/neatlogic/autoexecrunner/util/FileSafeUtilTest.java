package com.neatlogic.autoexecrunner.util;

import com.neatlogic.autoexecrunner.common.config.ForbiddenPathTestConfig;
import com.neatlogic.autoexecrunner.exception.core.ApiRuntimeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FileSafeUtilTest {
    @TempDir
    Path tempDirectory;

    @Test
    void shouldKeepNormalizedPathInsideRoot() throws Exception {
        Path root = Files.createDirectory(tempDirectory.resolve("root"));
        Path expectedFile = Files.createFile(root.resolve("file.txt"));

        File relativeFile = FileSafeUtil.getPath("folder/../file.txt", root.toString());
        File absoluteFile = FileSafeUtil.getPath(expectedFile.toString(), root.toString());

        assertEquals(expectedFile, relativeFile.toPath());
        assertEquals(expectedFile, absoluteFile.toPath());
    }

    @Test
    void shouldRejectNormalizedPathOutsideRoot() throws Exception {
        Path root = Files.createDirectory(tempDirectory.resolve("root"));

        assertThrows(ApiRuntimeException.class,
                () -> FileSafeUtil.getPath("../outside.txt", root.toString()));
        assertThrows(ApiRuntimeException.class,
                () -> FileSafeUtil.getPath("../../outside.txt", root.toString()));
        assertThrows(ApiRuntimeException.class,
                () -> FileSafeUtil.getPath("%2e%2e/%2e%2e/outside.txt", root.toString()));
    }

    @Test
    void shouldKeepBusinessPathWhenRootIsSymbolicLink() throws Exception {
        Path realRoot = Files.createDirectory(tempDirectory.resolve("real-root"));
        Files.createFile(realRoot.resolve("file.txt"));
        Path linkRoot = Files.createSymbolicLink(tempDirectory.resolve("link-root"), realRoot);

        File file = FileSafeUtil.getPath("file.txt", linkRoot.toString());

        assertEquals(linkRoot.resolve("file.txt"), file.toPath());
    }

    @Test
    void shouldAllowSymbolicLinkWhoseTargetIsInsideRoot() throws Exception {
        Path root = Files.createDirectory(tempDirectory.resolve("root"));
        Path target = Files.createDirectory(root.resolve("target"));
        Files.createFile(target.resolve("file.txt"));
        Path link = Files.createSymbolicLink(root.resolve("link"), target);

        File file = FileSafeUtil.getPath("link/file.txt", root.toString());

        assertEquals(link.resolve("file.txt"), file.toPath());
    }

    /** 即使链接位于业务目录内，也要拒绝指向目录外的真实文件。 */
    @Test
    void shouldRejectExternalSymbolicLinkTarget() throws Exception {
        Path root = Files.createDirectory(tempDirectory.resolve("root"));
        Path externalRoot = Files.createDirectory(tempDirectory.resolve("external"));
        Files.createFile(externalRoot.resolve("file.txt"));
        Files.createSymbolicLink(root.resolve("link"), externalRoot);

        assertThrows(ApiRuntimeException.class, () -> FileSafeUtil.getPath("link/file.txt", root.toString()));
    }

    /** 使用根目录内的目标，单独验证禁止目录对软链接别名也生效。 */
    @Test
    void shouldRejectSymbolicLinkToForbiddenPathInsideRoot() throws Exception {
        Path root = Files.createDirectory(tempDirectory.resolve("root"));
        Path forbiddenRoot = Files.createDirectory(root.resolve("forbidden"));
        Files.createFile(forbiddenRoot.resolve("file.txt"));
        Files.createSymbolicLink(root.resolve("link"), forbiddenRoot);
        try (var ignored = new ForbiddenPathTestConfig(forbiddenRoot)) {
            assertThrows(ApiRuntimeException.class, () -> FileSafeUtil.getPath("link/file.txt", root.toString()));
        }
    }

    @Test
    void shouldRejectLogicalForbiddenPath() throws Exception {
        Path root = Files.createDirectory(tempDirectory.resolve("root"));
        Path forbiddenRoot = Files.createDirectory(root.resolve("forbidden"));
        Files.createFile(forbiddenRoot.resolve("file.txt"));
        try (var ignored = new ForbiddenPathTestConfig(forbiddenRoot)) {
            assertThrows(ApiRuntimeException.class, () -> FileSafeUtil.getPath("forbidden", root.toString()));
            assertThrows(ApiRuntimeException.class, () -> FileSafeUtil.getPath("forbidden/file.txt", root.toString()));
            assertEquals(root.resolve("forbidden-other"), FileSafeUtil.getPath("forbidden-other", root.toString()).toPath());
        }
    }

    /** 节点软链接作为访问根时，发布目录内的绝对禁访项仍然生效。 */
    @Test
    void shouldReadFromLinkedNodeRoot() throws Exception {
        Path release = Files.createDirectory(tempDirectory.resolve("release"));
        Path node = Files.createSymbolicLink(tempDirectory.resolve("db--99"), release);
        Files.createFile(release.resolve("001.sql.txt"));

        assertEquals(node.resolve("001.sql.txt"),
                FileSafeUtil.getDownloadFile("001.sql.txt", node.toString()).toPath());

        Path external = Files.createDirectory(tempDirectory.resolve("external"));
        Files.createFile(external.resolve("file.txt"));
        Files.createSymbolicLink(release.resolve("elsewhere"), external);
        assertThrows(ApiRuntimeException.class, () -> FileSafeUtil.getPath("elsewhere/file.txt", node.toString()));

        try (var ignored = new ForbiddenPathTestConfig(release.resolve("001.sql.txt"))) {
            assertThrows(ApiRuntimeException.class, () -> FileSafeUtil.getPath("001.sql.txt", node.toString()));
        }
    }

    /** 动态路径段只能作为一级目录加入校验根。 */
    @Test
    void shouldRejectInvalidRootSegment() {
        assertEquals("执行SQL", FileSafeUtil.requirePathSegment("执行SQL", "phase"));
        assertThrows(ApiRuntimeException.class, () -> FileSafeUtil.requirePathSegment("..", "phase"));
        assertThrows(ApiRuntimeException.class, () -> FileSafeUtil.requirePathSegment("a/b", "phase"));
    }
}
