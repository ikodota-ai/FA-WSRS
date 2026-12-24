package org.dromara.fawrs.qrcode.service;

import cn.hutool.crypto.digest.HMac;
import cn.hutool.crypto.digest.HmacAlgorithm;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimTicket;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Service
@RequiredArgsConstructor
public class QrcodeClaimTicketService {

    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeWeworkBindMapper bindMapper;
    private final QrcodeSecretService secretService;
    private final IntegrationProperties integrationProperties;
    private final QrcodeClaimConfigService claimConfigService;

    public QrcodeClaimTicket issue(Long bindId, Long codeId) {
        QrcodeUniqueCode code = codeByIdGlobal(codeId);
        if (code == null) {
            throw new ServiceException("溯源码不存在");
        }
        return TenantHelper.dynamic(code.getTenantId(), () -> {
            QrcodeWeworkBind bind = bindMapper.selectById(bindId);
            if (bind == null || !codeId.equals(bind.getCodeId())) {
                throw new ServiceException("企微绑定关系无效");
            }
            long expiresAt = Instant.now()
                .plusSeconds(claimConfigService.claimTicketHours() * 3600L).getEpochSecond();
            String payload = payload(bindId, codeId, expiresAt);
            String token = payload + "." + hmac(code.getTenantId(), payload);
            return new QrcodeClaimTicket(token, bindId, codeId,
                LocalDateTime.ofInstant(Instant.ofEpochSecond(expiresAt), ZoneId.systemDefault()));
        });
    }

    public QrcodeClaimTicket parse(String token) {
        if (token == null) {
            throw invalid();
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 5 || !"v1".equals(parts[0])) {
            throw invalid();
        }
        try {
            long bindId = Long.parseLong(parts[1]);
            long codeId = Long.parseLong(parts[2]);
            long expiresAt = Long.parseLong(parts[3]);
            if (expiresAt <= Instant.now().getEpochSecond()) {
                throw invalid();
            }
            QrcodeUniqueCode code = codeByIdGlobal(codeId);
            if (code == null) {
                throw invalid();
            }
            String payload = payload(bindId, codeId, expiresAt);
            String expected = hmac(code.getTenantId(), payload);
            if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                parts[4].getBytes(StandardCharsets.UTF_8))) {
                throw invalid();
            }
            TenantHelper.dynamic(code.getTenantId(), () -> {
                QrcodeWeworkBind bind = bindMapper.selectOne(new LambdaQueryWrapper<QrcodeWeworkBind>()
                    .eq(QrcodeWeworkBind::getId, bindId)
                    .eq(QrcodeWeworkBind::getCodeId, codeId)
                    .last("limit 1"));
                if (bind == null) {
                    throw invalid();
                }
                return null;
            });
            return new QrcodeClaimTicket(token, bindId, codeId,
                LocalDateTime.ofInstant(Instant.ofEpochSecond(expiresAt), ZoneId.systemDefault()));
        } catch (NumberFormatException ex) {
            throw invalid();
        }
    }

    public String ticketUrl(String token) {
        String base = integrationProperties.getQrcode().getClaimBaseUrl();
        String root = base.endsWith("/r") ? base.substring(0, base.length() - 2) : base;
        return root + "/claim/ticket?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }

    public QrcodeUniqueCode codeByIdGlobal(Long codeId) {
        return TenantHelper.ignore(() -> codeMapper.selectById(codeId));
    }

    private String payload(long bindId, long codeId, long expiresAt) {
        return "v1." + bindId + "." + codeId + "." + expiresAt;
    }

    private String hmac(String tenantId, String payload) {
        HMac hmac = new HMac(HmacAlgorithm.HmacSHA256,
            secretService.ensureSecret(tenantId).getBytes(StandardCharsets.UTF_8));
        return hmac.digestHex(payload);
    }

    private ServiceException invalid() {
        return new ServiceException("领取链接无效或已过期，请重新添加企业微信获取");
    }
}
