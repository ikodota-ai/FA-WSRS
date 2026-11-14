package org.dromara.fawrs.license.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 授权许可用租户计数（企业 = 套餐 900001 的租户）
 */
@Mapper
public interface LicenseTenantMapper {

    @Select("select count(*) from sys_tenant where package_id = 900001 and del_flag = '0'")
    int countWholesalers();
}
