package org.dromara.fawrs.qrcode.service;

import cn.hutool.crypto.digest.DigestUtil;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.redis.utils.RedisUtils;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 匿名定位上报的码、IP 双维度限流。
 */
@Component
@RequiredArgsConstructor
public class QrcodeLocationRateLimiter {

    private static final String KEY_PREFIX = "fawrs:qrcode:location:rate:";
    private static final int CODE_LIMIT_PER_MINUTE = 30;
    private static final int IP_LIMIT_PER_MINUTE = 120;

    public void check(Long codeId, String ip) {
        if (!tryAcquire("code:" + codeId, CODE_LIMIT_PER_MINUTE)
            || !tryAcquire("ip:" + DigestUtil.sha256Hex(ip == null ? "unknown" : ip), IP_LIMIT_PER_MINUTE)) {
            throw new ServiceException("定位上报过于频繁，请稍后再试");
        }
    }

    private boolean tryAcquire(String key, int limit) {
        String redisKey = KEY_PREFIX + key;
        long current = RedisUtils.getClient().getAtomicLong(redisKey).incrementAndGet();
        if (current == 1) {
            RedisUtils.getClient().getAtomicLong(redisKey).expire(Duration.ofMinutes(1));
        }
        return current <= limit;
    }
}
