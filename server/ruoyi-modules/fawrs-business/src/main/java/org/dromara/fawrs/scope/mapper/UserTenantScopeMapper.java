package org.dromara.fawrs.scope.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.dromara.fawrs.scope.domain.UserTenantScope;

/**
 * 平台子账号-企业数据范围授权 Mapper
 */
@Mapper
public interface UserTenantScopeMapper extends BaseMapper<UserTenantScope> {
}
