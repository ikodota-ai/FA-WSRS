package org.dromara.fawrs.notify;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.catalog.NotifySceneCatalog;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.dromara.fawrs.notify.service.NotifyDirectoryService;
import org.dromara.fawrs.notify.service.NotifyReceiverService;
import org.dromara.fawrs.notify.service.NotifySensitive;
import org.dromara.fawrs.notify.service.NotifySubscriptionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifyReceiverServiceTest {

    @Mock private NotifyReceiverMapper receiverMapper;
    @Mock private NotifyDirectoryService directoryService;
    @Mock private NotifySubscriptionService subscriptionService;

    private MockedStatic<TenantHelper> tenantHelper;
    private NotifyReceiverService receiverService;

    @BeforeEach
    void setUp() {
        tenantHelper = mockStatic(TenantHelper.class);
        tenantHelper.when(() -> TenantHelper.ignore(any(Supplier.class)))
            .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
        receiverService = new NotifyReceiverService(receiverMapper, directoryService,
            subscriptionService, new NotifySceneCatalog());
    }

    @AfterEach
    void tearDown() {
        tenantHelper.close();
    }

    @Test
    void boundSysUserContactsComeFromDirectoryAndDisplayNameCanBeCustomized() {
        when(directoryService.resolve("100001", NotifyPrincipal.SYS_USER, 88L))
            .thenReturn(new NotifyDirectoryService.ResolvedPrincipal(
                NotifyPrincipal.SYS_USER, 88L, "财务甲", "13800000000", "zhangsan", "财务"));
        when(receiverMapper.insert(any(NotifyReceiver.class))).thenAnswer(invocation -> {
            NotifyReceiver row = invocation.getArgument(0);
            row.setId(70L);
            return 1;
        });
        NotifyReceiver body = new NotifyReceiver();
        body.setPrincipalType(NotifyPrincipal.SYS_USER);
        body.setPrincipalId(88L);
        body.setName("售后风控值班人");
        body.setPhone("13900000000");
        body.setWecomUserid("fake-user");
        body.setChannels("SMS,WECOM");
        body.setScenes("risk_alert");

        receiverService.save("100001", body);

        ArgumentCaptor<NotifyReceiver> captor = ArgumentCaptor.forClass(NotifyReceiver.class);
        verify(receiverMapper).insert(captor.capture());
        assertEquals("售后风控值班人", captor.getValue().getName());
        assertEquals("13800000000", captor.getValue().getPhone());
        assertEquals("zhangsan", captor.getValue().getWecomUserid());
        assertEquals("risk_alert", captor.getValue().getScenes());
        assertEquals("TENANT", captor.getValue().getOwnerScope());
    }

    @Test
    void tenantCannotCreateMerchantStoreOrSalespersonReceivers() {
        for (String type : List.of(NotifyPrincipal.MERCHANT, NotifyPrincipal.STORE,
            NotifyPrincipal.SALESPERSON)) {
            NotifyReceiver body = new NotifyReceiver();
            body.setPrincipalType(type);
            body.setPrincipalId(88L);
            body.setName("越权接收人");
            body.setChannels("IN_APP");

            ServiceException error = assertThrows(ServiceException.class,
                () -> receiverService.save("100001", body));
            assert error.getMessage().contains("企业不能代为固定订阅");
        }
    }

    @Test
    void listMasksMpOpenid() {
        NotifyReceiver receiver = new NotifyReceiver();
        receiver.setId(7L);
        receiver.setTenantId("100001");
        receiver.setName("财务");
        receiver.setMpOpenid("openid-plain-value-123456");
        when(receiverMapper.selectList(any())).thenReturn(List.of(receiver));

        NotifyReceiver view = receiverService.list("100001").get(0);

        assertNotEquals("openid-plain-value-123456", view.getMpOpenid());
        assertFalse(view.getMpOpenid().contains("plain-value"));
    }

    @Test
    void editingWithMaskedOpenidKeepsOriginalBinding() {
        NotifyReceiver existing = new NotifyReceiver();
        existing.setId(7L);
        existing.setTenantId("100001");
        existing.setOwnerScope("TENANT");
        existing.setName("财务");
        existing.setMpOpenid("openid-plain-value-123456");
        when(receiverMapper.selectOne(any())).thenReturn(existing);
        NotifyReceiver body = new NotifyReceiver();
        body.setId(7L);
        body.setName("财务");
        body.setMpOpenid(NotifySensitive.maskOpenid("openid-plain-value-123456"));
        body.setChannels("WECHAT_MP");
        body.setScenes("risk_alert");

        receiverService.save("100001", body);

        ArgumentCaptor<NotifyReceiver> captor = ArgumentCaptor.forClass(NotifyReceiver.class);
        verify(receiverMapper).updateById(captor.capture());
        assertEquals("openid-plain-value-123456", captor.getValue().getMpOpenid());
    }

    @Test
    void inAppChannelRequiresPrincipalBinding() {
        NotifyReceiver body = new NotifyReceiver();
        body.setName("外部联系人");
        body.setChannels("IN_APP");

        assertThrows(ServiceException.class, () -> receiverService.save("100001", body));
    }
}
