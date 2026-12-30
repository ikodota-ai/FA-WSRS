package org.dromara.fawrs.notify;

import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.sse.core.SseEmitterManager;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.service.NotifyInboxService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@Tag("dev")
class NotifyInboxServiceTest {

    private static final NotifyPrincipal PRINCIPAL =
        new NotifyPrincipal("100001", NotifyPrincipal.SALESPERSON, 88L, "店员甲");

    @Mock private NotifyLogMapper logMapper;
    @Mock private ObjectProvider<SseEmitterManager> sseProvider;

    private NotifyInboxService service;
    private MockedStatic<TenantHelper> tenantHelper;

    @BeforeEach
    void setUp() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, NotifyLog.class);
        tenantHelper = mockStatic(TenantHelper.class);
        tenantHelper.when(() -> TenantHelper.ignore(any(Supplier.class)))
            .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
        lenient().when(sseProvider.getIfAvailable()).thenReturn(null);
        service = new NotifyInboxService(logMapper, sseProvider);
    }

    @AfterEach
    void tearDown() {
        tenantHelper.close();
    }

    @Test
    void pageAndUnreadCountAreScopedToCurrentTenantAndPrincipal() {
        when(logMapper.selectPage(any(Page.class), any())).thenReturn(new Page<NotifyLog>());
        when(logMapper.selectCount(any())).thenReturn(3L);

        service.page(PRINCIPAL, false, new PageQuery(10, 1));
        assertEquals(3L, service.unreadCount(PRINCIPAL));

        ArgumentCaptor<Wrapper<NotifyLog>> wrapper = ArgumentCaptor.forClass(Wrapper.class);
        verify(logMapper).selectPage(any(Page.class), wrapper.capture());
        assertPrincipalScope(wrapper.getValue());
        verify(logMapper).selectCount(wrapper.capture());
        assertPrincipalScope(wrapper.getValue());
    }

    @Test
    void cannotReadForeignOrMissingMessage() {
        when(logMapper.selectOne(any())).thenReturn(null);

        assertThrows(ServiceException.class, () -> service.markRead(PRINCIPAL, 999L));
        verify(logMapper, never()).update(any(), any());

        ArgumentCaptor<Wrapper<NotifyLog>> wrapper = ArgumentCaptor.forClass(Wrapper.class);
        verify(logMapper).selectOne(wrapper.capture());
        assertPrincipalScope(wrapper.getValue());
    }

    @Test
    void markingAnAlreadyReadMessageIsIdempotent() {
        NotifyLog row = message();
        row.setReadTime(LocalDateTime.now().minusMinutes(1));
        when(logMapper.selectOne(any())).thenReturn(row);

        service.markRead(PRINCIPAL, row.getId());

        verify(logMapper, never()).update(any(), any());
    }

    @Test
    void readAllUpdatesOnlyCurrentPrincipalUnreadMessages() {
        when(logMapper.update(any(), any())).thenReturn(5);

        assertEquals(5, service.readAll(PRINCIPAL));

        ArgumentCaptor<Wrapper<NotifyLog>> wrapper = ArgumentCaptor.forClass(Wrapper.class);
        verify(logMapper).update(any(), wrapper.capture());
        assertPrincipalScope(wrapper.getValue());
    }

    private NotifyLog message() {
        NotifyLog row = new NotifyLog();
        row.setId(99L);
        row.setTenantId(PRINCIPAL.tenantId());
        row.setPrincipalType(PRINCIPAL.type());
        row.setPrincipalId(PRINCIPAL.id());
        row.setChannel(NotifyLog.CHANNEL_IN_APP);
        row.setStatus(NotifyLog.STATUS_SUCCESS);
        return row;
    }

    @SuppressWarnings("unchecked")
    private void assertPrincipalScope(Wrapper<NotifyLog> wrapper) {
        AbstractWrapper<NotifyLog, ?, ?> abstractWrapper = (AbstractWrapper<NotifyLog, ?, ?>) wrapper;
        String sql = abstractWrapper.getSqlSegment();
        assertEquals(true, sql.contains("tenant_id"));
        assertEquals(true, sql.contains("principal_type"));
        assertEquals(true, sql.contains("principal_id"));
        assertEquals(true, abstractWrapper.getParamNameValuePairs().containsValue(PRINCIPAL.tenantId()));
        assertEquals(true, abstractWrapper.getParamNameValuePairs().containsValue(PRINCIPAL.type()));
        assertEquals(true, abstractWrapper.getParamNameValuePairs().containsValue(PRINCIPAL.id()));
    }
}
