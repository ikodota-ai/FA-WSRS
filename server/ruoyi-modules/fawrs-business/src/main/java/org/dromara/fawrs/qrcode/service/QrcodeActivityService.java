package org.dromara.fawrs.qrcode.service;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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

    public TableDataInfo<QrcodeActivity> page(String keyword, String status, PageQuery pageQuery) {
        Page<QrcodeActivity> page = activityMapper.selectPage(pageQuery.build(), new LambdaQueryWrapper<QrcodeActivity>()
            .and(StringUtils.isNotBlank(keyword), w -> w.like(QrcodeActivity::getName, keyword))
            .eq(StringUtils.isNotBlank(status), QrcodeActivity::getStatus, status)
            .orderByDesc(QrcodeActivity::getId));
        return TableDataInfo.build(page);
    }

    public QrcodeActivity detail(Long id) {
        return requireActivity(id);
    }

    public Long create(QrcodeActivity activity) {
        validateRewardRule(activity.getRewardRule());
        validateTimeWindow(activity, false);
        activity.setId(null);
        activity.setTenantId(LoginHelper.getTenantId());
        activity.setStatus(QrcodeActivity.STATUS_DRAFT);
        activity.setBudgetUsedFen(0L);
        if (activity.getPerUserLimit() == null || activity.getPerUserLimit() < 1) {
            activity.setPerUserLimit(1);
        }
        if (activity.getBudgetLimitFen() == null || activity.getBudgetLimitFen() < 0) {
            activity.setBudgetLimitFen(0L);
        }
        activity.setCreateBy(LoginHelper.getUserId());
        activity.setCreateTime(LocalDateTime.now());
        activityMapper.insert(activity);
        return activity.getId();
    }

    public void edit(Long id, QrcodeActivity body) {
        QrcodeActivity activity = requireActivity(id);
        if (QrcodeActivity.STATUS_FINISHED.equals(activity.getStatus())) {
            throw new ServiceException("活动已结束，不可编辑");
        }
        validateRewardRule(body.getRewardRule());
        validateTimeWindow(body, false);
        QrcodeActivity update = new QrcodeActivity();
        update.setId(activity.getId());
        update.setName(body.getName());
        update.setClaimStartTime(body.getClaimStartTime());
        update.setClaimEndTime(body.getClaimEndTime());
        update.setRewardRule(body.getRewardRule());
        update.setPerUserLimit(body.getPerUserLimit());
        update.setBudgetLimitFen(body.getBudgetLimitFen());
        update.setMerchantScope(body.getMerchantScope());
        update.setTraceConfig(body.getTraceConfig());
        update.setRemark(body.getRemark());
        update.setUpdateBy(LoginHelper.getUserId());
        update.setUpdateTime(LocalDateTime.now());
        activityMapper.updateById(update);
    }

    /**
     * 状态流转：0→1（启用校验）/1⇄2/1,2→3（终态）
     */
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
            validateRewardRule(activity.getRewardRule());
            validateTimeWindow(activity, true);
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
        Map<String, Object> rule;
        try {
            rule = JSONUtil.parseObj(rewardRule);
        } catch (Exception e) {
            throw new ServiceException("红包规则不是合法 JSON");
        }
        String type = (String) rule.get("type");
        if ("fixed".equals(type)) {
            long amount = ((Number) rule.getOrDefault("amountFen", 0)).longValue();
            if (amount <= 0) {
                throw new ServiceException("固定红包金额必须大于 0（分）");
            }
        } else if ("random".equals(type)) {
            long min = ((Number) rule.getOrDefault("minFen", 0)).longValue();
            long max = ((Number) rule.getOrDefault("maxFen", 0)).longValue();
            if (min <= 0 || max < min) {
                throw new ServiceException("随机红包区间不合法（0 < minFen ≤ maxFen）");
            }
        } else {
            throw new ServiceException("红包规则 type 仅支持 fixed/random");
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
}
