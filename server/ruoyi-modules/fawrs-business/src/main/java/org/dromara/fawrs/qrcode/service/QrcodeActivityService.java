package org.dromara.fawrs.qrcode.service;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 活码活动管理（PRD 18.8 灵活配置）
 * 状态机：0草稿 → 1启用 ⇄ 2停用 → 3结束（终态）；草稿可删；启用前校验时间窗与红包规则
 */
@Service
@RequiredArgsConstructor
public class QrcodeActivityService {

    private final QrcodeActivityMapper activityMapper;
    private final QrcodeUniqueCodeMapper uniqueCodeMapper;
    private final QrcodePrizeService prizeService;
    private final QrcodeClaimConfigService claimConfigService;
    private final TenantWeworkConfigService weworkConfigService;

    public TableDataInfo<QrcodeActivity> page(String keyword, String status, PageQuery pageQuery) {
        Page<QrcodeActivity> page = activityMapper.selectPage(pageQuery.build(), new LambdaQueryWrapper<QrcodeActivity>()
            .and(StringUtils.isNotBlank(keyword), w -> w.like(QrcodeActivity::getName, keyword))
            .eq(StringUtils.isNotBlank(status), QrcodeActivity::getStatus, status)
            .orderByDesc(QrcodeActivity::getId));
        return TableDataInfo.build(page);
    }

    public QrcodeActivity detail(Long id) {
        QrcodeActivity activity = requireActivity(id);
        prizeService.enrich(activity);
        return activity;
    }

    public int minRedpackFen() {
        return claimConfigService.minimumAmountFen();
    }

    @Transactional(rollbackFor = Exception.class)
    public Long create(QrcodeActivity activity) {
        boolean claimEnabled = resolveClaimEnabled(activity.getClaimEnabled(), true);
        activity.setClaimEnabled(claimEnabled ? "1" : "0");
        activity.setWecomStaffCheck(normalizeWecomStaffCheck(activity.getWecomStaffCheck()));
        activity.setLocationPolicy(QrcodeActivity.normalizeLocationPolicy(activity.getLocationPolicy()));
        activity.setMallMode(normalizeMallMode(activity.getMallMode()));
        validateClaimConfig(activity, false);
        if (!claimEnabled) {
            activity.setRewardRule(null);
        }
        activity.setId(null);
        activity.setTenantId(LoginHelper.getTenantId());
        activity.setStatus(QrcodeActivity.STATUS_DRAFT);
        activity.setBudgetUsedFen(0L);
        activity.setPerUserLimit(0);
        if (activity.getBudgetLimitFen() == null || activity.getBudgetLimitFen() < 0) {
            activity.setBudgetLimitFen(0L);
        }
        activity.setCreateBy(LoginHelper.getUserId());
        activity.setCreateTime(LocalDateTime.now());
        activityMapper.insert(activity);
        if (claimEnabled && QrcodePrizeService.isPool(activity.getRewardRule())) {
            prizeService.savePrizes(activity, activity.getPrizes(), true);
        }
        return activity.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void edit(Long id, QrcodeActivity body) {
        QrcodeActivity activity = requireActivity(id);
        if (QrcodeActivity.STATUS_FINISHED.equals(activity.getStatus())) {
            throw new ServiceException("活动已结束，不可编辑");
        }
        boolean claimEnabled = resolveClaimEnabled(body.getClaimEnabled(),
            QrcodeActivity.claimEnabled(activity));
        body.setClaimEnabled(claimEnabled ? "1" : "0");
        body.setWecomStaffCheck(normalizeWecomStaffCheck(body.getWecomStaffCheck()));
        body.setLocationPolicy(QrcodeActivity.normalizeLocationPolicy(body.getLocationPolicy()));
        body.setMallMode(normalizeMallMode(body.getMallMode()));
        validateClaimConfig(body, false);
        body.setId(activity.getId());
        body.setTenantId(activity.getTenantId());
        QrcodeActivity update = new QrcodeActivity();
        update.setId(activity.getId());
        update.setName(body.getName());
        update.setClaimEnabled(body.getClaimEnabled());
        update.setWecomStaffCheck(body.getWecomStaffCheck());
        update.setLocationPolicy(body.getLocationPolicy());
        update.setMallMode(body.getMallMode());
        update.setClaimStartTime(body.getClaimStartTime());
        update.setClaimEndTime(body.getClaimEndTime());
        update.setRewardRule(claimEnabled ? body.getRewardRule() : null);
        update.setPerUserLimit(0);
        update.setBudgetLimitFen(body.getBudgetLimitFen());
        update.setMerchantScope(body.getMerchantScope());
        update.setTraceConfig(body.getTraceConfig());
        update.setRemark(body.getRemark());
        update.setUpdateBy(LoginHelper.getUserId());
        update.setUpdateTime(LocalDateTime.now());
        activityMapper.updateById(update);
        if (!claimEnabled) {
            activityMapper.update(null, new LambdaUpdateWrapper<QrcodeActivity>()
                .eq(QrcodeActivity::getId, activity.getId())
                .set(QrcodeActivity::getRewardRule, null));
        } else if (QrcodePrizeService.isPool(body.getRewardRule()) && body.getPrizes() != null) {
            prizeService.savePrizes(body, body.getPrizes(), true);
        }
    }

    static String normalizeWecomStaffCheck(String value) {
        if (StringUtils.isBlank(value)) {
            return "0";
        }
        if (!"0".equals(value) && !"1".equals(value)) {
            throw new ServiceException("当前员工企微校验开关只能为 0 或 1");
        }
        return value;
    }

    static String normalizeMallMode(String value) {
        if (StringUtils.isBlank(value) || "OFF".equals(value)) {
            return "OFF";
        }
        throw new ServiceException("当前版本商城分销检查仅支持 OFF，请关闭后再保存");
    }

    /**
     * 状态流转：0→1（启用校验）/1⇄2/1,2→3（终态）
     */
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, String target) {
        QrcodeActivity activity = requireActivity(id);
        String current = activity.getStatus();
        boolean ok = switch (target) {
            case QrcodeActivity.STATUS_ENABLED ->
                QrcodeActivity.STATUS_DRAFT.equals(current) || QrcodeActivity.STATUS_DISABLED.equals(current);
            case QrcodeActivity.STATUS_DISABLED -> QrcodeActivity.STATUS_ENABLED.equals(current);
            case QrcodeActivity.STATUS_FINISHED ->
                QrcodeActivity.STATUS_ENABLED.equals(current) || QrcodeActivity.STATUS_DISABLED.equals(current)
                    || QrcodeActivity.STATUS_DRAFT.equals(current);
            default -> false;
        };
        if (!ok) {
            throw new ServiceException("不支持的状态流转：" + current + " → " + target);
        }
        if (QrcodeActivity.STATUS_ENABLED.equals(target)) {
            validateClaimConfig(activity, true);
        }
        QrcodeActivity update = new QrcodeActivity();
        update.setId(activity.getId());
        update.setStatus(target);
        update.setUpdateBy(LoginHelper.getUserId());
        update.setUpdateTime(LocalDateTime.now());
        activityMapper.updateById(update);
    }

    /**
     * 删除（仅草稿且无已生成码）
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        QrcodeActivity activity = requireActivity(id);
        if (!QrcodeActivity.STATUS_DRAFT.equals(activity.getStatus())) {
            throw new ServiceException("仅草稿状态可删除");
        }
        Long codes = uniqueCodeMapper.selectCount(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getActivityId, id));
        if (codes != null && codes > 0) {
            throw new ServiceException("活动已生成唯一码，不可删除");
        }
        prizeService.deleteByActivity(id);
        activityMapper.deleteById(id);
    }

    public QrcodeActivity requireActivity(Long id) {
        QrcodeActivity activity = activityMapper.selectById(id);
        if (activity == null) {
            throw new ServiceException("活动不存在", 404);
        }
        return activity;
    }

    /**
     * 红包规则校验：JSON + type=fixed(amountFen>0) / random(0<minFen<=maxFen)
     */
    @SuppressWarnings("unchecked")
    public void validateRewardRule(String rewardRule) {
        int minimum = claimConfigService.minimumAmountFen();
        Map<String, Object> rule;
        try {
            rule = JSONUtil.parseObj(rewardRule);
        } catch (Exception e) {
            throw new ServiceException("红包规则不是合法 JSON");
        }
        String type = (String) rule.get("type");
        if (QrcodePrizeService.RULE_TYPE_POOL.equals(type)) {
            prizeService.validateRule(rewardRule);
        } else if ("fixed".equals(type)) {
            long amount = ((Number) rule.getOrDefault("amountFen", 0)).longValue();
            if (amount < minimum) {
                throw new ServiceException("固定红包金额不能低于 " + minimum + " 分");
            }
            weworkConfigService.validateCurrentAmountLimit((int) amount);
        } else if ("random".equals(type)) {
            long min = ((Number) rule.getOrDefault("minFen", 0)).longValue();
            long max = ((Number) rule.getOrDefault("maxFen", 0)).longValue();
            if (min < minimum || max < min) {
                throw new ServiceException("随机红包区间不合法（minFen ≥ " + minimum + " 且 maxFen ≥ minFen）");
            }
            weworkConfigService.validateCurrentAmountLimit((int) max);
        } else {
            throw new ServiceException("红包规则 type 仅支持 fixed/random/pool");
        }
    }

    private void validateTimeWindow(QrcodeActivity activity, boolean forEnable) {
        LocalDateTime start = activity.getClaimStartTime();
        LocalDateTime end = activity.getClaimEndTime();
        if (start != null && end != null && !end.isAfter(start)) {
            throw new ServiceException("领奖结束时间必须晚于开始时间");
        }
        if (forEnable && (start == null || end == null)) {
            throw new ServiceException("启用前请设置领奖开始/结束时间");
        }
    }

    private boolean resolveClaimEnabled(String requested, boolean defaultValue) {
        if (requested == null) {
            return defaultValue;
        }
        if (!"0".equals(requested) && !"1".equals(requested)) {
            throw new ServiceException("领奖开关不合法");
        }
        return "1".equals(requested);
    }

    private void validateClaimConfig(QrcodeActivity activity, boolean forEnable) {
        if (!QrcodeActivity.claimEnabled(activity)) {
            return;
        }
        validateRewardRule(activity.getRewardRule());
        validateTimeWindow(activity, forEnable);
        if (forEnable && QrcodePrizeService.isPool(activity.getRewardRule())) {
            prizeService.validateForEnable(activity);
        }
    }
}
