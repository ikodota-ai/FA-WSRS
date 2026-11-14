package org.dromara.fawrs.integration;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.storage.LocalDiskStorage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 本地磁盘存储单测（读写删 + 目录穿越防护）
 */
@Tag("dev")
class LocalDiskStorageTest {

    @TempDir
    Path tempDir;

    private LocalDiskStorage storage() {
        IntegrationProperties properties = new IntegrationProperties();
        properties.getStorage().setLocalDir(tempDir.toString());
        properties.getStorage().setLocalUrlPrefix("/file/");
        return new LocalDiskStorage(properties);
    }

    @Test
    @DisplayName("存-读-删闭环，返回访问 URL")
    void storeReadDeleteRoundtrip() {
        LocalDiskStorage storage = storage();
        byte[] data = "hello".getBytes(StandardCharsets.UTF_8);
        String url = storage.store(data, "product/2026/10/a.txt");
        assertEquals("/file/product/2026/10/a.txt", url);
        assertArrayEquals(data, storage.read("product/2026/10/a.txt"));
        storage.delete("product/2026/10/a.txt");
        assertThrows(ServiceException.class, () -> storage.read("product/2026/10/a.txt"));
    }

    @Test
    @DisplayName("目录穿越拒绝")
    void rejectsPathTraversal() {
        LocalDiskStorage storage = storage();
        assertThrows(ServiceException.class,
            () -> storage.store("x".getBytes(StandardCharsets.UTF_8), "../evil.txt"));
        assertTrue(tempDir.getParent() == null || !java.nio.file.Files.exists(tempDir.getParent().resolve("evil.txt")));
    }
}
