package org.dromara.fawrs.subscription;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.subscription.domain.TenantServicePlan;
import org.dromara.fawrs.subscription.mapper.TenantServicePlanMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ServicePlanService {

    private final TenantServicePlanMapper planMapper;

    public List<TenantServicePlan> onShelf() {
        return planMapper.selectList(new LambdaQueryWrapper<TenantServicePlan>()
            .eq(TenantServicePlan::getStatus, "0")
            .orderByAsc(TenantServicePlan::getSort)
            .orderByAsc(TenantServicePlan::getId));
    }

    public List<TenantServicePlan> all() {
        return planMapper.selectList(new LambdaQueryWrapper<TenantServicePlan>()
            .orderByAsc(TenantServicePlan::getSort)
            .orderByAsc(TenantServicePlan::getId));
    }

    public TenantServicePlan save(TenantServicePlan plan) {
        validate(plan);
        LocalDateTime now = LocalDateTime.now();
        if (plan.getId() == null) {
            plan.setCreateTime(now);
            plan.setUpdateTime(now);
            if (plan.getStatus() == null) {
                plan.setStatus("0");
            }
            if (plan.getSort() == null) {
                plan.setSort(0);
            }
            planMapper.insert(plan);
        } else {
            TenantServicePlan existing = planMapper.selectById(plan.getId());
            if (existing == null) {
                throw new ServiceException("服务价格不存在");
            }
            plan.setUpdateTime(now);
            planMapper.updateById(plan);
        }
        return plan;
    }

    public void delete(Long id) {
        if (planMapper.selectById(id) == null) {
            throw new ServiceException("服务价格不存在");
        }
        planMapper.deleteById(id);
    }

    private void validate(TenantServicePlan plan) {
        if (plan == null || plan.getName() == null || plan.getName().isBlank()) {
            throw new ServiceException("套餐名称不能为空");
        }
        if (plan.getMonths() == null || plan.getMonths() <= 0 || plan.getMonths() > 120) {
            throw new ServiceException("服务月数须在 1~120 之间");
        }
        if (plan.getPrice() == null || plan.getPrice().signum() <= 0) {
            throw new ServiceException("售价必须大于 0");
        }
        if (plan.getStatus() != null && !"0".equals(plan.getStatus()) && !"1".equals(plan.getStatus())) {
            throw new ServiceException("状态值不正确");
        }
    }
}
