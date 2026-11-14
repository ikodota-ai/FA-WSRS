package org.dromara.fawrs.integration.storage;

import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 本地磁盘存储（开发期 Mock；文件经 LocalStorageWebConfig 以 /file/** 对外提供访问）
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "fawrs.integration.storage.provider", havingValue = "local", matchIfMissing = true)
public class LocalDiskStorage implements FileStorage {

    private final Path rootDir;
    private final String urlPrefix;

    public LocalDiskStorage(IntegrationProperties properties) {
        this.rootDir = Paths.get(properties.getStorage().getLocalDir()).toAbsolutePath().normalize();
        this.urlPrefix = properties.getStorage().getLocalUrlPrefix();
        try {
            Files.createDirectories(rootDir);
        } catch (IOException e) {
            throw new IllegalStateException("本地存储目录创建失败: " + rootDir, e);
        }
        log.info("[STORAGE] 本地磁盘存储初始化 dir={} urlPrefix={}", rootDir, urlPrefix);
    }

    @Override
    public String store(byte[] data, String path) {
        Path target = resolveSafe(path);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, data);
        } catch (IOException e) {
            throw new ServiceException("文件写入失败：" + e.getMessage());
        }
        return urlPrefix + path;
    }

    @Override
    public byte[] read(String path) {
        try {
            return Files.readAllBytes(resolveSafe(path));
        } catch (IOException e) {
            throw new ServiceException("文件读取失败：" + e.getMessage());
        }
    }

    @Override
    public void delete(String path) {
        try {
            Files.deleteIfExists(resolveSafe(path));
        } catch (IOException e) {
            throw new ServiceException("文件删除失败：" + e.getMessage());
        }
    }

    private Path resolveSafe(String path) {
        Path target = rootDir.resolve(path).normalize();
        if (!target.startsWith(rootDir)) {
            throw new ServiceException("非法文件路径");
        }
        return target;
    }
}
