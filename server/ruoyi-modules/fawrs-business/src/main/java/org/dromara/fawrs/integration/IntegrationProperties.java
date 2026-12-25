package org.dromara.fawrs.integration;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 第三方集成配置（平台级；凭证开发期留空 + Mock 降级）
 * 每个域 provider 选择实现：mock=本地模拟 disabled=关闭 其余为真实厂商（凭证到位后切换）
 */
@Data
@Component
@ConfigurationProperties(prefix = "fawrs.integration")
public class IntegrationProperties {

    /** 是否允许微信/企微/代发/资金链路使用演示通道；生产环境必须关闭 */
    private boolean wechatMockAllowed = true;

    private Ocr ocr = new Ocr();
    private Sms sms = new Sms();
    private Pay pay = new Pay();
    private Mp mp = new Mp();
    private Erp erp = new Erp();
    private Qrcode qrcode = new Qrcode();
    private Storage storage = new Storage();

    @Data
    public static class Ocr {
        /** mock / disabled / baidu */
        private String provider = "mock";
        private Baidu baidu = new Baidu();

        @Data
        public static class Baidu {
            private String apiKey;
            private String secretKey;
        }
    }

    @Data
    public static class Sms {
        /** mock / disabled / aliyun */
        private String provider = "mock";
        private Aliyun aliyun = new Aliyun();

        @Data
        public static class Aliyun {
            private String accessKeyId;
            private String accessKeySecret;
            /** 短信签名 */
            private String signName;
            /** 接入点 */
            private String endpoint = "dysmsapi.aliyuncs.com";
        }
    }

    @Data
    public static class Pay {
        /** mock / disabled / wechat */
        private String provider = "mock";
        private Wechat wechat = new Wechat();

        @Data
        public static class Wechat {
            /** 商户号 */
            private String mchId;
            /** 公众号/小程序 appid */
            private String appId;
            /** APIv3 密钥（AES-GCM 解密回调资源） */
            private String apiV3Key;
            /** 商户 API 证书序列号 */
            private String merchantSerialNo;
            /** 商户 API 私钥（apiclient_key.pem 内容或文件路径） */
            private String privateKey;
            /** 微信支付平台证书（验签用，PEM 内容或文件路径） */
            private String platformCert;
            /** 微信支付公钥（新版公钥模式，PEM 内容或文件路径） */
            private String platformPublicKey;
            /** 微信支付公钥 ID（对应回调 Wechatpay-Serial） */
            private String platformPublicKeyId;
            /** 支付结果回调地址（公网可达） */
            private String notifyUrl;
        }
    }

    @Data
    public static class Mp {
        /** mock / disabled / wechat（公众号 + 第三方平台代发） */
        private String provider = "mock";
        private Wechat wechat = new Wechat();

        @Data
        public static class Wechat {
            private String componentAppId;
            private String componentAppSecret;
            private String componentToken;
            private String componentAesKey;
            /** 公众号 appId（模板消息） */
            private String mpAppId;
            /** 公众号 appSecret（模板消息） */
            private String mpAppSecret;
            /** 第三方平台授权回跳地址（公网，指向 /fawrs/wechatopen/landing） */
            private String authRedirectUri;
            /** 公众号网页授权回跳地址（公网，指向 /fawrs/mp/oauth/callback） */
            private String oauthRedirectUri;
            /** 微信 API 接入点（默认 https://api.weixin.qq.com；联调/演练可指向本地 Mock 端点） */
            private String apiBase;
            /** 代发模板库模板 ID（小程序代码模板，微信第三方平台后台「模板库」取得） */
            private String templateId;
            /** 代发版本描述（commit user_desc，缺省「门店端 {version}」） */
            private String templateDesc;
            /** ext.json 注入的服务端地址（生产 API 公网地址，如 https://api.example.com；缺省走 request 合法域名占位） */
            private String releaseApiBase;
            /** 审核通过自动发布（默认 false=人工点发布；true=审核通过事件驱动自动 release） */
            private boolean autoRelease = false;
        }
    }

    @Data
    public static class Erp {
        /** demo / disabled / <厂商适配器名> */
        private String provider = "demo";
        /** 租户 app_secret AES 加密密钥（16 字节；生产用环境变量覆盖） */
        private String secretKey = "fawrs-erp-devkey";
        private Demo demo = new Demo();

        @Data
        public static class Demo {
            /** 故障注入：下一次推送销售单强制失败（联调/测试用） */
            private boolean failNextPush = false;
        }
    }

    @Data
    public static class Qrcode {
        /** 企业活码 HMAC 密钥的 AES 加密密钥（16 字节；生产用环境变量覆盖） */
        private String secretKey = "fawrs-qrc-devkey";
        /** 单个现金红包最低金额（分，默认 100=1 元） */
        private Integer minRedpackFen = 100;
        /** 领奖落地 H5 基础地址（QR 内容=baseUrl?c=唯一值&s=防伪sign；生产指向企业 H5 域名） */
        private String claimBaseUrl = "http://127.0.0.1:8081/fawrs/qrcode/r";
        /** 企微 API 基础地址（仅联调/演练覆盖指向本地桩；生产留空用官方） */
        private String weworkApiBase = "https://qyapi.weixin.qq.com";
        /** 微信支付 API 基础地址（仅联调/演练覆盖指向本地 HTTP 桩；生产必须为官方 HTTPS） */
        private String payApiBase = "https://api.mch.weixin.qq.com";
    }

    @Data
    public static class Storage {
        /** local / sys-oss（阿里云 OSS，走框架 sys_oss） */
        private String provider = "local";
        /** local 模式的磁盘目录 */
        private String localDir = "./data/upload";
        /** local 模式的访问 URL 前缀 */
        private String localUrlPrefix = "/file/";
    }
}
