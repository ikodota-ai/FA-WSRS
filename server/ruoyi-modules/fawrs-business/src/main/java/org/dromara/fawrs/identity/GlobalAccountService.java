package org.dromara.fawrs.identity;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.system.domain.SysUser;
import org.dromara.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 全局账号体系（体验优化 M15）：admin 端账号全局唯一 → 登录免选公司
 * 唯一性：开户/子账号创建统一走 assertUsernameGloballyFree；
 * 反查：登录未填公司时按账号反查租户，唯一匹配直接登录，多匹配要求补公司编号。
 */
@Service
@RequiredArgsConstructor
public class GlobalAccountService {

    private final SysUserMapper userMapper;

    public String tenantAdminUsername(String tenantId) {
        if (StringUtils.isBlank(tenantId)) {
            throw new ServiceException("企业编号不能为空");
        }
        return "admin@" + tenantId;
    }

    public String tenantUsername(String prefix, String tenantId) {
        if (StringUtils.isBlank(tenantId)) {
            throw new ServiceException("企业编号不能为空");
        }
        return withSuffix(prefix, "@" + tenantId, 30);
    }

    public String merchantUsername(String prefix, String merchantCode) {
        if (StringUtils.isBlank(merchantCode)) {
            throw new ServiceException("商家编号不能为空");
        }
        return withSuffix(prefix, "@m" + merchantCode, 80);
    }

    private String withSuffix(String prefix, String suffix, int maxLength) {
        String normalized = prefix == null ? "" : prefix.trim();
        if (normalized.isEmpty()) {
            throw new ServiceException("登录账号前缀不能为空");
        }
        if (normalized.contains("@") || normalized.chars().anyMatch(Character::isWhitespace)) {
            throw new ServiceException("登录账号前缀不能包含空格或 @，后缀由系统自动生成");
        }
        if (normalized.length() + suffix.length() > maxLength) {
            throw new ServiceException("登录账号前缀过长，最多 " + (maxLength - suffix.length()) + " 个字符");
        }
        return normalized + suffix;
    }

    /**
     * 账号全局唯一校验（开户/子账号创建；账号是免选公司登录的前提）
     */
    public void assertUsernameGloballyFree(String userName) {
        Long count = TenantHelper.ignore(() -> userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getUserName, userName).eq(SysUser::getDelFlag, "0")));
        if (count != null && count > 0) {
            throw new ServiceException("该登录账号已被使用（账号全局唯一，用于免选公司登录）：" + userName);
        }
    }

    /**
     * 按账号反查租户（登录未填公司时调用）
     * 0 匹配=账号不存在；多匹配=提示补公司编号（历史重名数据的兜底路径）
     */
    public String resolveTenantByUsername(String userName) {
        List<SysUser> users = TenantHelper.ignore(() -> userMapper.selectList(new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getUserName, userName).eq(SysUser::getDelFlag, "0")));
        Set<String> tenantIds = users.stream().map(SysUser::getTenantId)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        if (tenantIds.isEmpty()) {
            throw new ServiceException("账号不存在，请检查输入");
        }
        if (tenantIds.size() > 1) {
            throw new ServiceException("该账号存在于多个企业，请补充公司编号登录");
        }
        return tenantIds.iterator().next();
    }
}
