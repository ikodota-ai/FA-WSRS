package org.dromara.fawrs.qrcode.service;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.billing.service.BillingParamService;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class QrcodeClaimConfigService {

    public static final String KEY_MIN_AMOUNT = "qrcode.claim.min_amount_fen";
    public static final String KEY_TICKET_HOURS = "qrcode.claim.ticket_hours";
    public static final String ENV_MIN_AMOUNT = "FAWRS_INTEGRATION_QRCODE_MIN_REDPACK_FEN";
    public static final String LEGACY_ENV_MIN_AMOUNT = "FAWRS_QRCODE_MIN_REDPACK_FEN";

    public static final int DEFAULT_MIN_AMOUNT_FEN = 100;
    public static final int MAX_MIN_AMOUNT_FEN = 199999;
    public static final int DEFAULT_TICKET_HOURS = 24;
    public static final int MAX_TICKET_HOURS = 168;

    private final Environment environment;
    private final BillingParamService billingParamService;

    public int minimumAmountFen() {
        Integer environmentValue = parseBounded(environment.getProperty(ENV_MIN_AMOUNT),
            DEFAULT_MIN_AMOUNT_FEN, MAX_MIN_AMOUNT_FEN);
        if (environmentValue == null) {
            environmentValue = parseBounded(environment.getProperty(LEGACY_ENV_MIN_AMOUNT),
                DEFAULT_MIN_AMOUNT_FEN, MAX_MIN_AMOUNT_FEN);
        }
        if (environmentValue != null) {
            return environmentValue;
        }
        Integer platformValue = parseBounded(
            billingParamService.platformValue(KEY_MIN_AMOUNT, null),
            DEFAULT_MIN_AMOUNT_FEN, MAX_MIN_AMOUNT_FEN);
        return platformValue == null ? DEFAULT_MIN_AMOUNT_FEN : platformValue;
    }

    public int claimTicketHours() {
        Integer platformValue = parseBounded(
            billingParamService.platformValue(KEY_TICKET_HOURS, null), 1, MAX_TICKET_HOURS);
        return platformValue == null ? DEFAULT_TICKET_HOURS : platformValue;
    }

    public void validatePlatformValue(String key, String value) {
        if (KEY_MIN_AMOUNT.equals(key)) {
            Integer parsed = parseBounded(value, DEFAULT_MIN_AMOUNT_FEN, MAX_MIN_AMOUNT_FEN);
            if (parsed == null) {
                throw new ServiceException("最低红包金额必须是 " + DEFAULT_MIN_AMOUNT_FEN
                    + "～" + MAX_MIN_AMOUNT_FEN + " 之间的整数（分）");
            }
        } else if (KEY_TICKET_HOURS.equals(key)) {
            Integer parsed = parseBounded(value, 1, MAX_TICKET_HOURS);
            if (parsed == null) {
                throw new ServiceException("领奖票据有效期必须是 1～" + MAX_TICKET_HOURS + " 之间的整数（小时）");
            }
        }
    }

    private Integer parseBounded(String value, int minimum, int maximum) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return parsed >= minimum && parsed <= maximum ? parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
