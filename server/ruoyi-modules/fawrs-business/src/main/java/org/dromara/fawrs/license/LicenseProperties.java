package org.dromara.fawrs.license;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * OEM 授权许可配置（默认关闭；OEM 交付时按需开启）
 */
@Data
@Component
@ConfigurationProperties(prefix = "fawrs.license")
public class LicenseProperties {

    /** 是否启用授权校验（默认 false 不启用） */
    private boolean enabled = false;

    /** 许可文件路径（相对工作目录或绝对路径） */
    private String file = "license.lic";

    /** RSA 公钥（Base64 X509 DER；私钥由软件方保管用于签发） */
    private String publicKey = "";

    /** 启动时许可无效的策略：readonly=降级只读（默认）；exit=拒绝启动 */
    private String onInvalid = "readonly";

    /** 运行期复检间隔（秒） */
    private long recheckSeconds = 300;
}
