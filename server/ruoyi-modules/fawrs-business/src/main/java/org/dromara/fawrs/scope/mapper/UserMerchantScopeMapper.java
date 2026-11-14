package org.dromara.fawrs.scope.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.dromara.fawrs.scope.domain.UserMerchantScope;

/**
 * 子账号-商家数据范围授权 Mapper
 */
@Mapper
public interface UserMerchantScopeMapper extends BaseMapper<UserMerchantScope> {
}
