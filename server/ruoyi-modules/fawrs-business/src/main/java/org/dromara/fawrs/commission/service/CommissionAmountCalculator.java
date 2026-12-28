package org.dromara.fawrs.commission.service;

import org.dromara.common.core.exception.ServiceException;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class CommissionAmountCalculator {

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    private CommissionAmountCalculator() {
    }

    /**
     * 吊牌价（元）× 百分比，结果按分四舍五入。
     */
    public static int calculateFen(BigDecimal tagPrice, BigDecimal ratePercent) {
        if (tagPrice == null || tagPrice.signum() < 0) {
            throw new ServiceException("佣金吊牌价不能为空或负数");
        }
        if (ratePercent == null || ratePercent.signum() < 0
            || ratePercent.compareTo(ONE_HUNDRED) > 0) {
            throw new ServiceException("佣金比例必须在 0～100 之间");
        }
        BigDecimal amountFen = tagPrice.movePointRight(2)
            .multiply(ratePercent)
            .divide(ONE_HUNDRED, 0, RoundingMode.HALF_UP);
        try {
            return amountFen.intValueExact();
        } catch (ArithmeticException e) {
            throw new ServiceException("佣金金额超出允许范围");
        }
    }
}
