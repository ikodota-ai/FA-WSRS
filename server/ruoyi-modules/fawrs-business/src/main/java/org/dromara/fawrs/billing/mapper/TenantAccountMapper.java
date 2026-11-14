package org.dromara.fawrs.billing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.dromara.fawrs.billing.domain.TenantAccount;

/**
 * 租户计费账户
 */
public interface TenantAccountMapper extends BaseMapper<TenantAccount> {

    /**
     * 行锁查询（扣费事务内使用，防并发超扣）
     */
    @Select("select * from tenant_account where tenant_id = #{tenantId} for update")
    TenantAccount selectForUpdate(@Param("tenantId") String tenantId);

    /**
     * 乐观锁更新余额（双重防护：行锁 + version）
     */
    @Update("update tenant_account set balance = #{balance}, version = version + 1, update_time = now()"
        + " where tenant_id = #{tenantId} and version = #{version}")
    int updateBalance(@Param("tenantId") String tenantId, @Param("balance") int balance, @Param("version") int version);
}
