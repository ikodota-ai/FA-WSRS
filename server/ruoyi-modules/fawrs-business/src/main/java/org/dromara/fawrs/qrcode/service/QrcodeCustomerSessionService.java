package org.dromara.fawrs.qrcode.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkCustomer;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkCustomerMapper;
import org.redisson.api.RBucket;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class QrcodeCustomerSessionService {

    public static final String SESSION_COOKIE = "fawrs_qr_sid";
    public static final Duration SESSION_TTL = Duration.ofDays(7);
    private static final Duration OAUTH_STATE_TTL = Duration.ofMinutes(10);
    private static final String OAUTH_STATE_KEY = "global:fawrs:qrcode:oauth-state:";
    private static final String SESSION_KEY = "global:fawrs:qrcode:customer-session:";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final QrcodeWeworkCustomerMapper customerMapper;

    public record OAuthState(String tenantId, Long codeId, String nonce) {
    }

    public String createOAuthState(QrcodeUniqueCode code) {
        if (code == null || code.getId() == null || StringUtils.isBlank(code.getTenantId())) {
            throw new ServiceException("溯源码上下文无效");
        }
        String state = randomToken(32);
        String nonce = randomToken(16);
        RedisUtils.getClient().<String>getBucket(OAUTH_STATE_KEY + state)
            .set(code.getTenantId() + "|" + code.getId() + "|" + nonce, OAUTH_STATE_TTL);
        return state;
    }

    public OAuthState consumeOAuthState(String state) {
        if (StringUtils.isBlank(state)) {
            throw new ServiceException("授权状态缺失，请重新扫码");
        }
        String value = RedisUtils.getClient().<String>getBucket(OAUTH_STATE_KEY + state).getAndDelete();
        if (StringUtils.isBlank(value)) {
            throw new ServiceException("授权状态已使用或已过期，请重新扫码");
        }
        String[] parts = value.split("\\|", -1);
        if (parts.length != 3) {
            throw new ServiceException("授权状态无效，请重新扫码");
        }
        try {
            return new OAuthState(parts[0], Long.parseLong(parts[1]), parts[2]);
        } catch (NumberFormatException ex) {
            throw new ServiceException("授权状态无效，请重新扫码");
        }
    }

    public String createSession(Long customerId, String tenantId, String externalUseridHash) {
        if (customerId == null || StringUtils.isBlank(tenantId) || StringUtils.isBlank(externalUseridHash)) {
            throw new ServiceException("顾客会话身份无效");
        }
        String sessionId = randomToken(32);
        RedisUtils.getClient().<String>getBucket(SESSION_KEY + sessionId)
            .set(tenantId + "|" + customerId + "|" + externalUseridHash, SESSION_TTL);
        return sessionId;
    }

    public Optional<QrcodeWeworkCustomer> currentCustomer(String sessionId) {
        if (StringUtils.isBlank(sessionId)) {
            return Optional.empty();
        }
        RBucket<String> bucket = RedisUtils.getClient().getBucket(SESSION_KEY + sessionId);
        String value = bucket.get();
        if (StringUtils.isBlank(value)) {
            return Optional.empty();
        }
        String[] parts = value.split("\\|", -1);
        if (parts.length != 3) {
            return Optional.empty();
        }
        try {
            Long customerId = Long.parseLong(parts[1]);
            QrcodeWeworkCustomer customer = TenantHelper.dynamic(parts[0], () -> customerMapper.selectOne(
                new LambdaQueryWrapper<QrcodeWeworkCustomer>()
                    .eq(QrcodeWeworkCustomer::getId, customerId)
                    .eq(QrcodeWeworkCustomer::getTenantId, parts[0])
                    .eq(QrcodeWeworkCustomer::getExternalUseridHash, parts[2])
                    .last("limit 1")));
            if (customer == null) {
                return Optional.empty();
            }
            bucket.expire(SESSION_TTL);
            return Optional.of(customer);
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
    }

    private String randomToken(int byteLength) {
        byte[] bytes = new byte[byteLength];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
