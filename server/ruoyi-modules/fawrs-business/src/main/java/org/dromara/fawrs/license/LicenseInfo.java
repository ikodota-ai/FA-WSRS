package org.dromara.fawrs.license;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 许可文件 payload（签发方 JSON，固定键序生成，随 RSA 签名一并下发）
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class LicenseInfo {

    /** 签发方标识 */
    private String issuer = "";

    /** 绑定的机器指纹候选（sha256(mac|hostname) 列表；空 = 不绑机的浮动许可） */
    private List<String> machineCodes = new ArrayList<>();

    /** 到期日（含当日） */
    private LocalDate expiresAt;

    /** 批发商（套餐 900001 租户）数量上限；-1 = 不限 */
    private int tenantLimit = -1;

    /** 签发时间（展示用） */
    private String issuedAt = "";

    /** 备注（展示用） */
    private String note = "";
}
