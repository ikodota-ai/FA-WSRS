package org.dromara.system.service;

import org.dromara.system.domain.SysTenant;
import org.dromara.system.domain.bo.SysTenantBo;

/**
 * 企业创建后的业务初始化扩展点，由业务模块实现，避免系统模块反向依赖。
 */
public interface TenantCreatedHook {

    void afterCreated(SysTenantBo bo, SysTenant tenant);

    default void afterStatusChanged(String tenantId, String status) {
    }
}
