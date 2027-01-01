package org.dromara.fawrs.risk;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.service.NotifyDirectoryService;
import org.dromara.fawrs.notify.service.NotifySubscriptionService;
import org.dromara.fawrs.risk.domain.QrcodeRiskRecipient;
import org.dromara.fawrs.risk.mapper.QrcodeRiskRecipientMapper;
import org.dromara.fawrs.risk.service.RiskRecipientService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class RiskRecipientServiceTest {

    @Mock private QrcodeRiskRecipientMapper recipientMapper;
    @Mock private NotifyDirectoryService directoryService;
    @Mock private NotifySubscriptionService subscriptionService;
    @InjectMocks private RiskRecipientService service;

    @BeforeEach
    void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, QrcodeRiskRecipient.class);
    }

    @Test
    void listOnlyReturnsReceiversSubscribedToRiskAlerts() {
        when(recipientMapper.selectList(any())).thenReturn(List.of());

        service.list("100001");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<QrcodeRiskRecipient>> captor =
            ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(recipientMapper).selectList(captor.capture());
        assertTrue(captor.getValue().getSqlSegment().contains("find_in_set('risk_alert', scenes)"),
            "风控负责人列表必须按 risk_alert 订阅过滤：" + captor.getValue().getSqlSegment());
    }

    @Test
    void savingRiskRecipientKeepsOtherSceneSubscriptions() {
        QrcodeRiskRecipient existing = new QrcodeRiskRecipient();
        existing.setId(9L);
        existing.setTenantId("100001");
        existing.setOwnerScope("TENANT");
        existing.setName("负责人");
        existing.setChannels("SMS");
        existing.setScenes("low_balance,arrears");
        when(recipientMapper.selectOne(any())).thenReturn(existing);

        QrcodeRiskRecipient body = new QrcodeRiskRecipient();
        body.setId(9L);
        body.setName("负责人");
        body.setPhone("13800000000");
        body.setChannels("SMS");
        body.setStatus("0");

        service.save("100001", body);

        assertTrue(existing.getScenes().contains("risk_alert"));
        assertTrue(existing.getScenes().contains("low_balance"));
        assertTrue(existing.getScenes().contains("arrears"));
        assertFalse(existing.getScenes().contains("after_sale"));
        verify(recipientMapper).updateById(existing);
    }

    @Test
    void personalReceiverCannotBeEditedAsTenantRiskRecipient() {
        QrcodeRiskRecipient existing = new QrcodeRiskRecipient();
        existing.setId(9L);
        existing.setTenantId("100001");
        existing.setOwnerScope("SELF");
        existing.setOwnerId(88L);
        existing.setName("店员甲");
        existing.setPhone("13800000000");
        existing.setChannels("SMS");
        when(recipientMapper.selectOne(any())).thenReturn(existing);

        QrcodeRiskRecipient body = new QrcodeRiskRecipient();
        body.setId(9L);
        body.setName("风控负责人");
        body.setPhone("13800000000");
        body.setChannels("SMS");
        body.setStatus("0");

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.save("100001", body));

        assertTrue(error.getMessage().contains("各自通知设置"));
        verify(recipientMapper, org.mockito.Mockito.never())
            .updateById(any(QrcodeRiskRecipient.class));
        verify(subscriptionService, org.mockito.Mockito.never()).saveScene(any(), any());
    }

    @Test
    void riskRecipientCannotBeBoundToStoreMerchantOrSalesperson() {
        QrcodeRiskRecipient body = new QrcodeRiskRecipient();
        body.setPrincipalType(NotifyPrincipal.STORE);
        body.setPrincipalId(55L);
        body.setName("门店负责人");
        body.setChannels("SMS");
        body.setPhone("13800000000");

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.save("100001", body));

        assertTrue(error.getMessage().contains("只能绑定企业内部系统账号或作为外部负责人"));
    }

    @Test
    void boundPrincipalCanHaveEditableDisplayName() {
        when(directoryService.resolve("100001", NotifyPrincipal.SYS_USER, 901L))
            .thenReturn(new NotifyDirectoryService.ResolvedPrincipal(
                NotifyPrincipal.SYS_USER, 901L, "张三", "13800000000", null, "zhangsan"));

        QrcodeRiskRecipient body = new QrcodeRiskRecipient();
        body.setPrincipalType(NotifyPrincipal.SYS_USER);
        body.setPrincipalId(901L);
        body.setName("风控值班人");
        body.setChannels("SMS");

        service.save("100001", body);

        ArgumentCaptor<QrcodeRiskRecipient> captor = ArgumentCaptor.forClass(QrcodeRiskRecipient.class);
        verify(recipientMapper).insert(captor.capture());
        assertEquals("风控值班人", captor.getValue().getName());
        assertEquals("13800000000", captor.getValue().getPhone());
    }

    @Test
    void internalPrincipalOptionsAlwaysQuerySystemUsers() {
        when(directoryService.options("100001", NotifyPrincipal.SYS_USER, "张三"))
            .thenReturn(List.of());

        service.internalPrincipalOptions("100001", "张三");

        verify(directoryService).options("100001", NotifyPrincipal.SYS_USER, "张三");
    }
}
