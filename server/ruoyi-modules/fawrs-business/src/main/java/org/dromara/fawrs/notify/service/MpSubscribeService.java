package org.dromara.fawrs.notify.service;

import cn.hutool.crypto.SecureUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.commission.service.StaffWxIdentityClient;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.NotifyMpTemplate;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.domain.NotifySubscribeQuota;
import org.dromara.fawrs.notify.domain.NotifyWxBinding;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.mapper.NotifyMpTemplateMapper;
import org.dromara.fawrs.notify.mapper.NotifySubscribeQuotaMapper;
import org.dromara.fawrs.notify.mapper.NotifyWxBindingMapper;
import org.dromara.fawrs.wechatopen.service.WechatOpenCrypto;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class MpSubscribeService {

    private final NotifyWxBindingMapper bindingMapper;
    private final NotifySubscribeQuotaMapper quotaMapper;
    private final NotifyMpTemplateMapper templateMapper;
    private final NotifyLogMapper logMapper;
    private final WechatOpenCrypto crypto;
    private final StaffWxIdentityClient identityClient;
    private final MpSubscribeClient subscribeClient;

    public List<NotifyMpTemplate> templates(String tenantId) {
        return TenantHelper.ignore(() -> templateMapper.selectList(
            new LambdaQueryWrapper<NotifyMpTemplate>()
                .eq(NotifyMpTemplate::getTenantId, tenantId)
                .orderByAsc(NotifyMpTemplate::getScene)));
    }

    public List<SubscribeOption> subscriptionOptions(String tenantId) {
        return templates(tenantId).stream()
            .filter(item -> "0".equals(item.getStatus()))
            .map(item -> new SubscribeOption(item.getScene(), item.getTemplateId()))
            .toList();
    }

    public boolean hasQuota(String tenantId, NotifyPrincipal principal, String scene) {
        if (principal == null || StringUtils.isBlank(scene)) {
            return false;
        }
        List<NotifyWxBinding> bindings = TenantHelper.ignore(() -> bindingMapper.selectList(
            new LambdaQueryWrapper<NotifyWxBinding>()
                .eq(NotifyWxBinding::getTenantId, tenantId)
                .eq(NotifyWxBinding::getPrincipalType, principal.type())
                .eq(NotifyWxBinding::getPrincipalId, principal.id())
                .eq(NotifyWxBinding::getStatus, "0")));
        if (bindings.isEmpty()) {
            return false;
        }
        List<Long> bindingIds = bindings.stream().map(NotifyWxBinding::getId).toList();
        Long count = TenantHelper.ignore(() -> quotaMapper.selectCount(
            new LambdaQueryWrapper<NotifySubscribeQuota>()
                .eq(NotifySubscribeQuota::getTenantId, tenantId)
                .in(NotifySubscribeQuota::getBindingId, bindingIds)
                .eq(NotifySubscribeQuota::getScene, scene)
                .gt(NotifySubscribeQuota::getRemaining, 0)));
        return count != null && count > 0;
    }

    public NotifyMpTemplate saveTemplate(String tenantId, NotifyMpTemplate body) {
        if (body == null || StringUtils.isAnyBlank(body.getScene(), body.getTemplateId())) {
            throw new ServiceException("场景和订阅模板 ID 不能为空");
        }
        return TenantHelper.ignore(() -> {
            NotifyMpTemplate row = templateMapper.selectOne(new LambdaQueryWrapper<NotifyMpTemplate>()
                .eq(NotifyMpTemplate::getTenantId, tenantId)
                .eq(NotifyMpTemplate::getScene, body.getScene()));
            LocalDateTime now = LocalDateTime.now();
            if (row == null) {
                row = new NotifyMpTemplate();
                row.setTenantId(tenantId);
                row.setScene(body.getScene());
                row.setCreateTime(now);
            }
            row.setTemplateId(body.getTemplateId().trim());
            row.setPage(StringUtils.trimToNull(body.getPage()));
            row.setTitleKey(StringUtils.trimToNull(body.getTitleKey()));
            row.setContentKey(StringUtils.trimToNull(body.getContentKey()));
            row.setTimeKey(StringUtils.trimToNull(body.getTimeKey()));
            row.setStatus("1".equals(body.getStatus()) ? "1" : "0");
            row.setUpdateTime(now);
            if (row.getId() == null) {
                templateMapper.insert(row);
            } else {
                templateMapper.updateById(row);
            }
            return row;
        });
    }

    public Map<String, Integer> bindAndAccept(String tenantId, NotifyPrincipal principal,
                                              String code, Map<String, String> decisions) {
        if (StringUtils.isBlank(code)) {
            throw new ServiceException("缺少微信登录 code");
        }
        StaffWxIdentityClient.Identity identity = identityClient.exchange(tenantId, code);
        String openidHash = SecureUtil.sha256(identity.openid());
        NotifyWxBinding binding = TenantHelper.ignore(() -> bindingMapper.selectOne(
            new LambdaQueryWrapper<NotifyWxBinding>()
                .eq(NotifyWxBinding::getTenantId, tenantId)
                .eq(NotifyWxBinding::getPrincipalType, principal.type())
                .eq(NotifyWxBinding::getPrincipalId, principal.id())
                .eq(NotifyWxBinding::getAppid, identity.appid())));
        LocalDateTime now = LocalDateTime.now();
        if (binding == null) {
            binding = new NotifyWxBinding();
            binding.setTenantId(tenantId);
            binding.setPrincipalType(principal.type());
            binding.setPrincipalId(principal.id());
            binding.setAppid(identity.appid());
            binding.setCreateTime(now);
        }
        binding.setOpenidCipher(crypto.encrypt(identity.openid()));
        binding.setOpenidHash(openidHash);
        binding.setStatus("0");
        binding.setUpdateTime(now);
        NotifyWxBinding finalBinding = binding;
        TenantHelper.ignore(() -> {
            if (finalBinding.getId() == null) {
                bindingMapper.insert(finalBinding);
            } else {
                bindingMapper.updateById(finalBinding);
            }
            return finalBinding;
        });
        int accepted = 0;
        for (Map.Entry<String, String> decision : decisions.entrySet()) {
            if (!"accept".equalsIgnoreCase(decision.getValue())) {
                continue;
            }
            NotifyMpTemplate template = template(tenantId, decision.getKey());
            if (template == null) {
                continue;
            }
            increaseQuota(tenantId, binding.getId(), decision.getKey(), template.getTemplateId());
            accepted++;
        }
        return Map.of("accepted", accepted);
    }

    public NotifyLog send(NotifyLog row, Map<String, String> params) {
        NotifyMpTemplate template = null;
        try {
            template = template(row.getTenantId(), row.getScene());
            if (template == null) {
                throw new ServiceException("场景未配置启用的小程序订阅模板");
            }
            NotifyWxBinding binding = TenantHelper.ignore(() -> bindingMapper.selectOne(
                new LambdaQueryWrapper<NotifyWxBinding>()
                    .eq(NotifyWxBinding::getTenantId, row.getTenantId())
                    .eq(NotifyWxBinding::getPrincipalType, row.getPrincipalType())
                    .eq(NotifyWxBinding::getPrincipalId, row.getPrincipalId())
                    .eq(NotifyWxBinding::getStatus, "0")
                    .orderByDesc(NotifyWxBinding::getId)
                    .last("limit 1")));
            if (binding == null) {
                throw new ServiceException("当前主体尚未绑定小程序");
            }
            String selectedTemplateId = template.getTemplateId();
            NotifySubscribeQuota quota = TenantHelper.ignore(() -> quotaMapper.selectOne(
                new LambdaQueryWrapper<NotifySubscribeQuota>()
                    .eq(NotifySubscribeQuota::getTenantId, row.getTenantId())
                    .eq(NotifySubscribeQuota::getBindingId, binding.getId())
                    .eq(NotifySubscribeQuota::getScene, row.getScene())
                    .eq(NotifySubscribeQuota::getTemplateId, selectedTemplateId)));
            if (quota == null || quota.getRemaining() == null || quota.getRemaining() <= 0) {
                throw new ServiceException("订阅消息剩余次数为 0");
            }
            int reserved = TenantHelper.ignore(() -> quotaMapper.update(null,
                new LambdaUpdateWrapper<NotifySubscribeQuota>()
                    .eq(NotifySubscribeQuota::getId, quota.getId())
                    .eq(NotifySubscribeQuota::getTenantId, row.getTenantId())
                    .gt(NotifySubscribeQuota::getRemaining, 0)
                    .setSql("remaining = remaining - 1")
                    .set(NotifySubscribeQuota::getUpdateTime, LocalDateTime.now())));
            if (reserved == 0) {
                throw new ServiceException("订阅消息剩余次数为 0");
            }
            try {
                String openid = crypto.decrypt(binding.getOpenidCipher());
                subscribeClient.send(row.getTenantId(), openid, template.getTemplateId(),
                    template.getPage(), templateData(template, row, params));
                row.setStatus(NotifyLog.STATUS_SUCCESS);
                row.setError(null);
            } catch (Exception e) {
                TenantHelper.ignore(() -> quotaMapper.update(null,
                    new LambdaUpdateWrapper<NotifySubscribeQuota>()
                        .eq(NotifySubscribeQuota::getId, quota.getId())
                        .setSql("remaining = remaining + 1")
                        .set(NotifySubscribeQuota::getUpdateTime, LocalDateTime.now())));
                throw e;
            }
        } catch (Exception e) {
            row.setStatus(NotifyLog.STATUS_FAIL);
            row.setError(StringUtils.substring(e.getMessage(), 0, 500));
        }
        if (template != null) {
            row.setTemplateCode(template.getTemplateId());
        }
        row.setUpdateTime(LocalDateTime.now());
        TenantHelper.ignore(() -> {
            if (row.getId() == null) {
                logMapper.insert(row);
            } else {
                logMapper.updateById(row);
            }
            return row;
        });
        return row;
    }

    private NotifyMpTemplate template(String tenantId, String scene) {
        return TenantHelper.ignore(() -> templateMapper.selectOne(new LambdaQueryWrapper<NotifyMpTemplate>()
            .eq(NotifyMpTemplate::getTenantId, tenantId)
            .eq(NotifyMpTemplate::getScene, scene)
            .eq(NotifyMpTemplate::getStatus, "0")));
    }

    private void increaseQuota(String tenantId, Long bindingId, String scene, String templateId) {
        NotifySubscribeQuota quota = TenantHelper.ignore(() -> quotaMapper.selectOne(
            new LambdaQueryWrapper<NotifySubscribeQuota>()
                .eq(NotifySubscribeQuota::getTenantId, tenantId)
                .eq(NotifySubscribeQuota::getBindingId, bindingId)
                .eq(NotifySubscribeQuota::getScene, scene)
                .eq(NotifySubscribeQuota::getTemplateId, templateId)));
        LocalDateTime now = LocalDateTime.now();
        if (quota == null) {
            NotifySubscribeQuota row = new NotifySubscribeQuota();
            row.setTenantId(tenantId);
            row.setBindingId(bindingId);
            row.setScene(scene);
            row.setTemplateId(templateId);
            row.setRemaining(1);
            row.setCreateTime(now);
            row.setUpdateTime(now);
            TenantHelper.ignore(() -> quotaMapper.insert(row));
        } else {
            TenantHelper.ignore(() -> quotaMapper.update(null,
                new LambdaUpdateWrapper<NotifySubscribeQuota>()
                    .eq(NotifySubscribeQuota::getId, quota.getId())
                    .setSql("remaining = remaining + 1")
                    .set(NotifySubscribeQuota::getUpdateTime, now)));
        }
    }

    private Map<String, String> templateData(NotifyMpTemplate template, NotifyLog row,
                                              Map<String, String> params) {
        Map<String, String> data = new LinkedHashMap<>();
        data.put(StringUtils.defaultIfBlank(template.getTitleKey(), "thing1"),
            StringUtils.substring(row.getTitle(), 0, 20));
        data.put(StringUtils.defaultIfBlank(template.getContentKey(), "thing2"),
            StringUtils.substring(row.getContent(), 0, 20));
        data.put(StringUtils.defaultIfBlank(template.getTimeKey(), "time3"),
            params.getOrDefault("time", LocalDateTime.now().toString()));
        return data;
    }

    public record SubscribeOption(String scene, String templateId) {
    }
}
