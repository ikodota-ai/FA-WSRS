package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.scope.PlatformScopeService;
import org.dromara.fawrs.scope.TenantScope;
import org.dromara.fawrs.billing.domain.FawrsPlatformConfig;
import org.dromara.fawrs.billing.mapper.FawrsPlatformConfigMapper;
import org.dromara.fawrs.billing.mapper.TenantContactMapper;
import org.dromara.fawrs.integration.mp.MpPlatformService;
import org.dromara.fawrs.integration.sms.SmsService;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.TenantNotify;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.mapper.TenantNotifyMapper;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkApiClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 通知发送门面：场景→接收人（tenant_notify 优先，回退 sys_tenant.contact_phone）→通道（公众号/短信）
 * 发送失败仅记 notify_log 不阻塞业务；支持平台/租户后台重发。全方法 TenantHelper.ignore（异步/平台/回调上下文安全）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotifyService {

    public static final String STATUS_SUCCESS = "0";
    public static final String STATUS_FAIL = "1";

    private final NotifyLogMapper notifyLogMapper;
    private final TenantNotifyMapper tenantNotifyMapper;
    private final FawrsPlatformConfigMapper platformConfigMapper;
    private final TenantContactMapper tenantContactMapper;
    private final ObjectProvider<SmsService> smsServiceProvider;
    private final ObjectProvider<MpPlatformService> mpPlatformServiceProvider;
    private final ObjectMapper objectMapper;
    private final PlatformScopeService platformScopeService;
    private final MpSubscribeService mpSubscribeService;
    private final NotifyBotService botService;
    private final TenantWeworkConfigService weworkConfigService;
    private final WeworkApiClient weworkApiClient;

    /**
     * 场景通知（异步线程/回调上下文均可调用；永不抛异常）
     */
    public void send(String tenantId, String scene, Map<String, String> params) {
        TenantHelper.ignore(() -> {
            try {
                doSend(tenantId, scene, params);
            } catch (Exception e) {
                log.error("[NOTIFY] 场景通知异常 tenant={} scene={} : {}", tenantId, scene, e.getMessage());
            }
        });
    }

    private void doSend(String tenantId, String scene, Map<String, String> params) {
        String openid = resolveTarget(tenantId, NotifyLog.CHANNEL_WECHAT_MP);
        String phone = resolveTarget(tenantId, NotifyLog.CHANNEL_ALIYUN_SMS);
        boolean delivered = false;
        if (StringUtils.isNotBlank(openid)) {
            deliver(tenantId, scene, NotifyLog.CHANNEL_WECHAT_MP, openid, params, null);
            delivered = true;
        }
        if (StringUtils.isNotBlank(phone)) {
            deliver(tenantId, scene, NotifyLog.CHANNEL_ALIYUN_SMS, phone, params, null);
            delivered = true;
        }
        if (!delivered) {
            // 无接收人：记失败留痕，平台补配接收人后可重发
            NotifyLog fail = newLog(tenantId, scene, NotifyLog.CHANNEL_ALIYUN_SMS, "-", params);
            fail.setStatus(STATUS_FAIL);
            fail.setError("未配置通知接收人（openid/手机号），且租户无联系人手机号");
            insertLog(fail);
            log.warn("[NOTIFY] 无通知接收人 tenant={} scene={}", tenantId, scene);
        }
    }

    /**
     * 单通道投递并留痕；existing 非空时原地更新（重发）
     */
    private void deliver(String tenantId, String scene, String channel, String target,
                         Map<String, String> params, NotifyLog existing) {
        NotifyLog row = existing == null ? newLog(tenantId, scene, channel, target, params) : existing;
        try {
            if (isWechatMp(channel)) {
                MpPlatformService mp = mpPlatformServiceProvider.getIfAvailable();
                if (mp == null) {
                    throw new ServiceException("公众号通道不可用（fawrs.integration.mp.provider=disabled）");
                }
                String tplId = configValue("notify.mp.tplid." + scene, "");
                Map<String, String> data = StringUtils.isBlank(tplId)
                    ? Map.of("content", render(configValue("notify.tpl." + scene, scene), params))
                    : params;
                mp.sendTemplateMessage(target, tplId, data);
                row.setTemplateCode(tplId);
            } else if (isSms(channel)) {
                SmsService sms = smsServiceProvider.getIfAvailable();
                if (sms == null) {
                    throw new ServiceException("短信通道未启用：请设置 FAWRS_INTEGRATION_SMS_PROVIDER=aliyun 并重启");
                }
                String tplCode = configValue("notify.sms.tplcode." + scene, "SMS");
                sms.send(target, tplCode, params);
                row.setTemplateCode(tplCode);
            } else {
                throw new ServiceException("该通道不能通过公众号/短信重发：" + channel);
            }
            row.setStatus(STATUS_SUCCESS);
            row.setError(null);
        } catch (Exception e) {
            row.setStatus(STATUS_FAIL);
            row.setError(StringUtils.substring(e.getMessage(), 0, 500));
            log.error("[NOTIFY] 发送失败 tenant={} scene={} channel={} target={} : {}", tenantId, scene, channel, target, e.getMessage());
        }
        row.setUpdateTime(LocalDateTime.now());
        if (row.getId() == null) {
            insertLog(row);
        } else {
            TenantHelper.ignore(() -> notifyLogMapper.updateById(row));
        }
    }

    /**
     * 向指定接收人发送单通道通知；返回的日志包含成功/失败状态，不向调用方抛发送异常。
     */
    public NotifyLog sendDirect(String tenantId, String scene, String channel, String target,
                                Map<String, String> params) {
        NotifyLog row = newLog(tenantId, scene, channel, target, params);
        return sendDirect(row, params);
    }

    /**
     * 携带批次、主体、标题和链接等元数据发送单通道通知。
     */
    public NotifyLog sendDirect(NotifyLog row, Map<String, String> params) {
        if (row == null) {
            throw new ServiceException("通知日志不能为空");
        }
        if (row.getCreateTime() == null) {
            row.setCreateTime(LocalDateTime.now());
        }
        deliver(row.getTenantId(), row.getScene(), row.getChannel(), row.getTarget(), params, row);
        return row;
    }

    public String renderScene(String scene, Map<String, String> params) {
        return render(configValue("notify.tpl." + scene, scene), params);
    }

    /**
     * 重发（平台可重发任意租户；租户仅本租户日志）
     */
    public void resend(Long logId, String onlyTenantId) {
        TenantHelper.ignore(() -> {
            NotifyLog row = notifyLogMapper.selectById(logId);
            if (row == null) {
                throw new ServiceException("通知记录不存在", 404);
            }
            if (onlyTenantId != null && !onlyTenantId.equals(row.getTenantId())) {
                throw new ServiceException("无权重发他租户通知记录", 403);
            }
            platformScopeService.checkTenantVisible(platformScopeService.current(), row.getTenantId());
            if (isLegacyMpOrSms(row.getChannel())) {
                // 仅公众号/短信兜底接收人支持补配后重新解析；企微、机器人等必须保留原触达对象。
                String target = resolveTarget(row.getTenantId(), row.getChannel());
                if (StringUtils.isNotBlank(target)) {
                    row.setTarget(target);
                }
            }
            Map<String, String> params = parseParams(row.getParams());
            row.setRetryCount((row.getRetryCount() == null ? 0 : row.getRetryCount()) + 1);
            switch (StringUtils.defaultString(row.getChannel()).toUpperCase(Locale.ROOT)) {
                case NotifyLog.CHANNEL_WECOM -> resendWework(row);
                case NotifyLog.CHANNEL_WECOM_BOT -> botService.resend(row);
                case NotifyLog.CHANNEL_MP_SUBSCRIBE -> mpSubscribeService.send(row, params);
                case NotifyLog.CHANNEL_IN_APP -> resendInApp(row);
                default -> deliver(row.getTenantId(), row.getScene(), row.getChannel(),
                    row.getTarget(), params, row);
            }
            log.info("[NOTIFY] 重发完成 logId={} status={}", logId, row.getStatus());
        });
    }

    private void resendWework(NotifyLog row) {
        try {
            TenantWeworkConfig config = weworkConfigService.getByTenant(row.getTenantId());
            if (config == null || StringUtils.isAnyBlank(config.getCorpId(),
                config.getCorpSecretEnc(), config.getAgentId())) {
                throw new ServiceException("企微基础应用凭证未配置完整");
            }
            if (StringUtils.isBlank(row.getTarget())) {
                throw new ServiceException("原通知缺少企微成员 userid");
            }
            weworkApiClient.sendApplicationText(config, row.getTarget(),
                StringUtils.defaultIfBlank(row.getContent(), row.getTitle()));
            row.setStatus(STATUS_SUCCESS);
            row.setError(null);
        } catch (Exception e) {
            row.setStatus(STATUS_FAIL);
            row.setError(StringUtils.substring(e.getMessage(), 0, 500));
        }
        row.setUpdateTime(LocalDateTime.now());
        TenantHelper.ignore(() -> notifyLogMapper.updateById(row));
    }

    private void resendInApp(NotifyLog row) {
        if (StringUtils.isBlank(row.getPrincipalType()) || row.getPrincipalId() == null) {
            row.setStatus(STATUS_FAIL);
            row.setError("原站内消息缺少接收主体，无法重发");
        } else {
            row.setStatus(STATUS_SUCCESS);
            row.setError(null);
        }
        row.setUpdateTime(LocalDateTime.now());
        TenantHelper.ignore(() -> notifyLogMapper.updateById(row));
    }

    /**
     * 通知日志分页（tenantId 为空查全部=平台；否则本租户）
     */
    public TableDataInfo<NotifyLog> page(String tenantId, String scene, String channel, String status, PageQuery pageQuery) {
        return page(tenantId, scene, channel, status, pageQuery, platformScopeService.current());
    }

    /**
     * 通知日志分页（带平台子账号企业范围过滤）
     */
    public TableDataInfo<NotifyLog> page(String tenantId, String scene, String channel, String status,
                                         PageQuery pageQuery, TenantScope scope) {
        return TenantHelper.ignore(() -> {
            LambdaQueryWrapper<NotifyLog> wrapper = new LambdaQueryWrapper<NotifyLog>()
                .eq(StringUtils.isNotBlank(tenantId), NotifyLog::getTenantId, tenantId)
                .eq(StringUtils.isNotBlank(scene), NotifyLog::getScene, scene)
                .eq(StringUtils.isNotBlank(channel), NotifyLog::getChannel, channel)
                .eq(StringUtils.isNotBlank(status), NotifyLog::getStatus, status)
                .orderByDesc(NotifyLog::getId);
            platformScopeService.applyTenantQuery(wrapper, NotifyLog::getTenantId, scope);
            Page<NotifyLog> page = notifyLogMapper.selectPage(pageQuery.build(), wrapper);
            page.getRecords().forEach(log -> {
                if (isWechatMp(log.getChannel())) {
                    log.setTarget(NotifySensitive.maskOpenid(log.getTarget()));
                }
            });
            return TableDataInfo.build(page);
        });
    }

    /**
     * 查询租户接收人（平台/租户本人）
     */
    public TenantNotify receiver(String tenantId) {
        platformScopeService.checkTenantVisible(platformScopeService.current(), tenantId);
        TenantNotify receiver = TenantHelper.ignore(() -> tenantNotifyMapper.selectOne(
            new LambdaQueryWrapper<TenantNotify>().eq(TenantNotify::getTenantId, tenantId)));
        if (receiver != null) {
            receiver.setNotifyOpenid(NotifySensitive.maskOpenid(receiver.getNotifyOpenid()));
        }
        return receiver;
    }

    /**
     * 平台配置租户接收人（upsert）
     */
    public void saveReceiver(String tenantId, String openid, String phone) {
        platformScopeService.checkTenantVisible(platformScopeService.current(), tenantId);
        TenantHelper.ignore(() -> {
            TenantNotify exist = tenantNotifyMapper.selectOne(new LambdaQueryWrapper<TenantNotify>()
                .eq(TenantNotify::getTenantId, tenantId));
            if (exist == null) {
                if (NotifySensitive.isMasked(openid)) {
                    throw new ServiceException("openid 无效，请重新完成微信授权");
                }
                TenantNotify row = new TenantNotify();
                row.setTenantId(tenantId);
                row.setNotifyOpenid(openid);
                row.setNotifyPhone(phone);
                row.setCreateTime(LocalDateTime.now());
                tenantNotifyMapper.insert(row);
            } else {
                if (!NotifySensitive.isMasked(openid)) {
                    exist.setNotifyOpenid(openid);
                }
                exist.setNotifyPhone(phone);
                exist.setUpdateTime(LocalDateTime.now());
                tenantNotifyMapper.updateById(exist);
            }
        });
    }

    /**
     * 解析通道触达对象（tenant_notify 优先；短信回退 sys_tenant.contact_phone；无则 null）
     */
    private String resolveTarget(String tenantId, String channel) {
        TenantNotify receiver = tenantNotifyMapper.selectOne(new LambdaQueryWrapper<TenantNotify>()
            .eq(TenantNotify::getTenantId, tenantId));
        if (isWechatMp(channel)) {
            return receiver == null ? null : receiver.getNotifyOpenid();
        }
        String phone = receiver == null ? null : receiver.getNotifyPhone();
        if (StringUtils.isBlank(phone)) {
            phone = tenantContactMapper.contactPhone(tenantId);
        }
        return phone;
    }

    private boolean isWechatMp(String channel) {
        return "wechat_mp".equalsIgnoreCase(channel) || "WECHAT_MP".equalsIgnoreCase(channel);
    }

    private boolean isSms(String channel) {
        return "aliyun_sms".equalsIgnoreCase(channel) || "SMS".equalsIgnoreCase(channel);
    }

    private boolean isLegacyMpOrSms(String channel) {
        return isWechatMp(channel) || isSms(channel);
    }

    /**
     * 文案渲染（{key} 占位符）
     */
    public String render(String template, Map<String, String> params) {
        String result = template == null ? "" : template;
        for (Map.Entry<String, String> entry : params.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", entry.getValue() == null ? "" : entry.getValue());
        }
        return result;
    }

    private NotifyLog newLog(String tenantId, String scene, String channel, String target, Map<String, String> params) {
        NotifyLog row = new NotifyLog();
        row.setTenantId(tenantId);
        row.setScene(scene);
        row.setChannel(channel);
        row.setTarget(target);
        row.setParams(toJson(params));
        row.setStatus(STATUS_SUCCESS);
        row.setRetryCount(0);
        row.setCreateTime(LocalDateTime.now());
        return row;
    }

    private void insertLog(NotifyLog row) {
        TenantHelper.ignore(() -> notifyLogMapper.insert(row));
    }

    private String configValue(String key, String defaultValue) {
        FawrsPlatformConfig config = platformConfigMapper.selectById(key);
        return config == null || config.getConfigValue() == null ? defaultValue : config.getConfigValue();
    }

    private String toJson(Map<String, String> params) {
        try {
            return objectMapper.writeValueAsString(params == null ? Map.of() : params);
        } catch (Exception e) {
            return "{}";
        }
    }

    private Map<String, String> parseParams(String json) {
        try {
            if (StringUtils.isBlank(json)) {
                return new LinkedHashMap<>();
            }
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }
}
