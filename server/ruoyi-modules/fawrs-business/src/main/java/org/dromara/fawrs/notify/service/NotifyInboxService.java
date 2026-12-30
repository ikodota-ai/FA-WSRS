package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.sse.core.SseEmitterManager;
import org.dromara.common.sse.dto.SseMessageDto;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotifyInboxService {

    private final NotifyLogMapper notifyLogMapper;
    private final ObjectProvider<SseEmitterManager> sseManagerProvider;

    public TableDataInfo<NotifyLog> page(NotifyPrincipal principal, boolean unreadOnly, PageQuery pageQuery) {
        LambdaQueryWrapper<NotifyLog> wrapper = baseWrapper(principal)
            .isNull(unreadOnly, NotifyLog::getReadTime)
            .orderByDesc(NotifyLog::getCreateTime)
            .orderByDesc(NotifyLog::getId);
        return TenantHelper.ignore(() -> TableDataInfo.build(
            notifyLogMapper.selectPage(pageQuery.build(), wrapper)));
    }

    public long unreadCount(NotifyPrincipal principal) {
        Long count = TenantHelper.ignore(() -> notifyLogMapper.selectCount(
            baseWrapper(principal).isNull(NotifyLog::getReadTime)));
        return count == null ? 0 : count;
    }

    public void markRead(NotifyPrincipal principal, Long messageId) {
        NotifyLog row = TenantHelper.ignore(() -> notifyLogMapper.selectOne(baseWrapper(principal)
            .eq(NotifyLog::getId, messageId)));
        if (row == null) {
            throw new ServiceException("消息不存在或无权访问", 404);
        }
        if (row.getReadTime() != null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        TenantHelper.ignore(() -> notifyLogMapper.update(null, readUpdate(principal)
            .eq(NotifyLog::getId, messageId)
            .isNull(NotifyLog::getReadTime)
            .set(NotifyLog::getReadTime, now)));
    }

    public int readAll(NotifyPrincipal principal) {
        LocalDateTime now = LocalDateTime.now();
        Integer updated = TenantHelper.ignore(() -> notifyLogMapper.update(null,
            readUpdate(principal).isNull(NotifyLog::getReadTime).set(NotifyLog::getReadTime, now)));
        return updated == null ? 0 : updated;
    }

    public NotifyLog createInApp(NotifyPrincipal principal, InAppMessage message) {
        if (message == null || StringUtils.isBlank(message.title())) {
            throw new ServiceException("站内通知标题不能为空");
        }
        String link = NotifyLinkPolicy.sanitize(message.link());
        if (StringUtils.isNotBlank(message.link()) && link == null) {
            throw new ServiceException("通知链接只允许系统内相对路径");
        }
        LocalDateTime now = LocalDateTime.now();
        NotifyLog row = new NotifyLog();
        row.setBatchNo(StringUtils.defaultIfBlank(message.batchNo(), IdWorker.getIdStr()));
        row.setTenantId(principal.tenantId());
        row.setScene(StringUtils.defaultIfBlank(message.bizType(), "manual"));
        row.setChannel(NotifyLog.CHANNEL_IN_APP);
        row.setTarget(principal.type() + ":" + principal.id());
        row.setPrincipalType(principal.type());
        row.setPrincipalId(principal.id());
        row.setRecipientName(principal.name());
        row.setTitle(message.title().trim());
        row.setContent(message.content());
        row.setBizType(message.bizType());
        row.setBizId(message.bizId());
        row.setLink(link);
        row.setStatus(NotifyLog.STATUS_SUCCESS);
        row.setRetryCount(0);
        row.setCreateTime(now);
        row.setUpdateTime(now);
        TenantHelper.ignore(() -> notifyLogMapper.insert(row));
        publishRealtime(principal);
        return row;
    }

    private LambdaQueryWrapper<NotifyLog> baseWrapper(NotifyPrincipal principal) {
        return new LambdaQueryWrapper<NotifyLog>()
            .eq(NotifyLog::getTenantId, principal.tenantId())
            .eq(NotifyLog::getChannel, NotifyLog.CHANNEL_IN_APP)
            .eq(NotifyLog::getStatus, NotifyLog.STATUS_SUCCESS)
            .eq(NotifyLog::getPrincipalType, principal.type())
            .eq(NotifyLog::getPrincipalId, principal.id());
    }

    private LambdaUpdateWrapper<NotifyLog> readUpdate(NotifyPrincipal principal) {
        return new LambdaUpdateWrapper<NotifyLog>()
            .eq(NotifyLog::getTenantId, principal.tenantId())
            .eq(NotifyLog::getChannel, NotifyLog.CHANNEL_IN_APP)
            .eq(NotifyLog::getStatus, NotifyLog.STATUS_SUCCESS)
            .eq(NotifyLog::getPrincipalType, principal.type())
            .eq(NotifyLog::getPrincipalId, principal.id());
    }

    private void publishRealtime(NotifyPrincipal principal) {
        if (!NotifyPrincipal.SYS_USER.equals(principal.type())) {
            return;
        }
        try {
            SseEmitterManager manager = sseManagerProvider.getIfAvailable();
            if (manager == null) {
                return;
            }
            SseMessageDto dto = new SseMessageDto();
            dto.setUserIds(List.of(principal.id()));
            dto.setMessage("fawrs-notify");
            manager.publishMessage(dto);
        } catch (Exception e) {
            log.warn("[NOTIFY] SSE 提醒发布失败 tenant={} user={}: {}",
                principal.tenantId(), principal.id(), e.getMessage());
        }
    }

    public record InAppMessage(String batchNo, String title, String content,
                               String bizType, String bizId, String link) {
    }
}
