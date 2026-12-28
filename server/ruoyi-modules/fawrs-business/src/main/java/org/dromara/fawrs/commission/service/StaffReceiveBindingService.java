package org.dromara.fawrs.commission.service;

import cn.hutool.crypto.SecureUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.commission.domain.StaffReceiveBinding;
import org.dromara.fawrs.commission.mapper.StaffReceiveBindingMapper;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class StaffReceiveBindingService {

    private final StaffReceiveBindingMapper bindingMapper;
    private final TenantWeworkConfigService weworkConfigService;
    private final StaffWxIdentityClient identityClient;

    public Map<String, Object> view(String tenantId, Long salespersonId) {
        TenantWeworkConfig config = weworkConfigService.getByTenant(tenantId);
        String appid = config == null ? null : StringUtils.trimToNull(config.getTransferAppid());
        StaffReceiveBinding binding = find(tenantId, salespersonId, appid);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("appid", appid);
        result.put("configRequired", appid == null);
        result.put("bound", binding != null && StaffReceiveBinding.STATUS_BOUND.equals(binding.getStatus()));
        result.put("bindTime", binding == null ? null : binding.getBindTime());
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void bindFromMiniProgram(String tenantId, Long salespersonId, String jsCode,
                                    LocalDateTime now) {
        if (StringUtils.isBlank(jsCode)) {
            throw new ServiceException("缺少微信登录 code，请在微信小程序内重新发起绑定");
        }
        String appid = transferAppid(tenantId);
        StaffWxIdentityClient.Identity identity = identityClient.exchange(tenantId, jsCode.trim());
        if (!Objects.equals(appid, identity.appid())) {
            throw new ServiceException("当前小程序与佣金转账 AppID 不一致，无法绑定");
        }
        String openidHash = hash(tenantId, appid, identity.openid());
        StaffReceiveBinding sameOpenid = bindingMapper.selectOne(new LambdaQueryWrapper<StaffReceiveBinding>()
            .eq(StaffReceiveBinding::getTenantId, tenantId)
            .eq(StaffReceiveBinding::getAppid, appid)
            .eq(StaffReceiveBinding::getOpenidHash, openidHash)
            .last("limit 1"));
        if (sameOpenid != null && !salespersonId.equals(sameOpenid.getSalespersonId())) {
            throw new ServiceException("该微信已绑定其他店员，请联系管理员核对");
        }

        StaffReceiveBinding current = find(tenantId, salespersonId, appid);
        if (current == null) {
            current = new StaffReceiveBinding();
            current.setTenantId(tenantId);
            current.setSalespersonId(salespersonId);
            current.setAppid(appid);
            current.setCreateTime(now);
        }
        current.setOpenidCipher(weworkConfigService.encryptOpenid(identity.openid()));
        current.setOpenidHash(openidHash);
        current.setStatus(StaffReceiveBinding.STATUS_BOUND);
        current.setBindSource("MINI_PROGRAM");
        current.setBindTime(now);
        current.setUnbindTime(null);
        current.setUpdateTime(now);
        if (current.getId() == null) {
            bindingMapper.insert(current);
        } else {
            bindingMapper.updateById(current);
        }
    }

    public String requireOpenid(String tenantId, Long salespersonId, String appid) {
        StaffReceiveBinding binding = find(tenantId, salespersonId, appid);
        if (binding == null || !StaffReceiveBinding.STATUS_BOUND.equals(binding.getStatus())) {
            throw new ServiceException("店员尚未绑定微信收款身份，无法发起商家转账");
        }
        return weworkConfigService.decryptOpenid(binding.getOpenidCipher());
    }

    public StaffReceiveBinding requireBinding(String tenantId, Long salespersonId, String appid) {
        StaffReceiveBinding binding = find(tenantId, salespersonId, appid);
        if (binding == null || !StaffReceiveBinding.STATUS_BOUND.equals(binding.getStatus())) {
            throw new ServiceException("店员尚未绑定微信收款身份");
        }
        return binding;
    }

    private StaffReceiveBinding find(String tenantId, Long salespersonId, String appid) {
        if (StringUtils.isBlank(appid)) {
            return null;
        }
        return bindingMapper.selectOne(new LambdaQueryWrapper<StaffReceiveBinding>()
            .eq(StaffReceiveBinding::getTenantId, tenantId)
            .eq(StaffReceiveBinding::getSalespersonId, salespersonId)
            .eq(StaffReceiveBinding::getAppid, appid)
            .last("limit 1"));
    }

    private String transferAppid(String tenantId) {
        TenantWeworkConfig config = weworkConfigService.getByTenant(tenantId);
        if (config == null || StringUtils.isBlank(config.getTransferAppid())) {
            throw new ServiceException("尚未配置佣金转账 AppID，请联系企业管理员");
        }
        return config.getTransferAppid();
    }

    private String hash(String tenantId, String appid, String openid) {
        return SecureUtil.sha256(tenantId + "|" + appid + "|" + openid);
    }
}
