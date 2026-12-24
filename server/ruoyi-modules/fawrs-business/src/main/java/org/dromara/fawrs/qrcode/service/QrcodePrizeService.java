package org.dromara.fawrs.qrcode.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodePrize;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePrizeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class QrcodePrizeService {

    public static final String RULE_TYPE_POOL = "pool";
    public static final String QUANTITY_AUTO = "auto";
    public static final String QUANTITY_MANUAL = "manual";

    private final QrcodePrizeMapper prizeMapper;
    private final QrcodeActivityMapper activityMapper;
    private final QrcodeUniqueCodeMapper uniqueCodeMapper;
    private final QrcodePaymentOrderMapper paymentOrderMapper;
    private final QrcodeClaimConfigService claimConfigService;
    private final TenantWeworkConfigService weworkConfigService;

    public static boolean isPool(String rewardRule) {
        if (StringUtils.isBlank(rewardRule)) {
            return false;
        }
        try {
            return RULE_TYPE_POOL.equals(JSONUtil.parseObj(rewardRule).getStr("type"));
        } catch (Exception ignored) {
            return false;
        }
    }

    public static String quantityMode(String rewardRule) {
        try {
            return JSONUtil.parseObj(rewardRule).getStr("quantityMode", QUANTITY_MANUAL);
        } catch (Exception ignored) {
            return QUANTITY_MANUAL;
        }
    }

    public List<QrcodePrize> listByActivity(Long activityId) {
        return prizeMapper.selectList(new LambdaQueryWrapper<QrcodePrize>()
            .eq(QrcodePrize::getActivityId, activityId)
            .orderByAsc(QrcodePrize::getSortNo)
            .orderByAsc(QrcodePrize::getId));
    }

    public List<QrcodePrize> listEnabled(Long activityId) {
        return prizeMapper.selectList(new LambdaQueryWrapper<QrcodePrize>()
            .eq(QrcodePrize::getActivityId, activityId)
            .eq(QrcodePrize::getStatus, QrcodePrize.STATUS_ENABLED)
            .orderByAsc(QrcodePrize::getSortNo)
            .orderByAsc(QrcodePrize::getId));
    }

    public long codeTotal(Long activityId) {
        Long count = uniqueCodeMapper.selectCount(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getActivityId, activityId)
            .isNotNull(QrcodeUniqueCode::getUniqueValue)
            .ne(QrcodeUniqueCode::getUniqueValue, ""));
        return count == null ? 0 : count;
    }

    public long reportedTotal(Long activityId) {
        Long count = uniqueCodeMapper.selectCount(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getActivityId, activityId)
            .isNotNull(QrcodeUniqueCode::getUniqueValue)
            .ne(QrcodeUniqueCode::getUniqueValue, "")
            .in(QrcodeUniqueCode::getStatus,
                QrcodeUniqueCode.STATUS_REPORTED, QrcodeUniqueCode.STATUS_CLAIMED));
        return count == null ? 0 : count;
    }

    public void enrich(QrcodeActivity activity) {
        if (activity == null || activity.getId() == null) {
            return;
        }
        activity.setCodeTotal(codeTotal(activity.getId()));
        activity.setReportedTotal(reportedTotal(activity.getId()));
        List<QrcodePrize> prizes = listByActivity(activity.getId());
        if (prizes.isEmpty()) {
            activity.setPrizes(List.of());
            return;
        }
        Map<Long, OrderCounts> counts = orderCounts(activity.getId());
        for (QrcodePrize prize : prizes) {
            OrderCounts count = counts.getOrDefault(prize.getId(), new OrderCounts());
            prize.setSuccessQty(count.success);
            prize.setPendingQty(count.pending);
            prize.setFailedQty(count.failed);
            prize.setRemainingQty(Math.max(0, nz(prize.getTotalQty()) - nz(prize.getOccupiedQty())));
        }
        activity.setPrizes(prizes);
    }

    @Transactional(rollbackFor = Exception.class)
    public void savePrizes(QrcodeActivity activity, List<QrcodePrize> inputs, boolean enforceTotal) {
        if (!isPool(activity.getRewardRule())) {
            return;
        }
        String mode = validateRule(activity.getRewardRule());
        List<QrcodePrize> existing = listByActivity(activity.getId());
        Map<Long, QrcodePrize> existingById = new HashMap<>();
        for (QrcodePrize prize : existing) {
            existingById.put(prize.getId(), prize);
        }
        if (inputs != null) {
            for (QrcodePrize input : inputs) {
                if (input != null) {
                    input.setStatus(StringUtils.blankToDefault(input.getStatus(), QrcodePrize.STATUS_ENABLED));
                    input.setIsFallback(StringUtils.blankToDefault(input.getIsFallback(), QrcodePrize.FALLBACK_NO));
                }
            }
        }
        validateInputs(activity, inputs, existingById, mode, enforceTotal);

        Set<Long> retainedIds = new HashSet<>();
        LocalDateTime now = LocalDateTime.now();
        int index = 0;
        for (QrcodePrize input : inputs) {
            boolean fallback = QrcodePrize.FALLBACK_YES.equals(input.getIsFallback());
            input.setName(StringUtils.trim(input.getName()));
            input.setProbabilityBp(fallback ? 0 : nz(input.getProbabilityBp()));
            input.setSortNo(input.getSortNo() == null ? index : input.getSortNo());
            input.setStatus(StringUtils.blankToDefault(input.getStatus(), QrcodePrize.STATUS_ENABLED));
            if (input.getId() != null) {
                QrcodePrize old = existingById.get(input.getId());
                if (old == null) {
                    throw new ServiceException("奖项不存在或不属于当前活动");
                }
                retainedIds.add(input.getId());
                int occupied = nz(old.getOccupiedQty());
                if (nz(input.getTotalQty()) < occupied) {
                    throw new ServiceException("奖项「" + old.getName() + "」总份数不能低于已占用份数 " + occupied);
                }
                prizeMapper.update(null, new LambdaUpdateWrapper<QrcodePrize>()
                    .eq(QrcodePrize::getId, old.getId())
                    .eq(QrcodePrize::getActivityId, activity.getId())
                    .set(QrcodePrize::getName, input.getName())
                    .set(QrcodePrize::getAmountType, input.getAmountType())
                    .set(QrcodePrize::getAmountFen,
                        QrcodePrize.AMOUNT_FIXED.equals(input.getAmountType()) ? input.getAmountFen() : null)
                    .set(QrcodePrize::getMinFen,
                        QrcodePrize.AMOUNT_RANDOM.equals(input.getAmountType()) ? input.getMinFen() : null)
                    .set(QrcodePrize::getMaxFen,
                        QrcodePrize.AMOUNT_RANDOM.equals(input.getAmountType()) ? input.getMaxFen() : null)
                    .set(QrcodePrize::getProbabilityBp, input.getProbabilityBp())
                    .set(QrcodePrize::getTotalQty, input.getTotalQty())
                    .set(QrcodePrize::getIsFallback, input.getIsFallback())
                    .set(QrcodePrize::getStatus, input.getStatus())
                    .set(QrcodePrize::getSortNo, input.getSortNo())
                    .set(QrcodePrize::getUpdateTime, now));
            } else {
                input.setId(null);
                input.setTenantId(activity.getTenantId());
                input.setActivityId(activity.getId());
                input.setOccupiedQty(0);
                input.setCreateTime(now);
                input.setUpdateTime(now);
                prizeMapper.insert(input);
                retainedIds.add(input.getId());
            }
            index++;
        }

        for (QrcodePrize old : existing) {
            if (!retainedIds.contains(old.getId())) {
                if (nz(old.getOccupiedQty()) > 0) {
                    throw new ServiceException("奖项「" + old.getName() + "」已有发放占用，不能删除，可改为停用");
                }
                prizeMapper.deleteById(old.getId());
            }
        }

        if (QUANTITY_AUTO.equals(mode)) {
            recalculateAutoFallback(activity.getId());
        }
    }

    public void validateForEnable(QrcodeActivity activity) {
        if (!isPool(activity.getRewardRule())) {
            return;
        }
        String mode = validateRule(activity.getRewardRule());
        if (QUANTITY_AUTO.equals(mode)) {
            recalculateAutoFallback(activity.getId());
        }
        List<QrcodePrize> prizes = listByActivity(activity.getId());
        Map<Long, QrcodePrize> existing = new HashMap<>();
        for (QrcodePrize prize : prizes) {
            existing.put(prize.getId(), prize);
        }
        validateInputs(activity, prizes, existing, mode, true);
    }

    public void recalculateAutoFallback(Long activityId) {
        QrcodeActivity activity = activityMapper.selectById(activityId);
        if (activity == null) {
            return;
        }
        recalculateAutoFallback(activity);
    }

    public void recalculateAutoFallback(QrcodeActivity activity) {
        if (activity == null || !isPool(activity.getRewardRule())
            || !QUANTITY_AUTO.equals(quantityMode(activity.getRewardRule()))) {
            return;
        }
        List<QrcodePrize> prizes = listByActivity(activity.getId());
        QrcodePrize fallback = prizes.stream()
            .filter(item -> QrcodePrize.FALLBACK_YES.equals(item.getIsFallback()))
            .findFirst().orElse(null);
        if (fallback == null) {
            return;
        }
        int normalTotal = prizes.stream()
            .filter(item -> !QrcodePrize.FALLBACK_YES.equals(item.getIsFallback()))
            .mapToInt(item -> nz(item.getTotalQty()))
            .sum();
        long codeTotal = codeTotal(activity.getId());
        int fallbackTotal = (int) Math.max(0L, codeTotal - normalTotal);
        if (fallbackTotal < nz(fallback.getOccupiedQty())) {
            throw new ServiceException("自动保底份数不能低于已占用份数 " + fallback.getOccupiedQty());
        }
        prizeMapper.update(null, new LambdaUpdateWrapper<QrcodePrize>()
            .eq(QrcodePrize::getId, fallback.getId())
            .set(QrcodePrize::getTotalQty, fallbackTotal)
            .set(QrcodePrize::getUpdateTime, LocalDateTime.now()));
    }

    public void deleteByActivity(Long activityId) {
        prizeMapper.delete(new LambdaQueryWrapper<QrcodePrize>()
            .eq(QrcodePrize::getActivityId, activityId));
    }

    private void validateInputs(QrcodeActivity activity, List<QrcodePrize> inputs,
                                Map<Long, QrcodePrize> existingById, String mode, boolean enforceTotal) {
        if (inputs == null || inputs.isEmpty()) {
            throw new ServiceException("奖池至少需要一个保底奖项");
        }
        int minimum = claimConfigService.minimumAmountFen();
        int probabilityTotal = 0;
        int normalQuantityTotal = 0;
        int allQuantityTotal = 0;
        int fallbackCount = 0;
        for (QrcodePrize prize : inputs) {
            if (prize == null || StringUtils.isBlank(prize.getName())) {
                throw new ServiceException("奖项名称不能为空");
            }
            if (prize.getName().length() > 64) {
                throw new ServiceException("奖项名称不能超过64个字符");
            }
            boolean fallback = QrcodePrize.FALLBACK_YES.equals(prize.getIsFallback());
            if (!fallback && !QrcodePrize.FALLBACK_NO.equals(prize.getIsFallback())) {
                throw new ServiceException("奖项「" + prize.getName() + "」保底标记不合法");
            }
            if (!QrcodePrize.STATUS_ENABLED.equals(prize.getStatus())
                && !QrcodePrize.STATUS_DISABLED.equals(prize.getStatus())) {
                throw new ServiceException("奖项「" + prize.getName() + "」启用状态不合法");
            }
            if (fallback) {
                fallbackCount++;
                if (QrcodePrize.STATUS_DISABLED.equals(prize.getStatus())) {
                    throw new ServiceException("保底奖项不能停用；如需暂停活动，请停用整个活动");
                }
            } else {
                int probability = nz(prize.getProbabilityBp());
                if (probability < 0 || probability > 10000) {
                    throw new ServiceException("奖项「" + prize.getName() + "」概率须在 0~100% 之间");
                }
                probabilityTotal += probability;
                normalQuantityTotal += nz(prize.getTotalQty());
            }
            validateAmount(prize, minimum);
            int totalQty = nz(prize.getTotalQty());
            if (totalQty < 0) {
                throw new ServiceException("奖项「" + prize.getName() + "」份数不能小于0");
            }
            allQuantityTotal += totalQty;
            if (prize.getId() != null) {
                QrcodePrize old = existingById.get(prize.getId());
                if (old == null) {
                    throw new ServiceException("奖项不存在或不属于当前活动");
                }
                if (totalQty < nz(old.getOccupiedQty())) {
                    throw new ServiceException("奖项「" + prize.getName() + "」总份数不能低于已占用份数");
                }
            }
        }
        if (fallbackCount != 1) {
            throw new ServiceException("每个奖池必须且只能设置一个保底奖项");
        }
        if (probabilityTotal > 10000) {
            throw new ServiceException("普通奖项概率合计不能超过100%");
        }

        long codeTotal = activity.getId() == null ? 0 : codeTotal(activity.getId());
        if (enforceTotal && codeTotal > 0) {
            if (QUANTITY_AUTO.equals(mode) && normalQuantityTotal > codeTotal) {
                throw new ServiceException("普通奖项总份数不能超过当前溯源码数量 " + codeTotal);
            }
            if (QUANTITY_MANUAL.equals(mode) && allQuantityTotal > codeTotal) {
                throw new ServiceException("奖池总份数不能超过当前溯源码数量 " + codeTotal);
            }
        }
    }

    private void validateAmount(QrcodePrize prize, int minimum) {
        if (QrcodePrize.AMOUNT_FIXED.equals(prize.getAmountType())) {
            int amount = nz(prize.getAmountFen());
            if (amount < minimum) {
                throw new ServiceException("奖项「" + prize.getName() + "」固定金额不能低于 " + minimum + " 分");
            }
            weworkConfigService.validateCurrentAmountLimit(amount);
        } else if (QrcodePrize.AMOUNT_RANDOM.equals(prize.getAmountType())) {
            int min = nz(prize.getMinFen());
            int max = nz(prize.getMaxFen());
            if (min < minimum || max < min) {
                throw new ServiceException("奖项「" + prize.getName() + "」随机金额区间不合法");
            }
            weworkConfigService.validateCurrentAmountLimit(max);
        } else {
            throw new ServiceException("奖项「" + prize.getName() + "」金额方式不合法");
        }
    }

    public String validateRule(String rewardRule) {
        JSONObject rule = JSONUtil.parseObj(rewardRule);
        String mode = rule.getStr("quantityMode");
        if (!QUANTITY_AUTO.equals(mode) && !QUANTITY_MANUAL.equals(mode)) {
            throw new ServiceException("奖池份数模式仅支持 auto/manual");
        }
        return mode;
    }

    private Map<Long, OrderCounts> orderCounts(Long activityId) {
        QueryWrapper<QrcodePaymentOrder> query = new QueryWrapper<>();
        query.select("prize_id", "status", "count(*) AS order_count")
            .eq("activity_id", activityId)
            .isNotNull("prize_id")
            .groupBy("prize_id", "status");
        List<Map<String, Object>> rows = paymentOrderMapper.selectMaps(query);
        Map<Long, OrderCounts> result = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Long prizeId = longValue(row.get("prize_id"));
            if (prizeId == null) {
                prizeId = longValue(row.get("prizeId"));
            }
            if (prizeId == null) {
                continue;
            }
            OrderCounts counts = result.computeIfAbsent(prizeId, key -> new OrderCounts());
            String status = String.valueOf(row.getOrDefault("status", ""));
            Long countValue = longValue(row.getOrDefault("order_count", row.get("orderCount")));
            int count = countValue == null ? 0 : countValue.intValue();
            if (QrcodePaymentOrder.STATUS_SUCCESS.equals(status)) {
                counts.success += count;
            } else if (QrcodePaymentOrder.STATUS_FAILED.equals(status)) {
                counts.failed += count;
            } else {
                counts.pending += count;
            }
        }
        return result;
    }

    private static Long longValue(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }

    private static int nz(Integer value) {
        return value == null ? 0 : value;
    }

    private static class OrderCounts {
        private int success;
        private int pending;
        private int failed;
    }
}
