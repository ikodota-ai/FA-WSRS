package org.dromara.fawrs.qrcode.service;

import org.dromara.fawrs.qrcode.domain.QrcodePrize;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNull;

@Tag("dev")
class QrcodeRewardDrawPolicyTest {

    @Test
    void probabilityIntervalsLeaveUnallocatedRollsForFallback() {
        QrcodePrize first = normal("一等奖", 2000);
        QrcodePrize second = normal("二等奖", 1000);
        QrcodePrize fallback = new QrcodePrize();
        fallback.setIsFallback(QrcodePrize.FALLBACK_YES);
        List<QrcodePrize> prizes = List.of(first, second, fallback);

        assertSame(first, QrcodeRewardDrawService.selectNormal(prizes, 0));
        assertSame(first, QrcodeRewardDrawService.selectNormal(prizes, 1999));
        assertSame(second, QrcodeRewardDrawService.selectNormal(prizes, 2000));
        assertSame(second, QrcodeRewardDrawService.selectNormal(prizes, 2999));
        assertNull(QrcodeRewardDrawService.selectNormal(prizes, 3000));
        assertNull(QrcodeRewardDrawService.selectNormal(prizes, 9999));
    }

    private QrcodePrize normal(String name, int probabilityBp) {
        QrcodePrize prize = new QrcodePrize();
        prize.setName(name);
        prize.setProbabilityBp(probabilityBp);
        prize.setIsFallback(QrcodePrize.FALLBACK_NO);
        return prize;
    }
}
