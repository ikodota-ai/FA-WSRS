package org.dromara.fawrs.qrcode.service;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodePrize;
import org.dromara.fawrs.qrcode.mapper.QrcodePrizeMapper;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.List;

@Service
@RequiredArgsConstructor
public class QrcodeRewardDrawService {

    private static final int PROBABILITY_BASE = 10000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final QrcodePrizeService prizeService;
    private final QrcodePrizeMapper prizeMapper;

    public QrcodeRewardDecision drawAndOccupy(QrcodeActivity activity) {
        List<QrcodePrize> prizes = prizeService.listEnabled(activity.getId());
        int roll = RANDOM.nextInt(PROBABILITY_BASE);
        QrcodePrize selected = selectNormal(prizes, roll);
        if (selected != null) {
            QrcodeRewardDecision decision = occupy(activity, selected, false);
            if (decision != null) {
                return decision;
            }
        }
        QrcodeRewardDecision fallback = occupyFallback(activity);
        if (fallback == null) {
            throw new ServiceException("活动奖品已发完，敬请关注下期");
        }
        return fallback;
    }

    static QrcodePrize selectNormal(List<QrcodePrize> prizes, int roll) {
        int cursor = 0;
        for (QrcodePrize prize : prizes) {
            if (QrcodePrize.FALLBACK_YES.equals(prize.getIsFallback())) {
                continue;
            }
            int probability = Math.max(0, Math.min(PROBABILITY_BASE,
                prize.getProbabilityBp() == null ? 0 : prize.getProbabilityBp()));
            cursor += probability;
            if (roll < cursor) {
                return prize;
            }
        }
        return null;
    }

    public QrcodeRewardDecision occupyFallback(QrcodeActivity activity) {
        QrcodePrize fallback = prizeService.listEnabled(activity.getId()).stream()
            .filter(prize -> QrcodePrize.FALLBACK_YES.equals(prize.getIsFallback()))
            .findFirst().orElse(null);
        return fallback == null ? null : occupy(activity, fallback, true);
    }

    public void release(String tenantId, Long prizeId) {
        if (prizeId != null) {
            prizeMapper.release(tenantId, prizeId);
        }
    }

    private QrcodeRewardDecision occupy(QrcodeActivity activity, QrcodePrize prize, boolean fallback) {
        int updated = prizeMapper.occupy(activity.getTenantId(), prize.getId());
        if (updated != 1) {
            return null;
        }
        return new QrcodeRewardDecision(prize.getId(), prize.getName(), amountOf(prize), fallback);
    }

    private int amountOf(QrcodePrize prize) {
        if (QrcodePrize.AMOUNT_RANDOM.equals(prize.getAmountType())) {
            int min = prize.getMinFen() == null ? 0 : prize.getMinFen();
            int max = prize.getMaxFen() == null ? min : prize.getMaxFen();
            return min + RANDOM.nextInt(Math.max(1, max - min + 1));
        }
        return prize.getAmountFen() == null ? 0 : prize.getAmountFen();
    }
}
