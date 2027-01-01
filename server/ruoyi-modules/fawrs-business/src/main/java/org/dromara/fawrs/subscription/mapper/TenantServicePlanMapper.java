package org.dromara.fawrs.subscription.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.dromara.fawrs.subscription.domain.TenantServicePlan;

@InterceptorIgnore(tenantLine = "true")
public interface TenantServicePlanMapper extends BaseMapper<TenantServicePlan> {
}
