package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 租户级微信凭证（PRD §18.9：企微 corpid/secret + 企业支付商户号 + 联系我 config_id；
 * AES 加密存储；provider mock/wework 切换，留空=Mock 降级）
 */
@Data
@TableName("tenant_wework_config")
public class TenantWeworkConfig {

    /** 通道：Mock 模拟（默认） */
    public static final String PROVIDER_MOCK = "mock";
    /** 通道：企业微信（企微红包，契约先行） */
    public static final String PROVIDER_WEWORK = "wework";
    /** 通道：新版微信商家转账 */
    public static final String PROVIDER_WX_TRANSFER = "wx_transfer";
    /** 新版转账：每笔由用户确认收款 */
    public static final String TRANSFER_MODE_CONFIRM = "confirm";
    /** 新版转账：首次授权后免确认 */
    public static final String TRANSFER_MODE_AUTO = "auto";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 发放通道（mock模拟/wework企业微信） */
    private String provider;
    /** 新版商家转账模式 confirm/auto */
    private String transferMode;
    /** 企业微信 corpid */
    private String corpId;
    /** unionid 所属微信开放平台应用 AppID（可选） */
    private String openPlatformAppid;
    /** 企微应用 secret（AES 加密存储） */
    private String corpSecretEnc;
    /** 企微自建应用 agentid（OAuth 换 external_userid/消息发送） */
    private String agentId;
    /** 企业支付商户号 */
    private String mchId;
    /** 收款 openid 所属 AppID */
    private String transferAppid;
    /** 微信转账场景 ID */
    private String transferSceneId;
    /** 转账场景报备信息 JSON */
    private String transferSceneReport;
    /** 微信支付 APIv3 密钥（AES 加密存储） */
    private String apiV3KeyEnc;
    /** 商户 API 私钥（AES 加密存储） */
    private String merchantPrivateKeyEnc;
    /** 商户证书序列号 */
    private String merchantCertSerial;
    /** 微信支付公钥 ID */
    private String wechatpayPublicKeyId;
    /** 微信支付公钥（AES 加密存储） */
    private String wechatpayPublicKeyEnc;
    /** 本商户单笔转账上限（分） */
    private Integer transferSingleMaxFen;
    private String apiV2KeyEnc;
    private byte[] payCertEnc;
    private String payCertPasswordEnc;
    /** 企微「联系我」活码 config_id */
    private String contactConfigId;
    /** 「联系我」二维码图片URL（落地页展示） */
    private String contactQrUrl;
    private String contactUserids;
    private String payAgentId;
    private String paySecretEnc;
    /** 企微回调 Token（「联系我」回调配置） */
    private String callbackToken;
    /** 企微回调 EncodingAESKey（43 位，AES 加密存储） */
    private String callbackAesKeyEnc;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
