package org.dromara.fawrs.commission;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.service.CommissionAmountCalculator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class CommissionAmountCalculatorTest {

    @Test
    void calculatesFivePercentFromTagPriceInFen() {
        assertEquals(995, CommissionAmountCalculator.calculateFen(
            new BigDecimal("199.00"), new BigDecimal("5.00")));
    }

    @Test
    void roundsHalfUpToWholeFen() {
        assertEquals(51, CommissionAmountCalculator.calculateFen(
            new BigDecimal("10.10"), new BigDecimal("5.00")));
    }

    @Test
    void rejectsMissingOrNegativeTagPrice() {
        assertThrows(ServiceException.class, () -> CommissionAmountCalculator.calculateFen(
            null, new BigDecimal("5.00")));
        assertThrows(ServiceException.class, () -> CommissionAmountCalculator.calculateFen(
            new BigDecimal("-0.01"), new BigDecimal("5.00")));
    }

    @Test
    void rejectsRateOutsideZeroToHundred() {
        assertThrows(ServiceException.class, () -> CommissionAmountCalculator.calculateFen(
            new BigDecimal("100.00"), new BigDecimal("-0.01")));
        assertThrows(ServiceException.class, () -> CommissionAmountCalculator.calculateFen(
            new BigDecimal("100.00"), new BigDecimal("100.01")));
    }
}
