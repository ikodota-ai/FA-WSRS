package org.dromara.fawrs.integration.sms;

import cn.hutool.core.net.URLEncoder;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.digest.HmacAlgorithm;
import cn.hutool.json.JSONUtil;
import cn.hutool.json.JSONObject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * 阿里云短信真实通道（ACS-HMAC-SHA1 签名 RPC；凭证留空报 501，开发期用 mock provider）
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "fawrs.integration.sms.provider", havingValue = "aliyun")
public class AliyunSmsService implements SmsService {

    private final IntegrationProperties properties;

    /**
     * 通道存活检查（channel-check）：phone 为空仅校验凭证齐全（不实发）；否则真实发送一条
     */
    public String checkLiveness(String phone, String templateCode, Map<String, String> params) {
        requireCredentials();
        if (StringUtils.isBlank(phone)) {
            return "凭证已配置（未实发；channel-check 传 phone 实发验证）";
        }
        send(phone, templateCode, params);
        return "已实发至 " + phone + "（模板 " + templateCode + "）";
    }

    @Override
    public void send(String phone, String templateCode, Map<String, String> params) {
        IntegrationProperties.Sms.Aliyun aliyun = requireCredentials();
        TreeMap<String, String> query = new TreeMap<>();
        query.put("AccessKeyId", aliyun.getAccessKeyId());
        query.put("Action", "SendSms");
        query.put("Format", "JSON");
        query.put("PhoneNumbers", phone);
        query.put("RegionId", "cn-hangzhou");
        query.put("SignName", aliyun.getSignName());
        query.put("SignatureMethod", "HMAC-SHA1");
        query.put("SignatureNonce", UUID.randomUUID().toString());
        query.put("SignatureVersion", "1.0");
        query.put("TemplateCode", templateCode);
        query.put("TemplateParam", JSONUtil.toJsonStr(params));
        query.put("Timestamp", DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'")
            .withZone(ZoneOffset.UTC).format(Instant.now()));
        query.put("Version", "2017-05-25");

        StringBuilder canonicalized = new StringBuilder();
        query.forEach((key, value) -> canonicalized.append('&')
            .append(percentEncode(key)).append('=').append(percentEncode(value)));
        String stringToSign = "GET&%2F&" + percentEncode(canonicalized.substring(1));
        String signature = SecureUtil.hmac(HmacAlgorithm.HmacSHA1,
                (aliyun.getAccessKeySecret() + "&").getBytes(StandardCharsets.UTF_8))
            .digestBase64(stringToSign, false);

        String url = "https://" + aliyun.getEndpoint() + "/?Signature=" + percentEncode(signature)
            + canonicalized;
        String resp = cn.hutool.http.HttpUtil.get(url, 8000);
        JSONObject json = JSONUtil.parseObj(resp);
        if (!"OK".equalsIgnoreCase(json.getStr("Code"))) {
            throw new ServiceException("阿里云短信发送失败 " + json.getStr("Code") + "：" + json.getStr("Message"));
        }
        log.info("[ALIYUN-SMS] 短信已发送 phone={} template={} bizId={}", phone, templateCode, json.getStr("BizId"));
    }

    private IntegrationProperties.Sms.Aliyun requireCredentials() {
        IntegrationProperties.Sms.Aliyun aliyun = properties.getSms().getAliyun();
        if (StringUtils.isBlank(aliyun.getAccessKeyId()) || StringUtils.isBlank(aliyun.getAccessKeySecret())
            || StringUtils.isBlank(aliyun.getSignName())) {
            throw new ServiceException("阿里云短信凭证未配置（fawrs.integration.sms.aliyun.accessKeyId/accessKeySecret/signName）", 501);
        }
        return aliyun;
    }

    /**
     * ACS 专用 URL 编码（RFC3986：+ → %20，* → %2A，%7E → ~）
     */
    private String percentEncode(String value) {
        return URLEncoder.DEFAULT.encode(value, StandardCharsets.UTF_8)
            .replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
    }
}
