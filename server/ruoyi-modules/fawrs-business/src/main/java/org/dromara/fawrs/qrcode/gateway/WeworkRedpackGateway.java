package org.dromara.fawrs.qrcode.gateway;

import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.net.ssl.SSLContext;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
@Slf4j
@RequiredArgsConstructor
public class WeworkRedpackGateway implements RedpackGateway {

    private static final String SEND_PATH = "/mmpaymkttransfers/sendworkwxredpack";
    private static final String QUERY_PATH = "/mmpaymkttransfers/queryworkwxredpack";
    private static final String DEFAULT_PAY_BASE = "https://api.mch.weixin.qq.com";
    private static final Set<String> DEFINITE_FAILURE_CODES = Set.of(
        "NOTENOUGH", "SIGN_ERROR", "PARAM_ERROR", "XML_ERROR", "NO_AUTH", "NO_COMPETENCE",
        "API_METHOD_CLOSED", "ILLEGAL_APPID", "MONEY_LIMIT", "SEND_FAILED", "FATAL_ERROR",
        "CA_ERROR", "OPENID_ERROR", "SENDNUM_LIMIT", "SENDAMOUNT_LIMIT", "RCVDAMOUNT_LIMIT",
        "FREQ_LIMIT"
    );

    private final TenantWeworkConfigService configService;
    private final IntegrationProperties properties;
    private final WeworkPaySigner signer;
    private final WeworkMerchantTls merchantTls;

    @Override
    public String channel() {
        return "wework_redpack";
    }

    @Override
    public RedpackResult send(RedpackCommand command) {
        TenantWeworkConfig config = requiredConfig(command.tenantId());
        if (StringUtils.isBlank(command.openid())) {
            return new RedpackResult(RedpackStatus.FAILED, null, "OPENID_MISSING",
                "领取用户 openid 尚未转换");
        }
        String apiV2Key = configService.apiV2KeyOf(config);
        String paySecret = configService.paySecretOf(config);

        Map<String, String> fields = new HashMap<>();
        fields.put("mch_billno", command.mchBillNo());
        fields.put("mch_id", config.getMchId());
        fields.put("wxappid", config.getCorpId());
        fields.put("agentid", config.getPayAgentId());
        fields.put("re_openid", command.openid());
        fields.put("total_amount", String.valueOf(command.amountFen()));
        fields.put("wishing", "感谢参与，祝您生活愉快");
        fields.put("act_name", truncateUtf8(StringUtils.blankToDefault(
            command.activityName(), "扫码溯源领奖"), 32));
        fields.put("remark", "商品溯源扫码领奖");
        fields.put("scene_id", "PRODUCT_1");
        fields.put("nonce_str", nonce());
        fields.put("workwx_sign", signer.signWorkWx(fields, paySecret));
        fields.put("sign", signer.signPay(fields, apiV2Key));
        return execute(config, SEND_PATH, fields, true);
    }

    @Override
    public RedpackResult query(RedpackCommand command) {
        TenantWeworkConfig config = requiredConfig(command.tenantId());
        String apiV2Key = configService.apiV2KeyOf(config);
        Map<String, String> fields = new HashMap<>();
        fields.put("mch_billno", command.mchBillNo());
        fields.put("mch_id", config.getMchId());
        fields.put("appid", config.getCorpId());
        fields.put("nonce_str", nonce());
        fields.put("sign", signer.signPay(fields, apiV2Key));
        return execute(config, QUERY_PATH, fields, false);
    }

    RedpackStatus classifyTransportError(Exception exception) {
        return RedpackStatus.UNKNOWN;
    }

    RedpackStatus classifyReturnCode(String returnCode, String errCode) {
        String code = upper(errCode);
        if ("SYSTEMERROR".equals(code) || "PROCESSING".equals(code)) {
            return RedpackStatus.UNKNOWN;
        }
        if (DEFINITE_FAILURE_CODES.contains(code)) {
            return RedpackStatus.FAILED;
        }
        if (StringUtils.isBlank(code) && "FAIL".equalsIgnoreCase(returnCode)) {
            return RedpackStatus.FAILED;
        }
        return RedpackStatus.UNKNOWN;
    }

    private RedpackResult execute(TenantWeworkConfig config, String path,
                                  Map<String, String> fields, boolean send) {
        HttpResponse<String> response;
        try {
            response = httpClient(config).send(
                HttpRequest.newBuilder(URI.create(payApiBase() + path))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "text/xml; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(toXml(fields), StandardCharsets.UTF_8))
                    .build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return unknown("TRANSPORT_INTERRUPTED", "支付通道请求被中断，请使用原单号查询");
        } catch (Exception e) {
            log.warn("[企微红包] 通信异常 tenant={} mchBillNo={} errorType={}",
                config.getTenantId(), fields.get("mch_billno"), e.getClass().getSimpleName());
            return unknown("TRANSPORT_ERROR", "支付通道通信异常，请使用原单号查询");
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            return unknown("HTTP_" + response.statusCode(), "支付通道 HTTP 异常，请使用原单号查询");
        }
        if (StringUtils.isBlank(response.body())) {
            return unknown("EMPTY_RESPONSE", "支付通道返回为空，请使用原单号查询");
        }

        Map<String, String> result;
        try {
            result = parseXml(response.body());
        } catch (Exception e) {
            log.warn("[企微红包] 响应 XML 无法解析 tenant={} mchBillNo={}",
                config.getTenantId(), fields.get("mch_billno"));
            return unknown("INVALID_XML", "支付通道响应无法解析，请使用原单号查询");
        }

        String returnCode = result.get("return_code");
        String resultCode = result.get("result_code");
        String errCode = result.get("err_code");
        String reason = firstNonBlank(result.get("err_code_des"), result.get("return_msg"),
            result.get("reason"));
        if (!"SUCCESS".equalsIgnoreCase(returnCode) || !"SUCCESS".equalsIgnoreCase(resultCode)) {
            RedpackStatus status = classifyReturnCode(returnCode, errCode);
            String code = StringUtils.defaultIfBlank(errCode,
                StringUtils.defaultIfBlank(returnCode, "PAY_FAILED"));
            return new RedpackResult(status, null, StrUtil.maxLength(code, 64),
                StrUtil.maxLength(StringUtils.defaultIfBlank(reason, "支付通道未明确受理"), 500));
        }
        if (!send) {
            return queryStatus(result);
        }
        return new RedpackResult(RedpackStatus.SUCCESS, result.get("send_listid"), null, null);
    }

    private RedpackResult queryStatus(Map<String, String> result) {
        String status = upper(result.get("status"));
        String orderNo = firstNonBlank(result.get("detail_id"), result.get("send_listid"));
        String reason = result.get("reason");
        if ("SENT".equals(status) || "RECEIVED".equals(status)) {
            return new RedpackResult(RedpackStatus.SUCCESS, orderNo, null, null);
        }
        if ("FAILED".equals(status) || "REFUND".equals(status) || "RFUND_ING".equals(status)) {
            return new RedpackResult(RedpackStatus.FAILED, orderNo, status,
                StrUtil.maxLength(StringUtils.defaultIfBlank(reason, "红包发放失败"), 500));
        }
        return unknown(StringUtils.defaultIfBlank(status, "PROCESSING"),
            StringUtils.defaultIfBlank(reason, "红包仍在处理中"));
    }

    private HttpClient httpClient(TenantWeworkConfig config) {
        HttpClient.Builder builder = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5));
        if (payApiBase().startsWith("https://")) {
            byte[] certificate = configService.payCertOf(config);
            if (certificate == null || certificate.length == 0) {
                throw new ServiceException("企微红包商户证书未配置");
            }
            String password = configService.payCertPasswordOf(config);
            SSLContext sslContext = merchantTls.sslContext(certificate, password);
            builder.sslContext(sslContext);
        }
        return builder.build();
    }

    private TenantWeworkConfig requiredConfig(String tenantId) {
        TenantWeworkConfig config = configService.getByTenant(tenantId);
        if (config == null || StringUtils.isBlank(config.getCorpId())
            || StringUtils.isBlank(config.getMchId()) || StringUtils.isBlank(config.getPayAgentId())) {
            throw new ServiceException("企微红包租户配置不完整");
        }
        return config;
    }

    private String payApiBase() {
        String base = properties.getQrcode().getPayApiBase();
        if (StringUtils.isBlank(base)) {
            base = DEFAULT_PAY_BASE;
        }
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    private static RedpackResult unknown(String code, String reason) {
        return new RedpackResult(RedpackStatus.UNKNOWN, null, code, reason);
    }

    private static String nonce() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static String upper(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (StringUtils.isNotBlank(value)) {
                return value;
            }
        }
        return null;
    }

    private static String truncateUtf8(String value, int maxBytes) {
        if (value == null) {
            return null;
        }
        String result = value;
        while (result.getBytes(StandardCharsets.UTF_8).length > maxBytes && !result.isEmpty()) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static String toXml(Map<String, String> fields) {
        StringBuilder xml = new StringBuilder("<xml>");
        fields.forEach((name, value) -> {
            if (StringUtils.isNotBlank(value)) {
                xml.append('<').append(name).append('>')
                    .append(escapeXml(value)).append("</").append(name).append('>');
            }
        });
        return xml.append("</xml>").toString();
    }

    private static String escapeXml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;")
            .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static Map<String, String> parseXml(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        Document document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        Map<String, String> fields = new HashMap<>();
        NodeList children = document.getDocumentElement().getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE) {
                Element element = (Element) node;
                fields.put(element.getTagName(), element.getTextContent());
            }
        }
        return fields;
    }
}
