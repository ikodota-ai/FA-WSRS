package org.dromara.fawrs.integration.ocr;

import cn.hutool.core.codec.Base64;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;

/**
 * 百度 OCR（通用文字识别 standard 版）；凭证在平台配置 fawrs.integration.ocr.baidu.*
 * 解析共用 TagParser；access_token 内存缓存（有效期 30 天，按 25 天刷新）
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "fawrs.integration.ocr.provider", havingValue = "baidu")
public class BaiduOcrService implements OcrService {

    private static final String TOKEN_URL = "https://aip.baidubce.com/oauth/2.0/token";
    private static final String OCR_URL = "https://aip.baidubce.com/rest/2.0/ocr/v1/general_basic";
    private static final long TOKEN_CACHE_MILLIS = 25L * 24 * 3600 * 1000;

    private final IntegrationProperties properties;

    private volatile String cachedToken;
    private volatile long tokenExpireAt;

    @Override
    public TagRecognition recognizeTag(byte[] image) {
        if (image == null || image.length == 0) {
            throw new ServiceException("识别图片不能为空");
        }
        String rawText = doRecognize(image);
        return TagParser.parse(rawText);
    }

    private String doRecognize(byte[] image) {
        String body = "image=" + URLEncoder.encode(Base64.encode(image), StandardCharsets.UTF_8)
            + "&language_type=CHN_ENG&detect_direction=true";
        try (HttpResponse response = HttpRequest.post(OCR_URL + "?access_token=" + accessToken())
            .header("Content-Type", "application/x-www-form-urlencoded")
            .body(body)
            .timeout(15000)
            .execute()) {
            JSONObject result = JSONUtil.parseObj(response.body());
            if (result.containsKey("error_code")) {
                log.error("[BAIDU-OCR] 识别失败 {}: {}", result.getStr("error_code"), result.getStr("error_msg"));
                throw new ServiceException("OCR 识别失败：" + result.getStr("error_msg"));
            }
            JSONArray words = result.getJSONArray("words_result");
            if (words == null || words.isEmpty()) {
                throw new ServiceException("未识别到文字，请重拍（保持吊牌平整、光线充足）");
            }
            return words.stream()
                .map(item -> ((JSONObject) item).getStr("words", ""))
                .collect(Collectors.joining("\n"));
        }
    }

    /**
     * 通道存活检查（channel-check）：client_credentials 取 access_token 验证凭证有效（不消耗识别次数）
     */
    public String checkLiveness() {
        accessToken();
        return "百度 OCR 授权成功（access_token 获取成功）";
    }

    private synchronized String accessToken() {
        if (cachedToken != null && System.currentTimeMillis() < tokenExpireAt) {
            return cachedToken;
        }
        IntegrationProperties.Ocr.Baidu baidu = properties.getOcr().getBaidu();
        if (StringUtils.isAnyBlank(baidu.getApiKey(), baidu.getSecretKey())) {
            throw new ServiceException("百度 OCR 凭证未配置（fawrs.integration.ocr.baidu）", 501);
        }
        String url = TOKEN_URL + "?grant_type=client_credentials&client_id=" + baidu.getApiKey()
            + "&client_secret=" + baidu.getSecretKey();
        try (HttpResponse response = HttpRequest.get(url).timeout(10000).execute()) {
            JSONObject result = JSONUtil.parseObj(response.body());
            String token = result.getStr("access_token");
            if (StringUtils.isBlank(token)) {
                throw new ServiceException("百度 OCR 授权失败：" + result.getStr("error_description", "未知错误"));
            }
            cachedToken = token;
            tokenExpireAt = System.currentTimeMillis() + TOKEN_CACHE_MILLIS;
            return token;
        }
    }
}
