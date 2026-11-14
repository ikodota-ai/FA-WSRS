package org.dromara.fawrs.scope.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.dromara.fawrs.scope.domain.UserStoreScope;

/**
 * 子账号-门店数据范围授权 Mapper
 */
@Mapper
public interface UserStoreScopeMapper extends BaseMapper<UserStoreScope> {
}
