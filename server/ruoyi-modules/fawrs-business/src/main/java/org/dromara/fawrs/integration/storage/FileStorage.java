package org.dromara.fawrs.integration.storage;

/**
 * 文件存储（统一接口；开发期本地磁盘 Mock，生产 sys-oss 接阿里云 OSS）
 */
public interface FileStorage {

    /**
     * 存储文件，返回可访问 URL
     *
     * @param data 文件内容
     * @param path 相对路径（如 product/2026/10/xxx.jpg）
     */
    String store(byte[] data, String path);

    /**
     * 读取文件内容
     */
    byte[] read(String path);

    /**
     * 删除文件
     */
    void delete(String path);
}
