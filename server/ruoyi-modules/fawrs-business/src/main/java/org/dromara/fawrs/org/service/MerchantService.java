package org.dromara.fawrs.org.service;

import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.identity.GlobalAccountService;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 商家管理（批发商后台）
 */
@Service
@RequiredArgsConstructor
public class MerchantService {

    private final MerchantMapper merchantMapper;
    private final UserScopeService userScopeService;
    private final GlobalAccountService globalAccountService;

    public TableDataInfo<Merchant> pageList(String keyword, String status, PageQuery pageQuery) {
        UserScope scope = userScopeService.current();
        LambdaQueryWrapper<Merchant> wrapper = new LambdaQueryWrapper<Merchant>()
            .and(StringUtils.isNotBlank(keyword), w -> w.like(Merchant::getName, keyword).or().like(Merchant::getCode, keyword))
            .eq(StringUtils.isNotBlank(status), Merchant::getStatus, status)
            .orderByDesc(Merchant::getId);
        userScopeService.applyMerchantQuery(wrapper, Merchant::getId, scope);
        Page<Merchant> page = merchantMapper.selectPage(pageQuery.build(), wrapper);
        return TableDataInfo.build(page);
    }

    public Merchant getById(Long id) {
        Merchant merchant = merchantMapper.selectById(id);
        if (merchant == null) {
            throw new ServiceException("商家不存在");
        }
        userScopeService.checkMerchantVisible(userScopeService.current(), id);
        merchant.setPassword(null);
        return merchant;
    }

    public String add(Merchant merchant, String rawPassword) {
        validate(merchant);
        if (merchant.getCode().length() < 5) {
            throw new ServiceException("新商家编号至少 5 位");
        }
        if (StringUtils.isBlank(rawPassword)) {
            throw new ServiceException("初始密码不能为空");
        }
        merchant.setUsername(globalAccountService.merchantUsername(merchant.getUsername(), merchant.getCode()));
        checkCodeUnique(merchant.getCode(), null);
        checkUsernameUnique(merchant.getUsername());
        merchant.setId(null);
        merchant.setTenantId(LoginHelper.getTenantId());
        merchant.setPassword(BCrypt.hashpw(rawPassword));
        merchant.setStatus("0");
        merchant.setFailedAttempts(0);
        merchant.setCreateTime(LocalDateTime.now());
        merchantMapper.insert(merchant);
        // 受限子账号新建商家：自动授权给自己（全量角色无需授权行）
        UserScope scope = userScopeService.current();
        if (!scope.all()) {
            userScopeService.grantMerchant(LoginHelper.getUserId(), merchant.getId());
        }
        return merchant.getUsername();
    }

    public void edit(Merchant merchant) {
        validate(merchant);
        Merchant exist = merchantMapper.selectById(merchant.getId());
        if (exist == null) {
            throw new ServiceException("商家不存在");
        }
        userScopeService.checkMerchantVisible(userScopeService.current(), merchant.getId());
        checkCodeUnique(merchant.getCode(), merchant.getId());
        merchant.setUsername(null);
        merchant.setPassword(null);
        merchant.setFailedAttempts(null);
        merchant.setLockedUntil(null);
        merchant.setUpdateTime(LocalDateTime.now());
        merchantMapper.updateById(merchant);
    }

    public void changeStatus(Long id, String status) {
        userScopeService.checkMerchantVisible(userScopeService.current(), id);
        Merchant merchant = new Merchant();
        merchant.setId(id);
        merchant.setStatus(status);
        merchant.setUpdateTime(LocalDateTime.now());
        merchantMapper.updateById(merchant);
    }

    public void resetPassword(Long id, String rawPassword) {
        if (StringUtils.isBlank(rawPassword)) {
            throw new ServiceException("新密码不能为空");
        }
        userScopeService.checkMerchantVisible(userScopeService.current(), id);
        Merchant merchant = new Merchant();
        merchant.setId(id);
        merchant.setPassword(BCrypt.hashpw(rawPassword));
        merchant.setFailedAttempts(0);
        merchant.setLockedUntil(null);
        merchant.setUpdateTime(LocalDateTime.now());
        merchantMapper.updateById(merchant);
    }

    private void validate(Merchant merchant) {
        if (StringUtils.isBlank(merchant.getCode()) || StringUtils.isBlank(merchant.getName())) {
            throw new ServiceException("商家编码与名称不能为空");
        }
    }

    private void checkCodeUnique(String code, Long excludeId) {
        // 商家编码全局唯一（门店端凭编码登录，编码即租户定位依据）
        Long count = TenantHelper.ignore(() -> merchantMapper.selectCount(new LambdaQueryWrapper<Merchant>()
            .eq(Merchant::getCode, code)
            .ne(excludeId != null, Merchant::getId, excludeId)));
        if (count > 0) {
            throw new ServiceException("商家编码已存在：" + code);
        }
    }

    private void checkUsernameUnique(String username) {
        Long count = TenantHelper.ignore(() -> merchantMapper.selectCount(new LambdaQueryWrapper<Merchant>()
            .eq(Merchant::getUsername, username)));
        if (count != null && count > 0) {
            throw new ServiceException("商家老板登录账号已存在：" + username);
        }
    }
}
