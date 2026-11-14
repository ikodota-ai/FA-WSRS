package org.dromara.fawrs.billing.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 租户联系信息（sys_tenant 只读；提醒触达用）
 */
@Mapper
public interface TenantContactMapper {

    @Select("select contact_phone from sys_tenant where tenant_id = #{tenantId}")
    String contactPhone(@Param("tenantId") String tenantId);

    @Select("select company_name from sys_tenant where tenant_id = #{tenantId}")
    String companyName(@Param("tenantId") String tenantId);
}
