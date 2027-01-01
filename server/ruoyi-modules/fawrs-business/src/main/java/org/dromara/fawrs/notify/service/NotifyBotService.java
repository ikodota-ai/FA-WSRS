package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.domain.NotifyBot;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.mapper.NotifyBotMapper;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.wechatopen.service.WechatOpenCrypto;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotifyBotService {

    private final NotifyBotMapper botMapper;
    private final NotifyLogMapper logMapper;
    private final WechatOpenCrypto crypto;
    private final WecomBotClient botClient;

    public List<NotifyBot> list(String tenantId) {
        return TenantHelper.ignore(() -> botMapper.selectList(new LambdaQueryWrapper<NotifyBot>()
                .eq(NotifyBot::getTenantId, tenantId)
                .orderByAsc(NotifyBot::getId)))
            .stream().map(this::masked).toList();
    }

    public NotifyBot save(String tenantId, NotifyBot body) {
        if (body == null || StringUtils.isBlank(body.getName())) {
            throw new ServiceException("机器人名称不能为空");
        }
        return TenantHelper.ignore(() -> {
            NotifyBot row;
            LocalDateTime now = LocalDateTime.now();
            if (body.getId() == null) {
                row = new NotifyBot();
                row.setTenantId(tenantId);
                row.setCreateTime(now);
            } else {
                row = botMapper.selectOne(new LambdaQueryWrapper<NotifyBot>()
                    .eq(NotifyBot::getId, body.getId())
                    .eq(NotifyBot::getTenantId, tenantId));
                if (row == null) {
                    throw new ServiceException("机器人不存在", 404);
                }
            }
            if (StringUtils.isNotBlank(body.getWebhook())) {
                row.setWebhookCipher(crypto.encrypt(normalizeWebhook(body.getWebhook())));
            } else if (row.getId() == null) {
                throw new ServiceException("Webhook 不能为空");
            }
            row.setName(StringUtils.trim(body.getName()));
            row.setScenes(StringUtils.defaultString(body.getScenes()));
            row.setStatus("1".equals(body.getStatus()) ? "1" : "0");
            row.setUpdateTime(now);
            if (row.getId() == null) {
                botMapper.insert(row);
            } else {
                botMapper.updateById(row);
            }
            return masked(row);
        });
    }

    public void delete(String tenantId, Long id) {
        TenantHelper.ignore(() -> botMapper.delete(new LambdaQueryWrapper<NotifyBot>()
            .eq(NotifyBot::getId, id).eq(NotifyBot::getTenantId, tenantId)));
    }

    public void testSend(String tenantId, Long id) {
        NotifyBot bot = require(tenantId, id);
        deliver(tenantId, bot, IdWorker.getIdStr(), "机器人测试", "这是一条通知连通性测试消息",
            "manual", null);
    }

    public int sendScene(String tenantId, String scene, String title, String content, String batchNo) {
        List<NotifyBot> bots = TenantHelper.ignore(() -> botMapper.selectList(
            new LambdaQueryWrapper<NotifyBot>()
                .eq(NotifyBot::getTenantId, tenantId)
                .eq(NotifyBot::getStatus, "0")));
        int count = 0;
        for (NotifyBot bot : bots) {
            if (subscribed(bot, scene)) {
                deliver(tenantId, bot, batchNo, title, content, scene, null);
                count++;
            }
        }
        return count;
    }

    public boolean hasEnabledScene(String tenantId, String scene) {
        List<NotifyBot> bots = TenantHelper.ignore(() -> botMapper.selectList(
            new LambdaQueryWrapper<NotifyBot>()
                .eq(NotifyBot::getTenantId, tenantId)
                .eq(NotifyBot::getStatus, "0")));
        return bots.stream().anyMatch(bot -> subscribed(bot, scene));
    }

    private boolean subscribed(NotifyBot bot, String scene) {
        return Arrays.stream(StringUtils.defaultString(bot.getScenes()).split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .anyMatch(scene::equals);
    }

    public void sendSelected(String tenantId, List<Long> ids, String title, String content, String batchNo) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        List<NotifyBot> bots = TenantHelper.ignore(() -> botMapper.selectList(
            new LambdaQueryWrapper<NotifyBot>()
                .eq(NotifyBot::getTenantId, tenantId)
                .in(NotifyBot::getId, ids)));
        if (bots.size() != ids.stream().distinct().count()) {
            throw new ServiceException("部分机器人不存在或不属于当前企业");
        }
        for (NotifyBot bot : bots) {
            deliver(tenantId, bot, batchNo, title, content, "manual", null);
        }
    }

    public void resend(NotifyLog row) {
        try {
            String target = StringUtils.defaultString(row.getTarget());
            if (!target.startsWith("bot:")) {
                throw new ServiceException("原机器人接收对象无效");
            }
            Long botId = Long.valueOf(target.substring(4));
            NotifyBot bot = require(row.getTenantId(), botId);
            if (bot == null) {
                throw new ServiceException("机器人不存在或已删除");
            }
            String webhook = crypto.decrypt(bot.getWebhookCipher());
            botClient.sendText(webhook, StringUtils.defaultIfBlank(row.getTitle(), "通知") + "\n"
                + StringUtils.defaultString(row.getContent()));
            row.setStatus(NotifyLog.STATUS_SUCCESS);
            row.setError(null);
        } catch (Exception e) {
            row.setStatus(NotifyLog.STATUS_FAIL);
            row.setError(StringUtils.substring(e.getMessage(), 0, 500));
        }
        row.setUpdateTime(LocalDateTime.now());
        TenantHelper.ignore(() -> {
            logMapper.updateById(row);
            return row;
        });
    }

    private NotifyLog deliver(String tenantId, NotifyBot bot, String batchNo, String title,
                              String content, String bizType, String bizId) {
        NotifyLog row = new NotifyLog();
        row.setBatchNo(batchNo);
        row.setTenantId(tenantId);
        row.setScene(bizType);
        row.setChannel(NotifyLog.CHANNEL_WECOM_BOT);
        row.setTarget("bot:" + bot.getId());
        row.setRecipientName(bot.getName());
        row.setTitle(title);
        row.setContent(content);
        row.setBizType(bizType);
        row.setBizId(bizId);
        row.setStatus(NotifyLog.STATUS_SUCCESS);
        row.setRetryCount(0);
        row.setCreateTime(LocalDateTime.now());
        try {
            String webhook = crypto.decrypt(bot.getWebhookCipher());
            botClient.sendText(webhook, title + "\n" + StringUtils.defaultString(content));
        } catch (Exception e) {
            row.setStatus(NotifyLog.STATUS_FAIL);
            row.setError(StringUtils.substring(e.getMessage(), 0, 500));
        }
        row.setUpdateTime(LocalDateTime.now());
        TenantHelper.ignore(() -> {
            logMapper.insert(row);
            return row;
        });
        return row;
    }

    private NotifyBot require(String tenantId, Long id) {
        return TenantHelper.ignore(() -> botMapper.selectOne(new LambdaQueryWrapper<NotifyBot>()
            .eq(NotifyBot::getId, id).eq(NotifyBot::getTenantId, tenantId)));
    }

    private NotifyBot masked(NotifyBot bot) {
        String cipher = bot.getWebhookCipher();
        bot.setWebhookMasked(StringUtils.isBlank(cipher) ? null : crypto.mask(cipher));
        bot.setWebhookCipher(null);
        bot.setWebhook(null);
        return bot;
    }

    private String normalizeWebhook(String input) {
        String value = input.trim();
        if (!value.startsWith("http")) {
            if (!value.matches("[A-Za-z0-9-]{20,}")) {
                throw new ServiceException("机器人 Webhook 或 key 格式不正确");
            }
            value = "https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=" + value;
        }
        URI uri;
        try {
            uri = URI.create(value);
        } catch (Exception e) {
            throw new ServiceException("机器人 Webhook 格式不正确");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())
            || !"qyapi.weixin.qq.com".equalsIgnoreCase(uri.getHost())
            || !"/cgi-bin/webhook/send".equals(uri.getPath())
            || StringUtils.isBlank(uri.getQuery())) {
            throw new ServiceException("仅支持企业微信群机器人官方 Webhook");
        }
        return value;
    }
}
