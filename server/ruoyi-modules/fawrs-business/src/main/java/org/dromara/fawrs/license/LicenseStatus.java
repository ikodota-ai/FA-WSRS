package org.dromara.fawrs.license;

/**
 * 授权许可状态
 */
public enum LicenseStatus {
    /** 未启用（机制关闭，一切放行） */
    DISABLED,
    /** 有效 */
    VALID,
    /** 许可文件缺失 */
    MISSING_FILE,
    /** 许可文件格式错误 */
    INVALID_FORMAT,
    /** 验签失败（篡改或非本签发方） */
    INVALID_SIGNATURE,
    /** 机器指纹不匹配 */
    MACHINE_MISMATCH,
    /** 已过期 */
    EXPIRED,
    /** 超出批发商数量上限 */
    OVER_LIMIT
}
