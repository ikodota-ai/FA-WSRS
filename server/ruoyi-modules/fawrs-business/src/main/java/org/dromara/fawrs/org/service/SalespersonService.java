package org.dromara.fawrs.org.service;

import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 店员管理（批发商后台 + 门店端门店账号）
 */
@Service
@RequiredArgsConstructor
public class SalespersonService {

    private final SalespersonMapper salespersonMapper;

    public List<Salesperson> listByStore(Long storeId) {
        return salespersonMapper.selectList(new LambdaQueryWrapper<Salesperson>()
            .eq(Salesperson::getStoreId, storeId)
            .orderByDesc(Salesperson::getIsDefault)
            .orderByAsc(Salesperson::getId));
    }

    public void add(Long storeId, String tenantId, String name, String rawPassword) {
        if (StringUtils.isBlank(name)) {
            throw new ServiceException("店员姓名不能为空");
        }
        checkNameUnique(storeId, name, null);
        Salesperson staff = new Salesperson();
        staff.setTenantId(tenantId);
        staff.setStoreId(storeId);
        staff.setName(name);
        staff.setPassword(StringUtils.isBlank(rawPassword) ? null : BCrypt.hashpw(rawPassword));
        staff.setIsDefault("0");
        staff.setStatus("0");
        staff.setFailedAttempts(0);
        staff.setCreateTime(LocalDateTime.now());
        salespersonMapper.insert(staff);
    }

    /** 停用=软删（历史数据不受影响） */
    public void changeStatus(Long id, Long storeId, String status) {
        Salesperson exist = checkBelong(id, storeId);
        if ("1".equals(exist.getIsDefault()) && "1".equals(status)) {
            throw new ServiceException("默认店员不能停用，请先更换默认店员");
        }
        Salesperson staff = new Salesperson();
        staff.setId(id);
        staff.setStatus(status);
        staff.setUpdateTime(LocalDateTime.now());
        salespersonMapper.updateById(staff);
    }

    public void setDefault(Long id, Long storeId) {
        checkBelong(id, storeId);
        Salesperson clear = new Salesperson();
        clear.setIsDefault("0");
        clear.setUpdateTime(LocalDateTime.now());
        salespersonMapper.update(clear, new LambdaQueryWrapper<Salesperson>()
            .eq(Salesperson::getStoreId, storeId).eq(Salesperson::getIsDefault, "1"));
        Salesperson staff = new Salesperson();
        staff.setId(id);
        staff.setIsDefault("1");
        staff.setUpdateTime(LocalDateTime.now());
        salespersonMapper.updateById(staff);
    }

    public void resetPassword(Long id, Long storeId, String rawPassword) {
        if (StringUtils.isBlank(rawPassword)) {
            throw new ServiceException("新密码不能为空");
        }
        checkBelong(id, storeId);
        Salesperson staff = new Salesperson();
        staff.setId(id);
        staff.setPassword(BCrypt.hashpw(rawPassword));
        staff.setFailedAttempts(0);
        staff.setLockedUntil(null);
        staff.setUpdateTime(LocalDateTime.now());
        salespersonMapper.updateById(staff);
    }

    public void updateMallDistribution(String tenantId, Long id, Long storeId, String rawDistributionId) {
        Salesperson exist = checkBelong(id, storeId);
        if (!StringUtils.equals(exist.getTenantId(), tenantId)) {
            throw new ServiceException("店员不存在或不属于当前企业");
        }
        String distributionId = StringUtils.trimToNull(rawDistributionId);
        if (distributionId != null && distributionId.length() > 64) {
            throw new ServiceException("商城分销员ID不能超过64个字符");
        }
        if (distributionId != null) {
            Long count = salespersonMapper.selectCount(new LambdaQueryWrapper<Salesperson>()
                .eq(Salesperson::getTenantId, tenantId)
                .eq(Salesperson::getMallDistributionId, distributionId)
                .ne(Salesperson::getId, id));
            if (count != null && count > 0) {
                throw new ServiceException("该商城分销员ID已绑定其他店员");
            }
        }
        Salesperson update = new Salesperson();
        update.setId(id);
        update.setMallDistributionId(distributionId);
        update.setUpdateTime(LocalDateTime.now());
        salespersonMapper.updateById(update);
    }

    private Salesperson checkBelong(Long id, Long storeId) {
        Salesperson exist = salespersonMapper.selectById(id);
        if (exist == null || !exist.getStoreId().equals(storeId)) {
            throw new ServiceException("店员不存在或不属于该门店");
        }
        return exist;
    }

    private void checkNameUnique(Long storeId, String name, Long excludeId) {
        Long count = salespersonMapper.selectCount(new LambdaQueryWrapper<Salesperson>()
            .eq(Salesperson::getStoreId, storeId)
            .eq(Salesperson::getName, name)
            .ne(excludeId != null, Salesperson::getId, excludeId));
        if (count > 0) {
            throw new ServiceException("该门店下已存在同名店员：" + name);
        }
    }
}
