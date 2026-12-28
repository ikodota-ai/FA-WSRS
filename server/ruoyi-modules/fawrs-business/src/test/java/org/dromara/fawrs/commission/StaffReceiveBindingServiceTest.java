package org.dromara.fawrs.commission;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.domain.StaffReceiveBinding;
import org.dromara.fawrs.commission.mapper.StaffReceiveBindingMapper;
import org.dromara.fawrs.commission.service.StaffReceiveBindingService;
import org.dromara.fawrs.commission.service.StaffWxIdentityClient;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class StaffReceiveBindingServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, StaffReceiveBinding.class);
    }

    @Mock private StaffReceiveBindingMapper bindingMapper;
    @Mock private TenantWeworkConfigService weworkConfigService;
    @Mock private StaffWxIdentityClient identityClient;
    @InjectMocks private StaffReceiveBindingService bindingService;

    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.of(2026, 12, 28, 16, 0);
    }

    private void configuredAppid() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setTransferAppid("wx-staff-app");
        when(weworkConfigService.getByTenant("100001")).thenReturn(config);
    }

    @Test
    void missingTransferAppidStillReturnsViewableUnboundState() {
        when(weworkConfigService.getByTenant("100001")).thenReturn(null);

        Map<String, Object> view = bindingService.view("100001", 55L);

        assertFalse((Boolean) view.get("bound"));
        assertNull(view.get("appid"));
        assertEquals(Boolean.TRUE, view.get("configRequired"));
    }

    @Test
    void codeExchangeStoresEncryptedOpenidForCurrentStaff() {
        configuredAppid();
        when(identityClient.exchange("100001", "js-code")).thenReturn(
            new StaffWxIdentityClient.Identity("wx-staff-app", "openid-1"));
        when(weworkConfigService.encryptOpenid("openid-1")).thenReturn("cipher-1");

        bindingService.bindFromMiniProgram("100001", 55L, "js-code", now);

        ArgumentCaptor<StaffReceiveBinding> captor = ArgumentCaptor.forClass(StaffReceiveBinding.class);
        verify(bindingMapper).insert(captor.capture());
        StaffReceiveBinding row = captor.getValue();
        assertEquals(55L, row.getSalespersonId());
        assertEquals("wx-staff-app", row.getAppid());
        assertEquals("cipher-1", row.getOpenidCipher());
        assertNotEquals("openid-1", row.getOpenidHash());
        assertEquals(64, row.getOpenidHash().length());
        assertEquals(StaffReceiveBinding.STATUS_BOUND, row.getStatus());
    }

    @Test
    void exchangedAppidMustMatchTransferAppid() {
        configuredAppid();
        when(identityClient.exchange("100001", "js-code")).thenReturn(
            new StaffWxIdentityClient.Identity("wx-other-app", "openid-1"));

        assertThrows(ServiceException.class, () -> bindingService.bindFromMiniProgram(
            "100001", 55L, "js-code", now));
        verify(bindingMapper, never()).insert(any(StaffReceiveBinding.class));
    }

    @Test
    void sameWechatCannotBindAnotherStaff() {
        configuredAppid();
        when(identityClient.exchange("100001", "js-code")).thenReturn(
            new StaffWxIdentityClient.Identity("wx-staff-app", "openid-1"));
        StaffReceiveBinding other = new StaffReceiveBinding();
        other.setSalespersonId(99L);
        when(bindingMapper.selectOne(any())).thenReturn(other);

        assertThrows(ServiceException.class, () -> bindingService.bindFromMiniProgram(
            "100001", 55L, "js-code", now));
        verify(bindingMapper, never()).insert(any(StaffReceiveBinding.class));
    }

    @Test
    void payoutRequiresBoundOpenid() {
        assertThrows(ServiceException.class, () -> bindingService.requireOpenid(
            "100001", 55L, "wx-staff-app"));
    }
}
