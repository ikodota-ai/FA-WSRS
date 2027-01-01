package org.dromara.fawrs.notify;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.commission.service.StaffWxIdentityClient;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.NotifyMpTemplate;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.domain.NotifySubscribeQuota;
import org.dromara.fawrs.notify.domain.NotifyWxBinding;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.mapper.NotifyMpTemplateMapper;
import org.dromara.fawrs.notify.mapper.NotifySubscribeQuotaMapper;
import org.dromara.fawrs.notify.mapper.NotifyWxBindingMapper;
import org.dromara.fawrs.notify.service.MpSubscribeClient;
import org.dromara.fawrs.notify.service.MpSubscribeService;
import org.dromara.fawrs.wechatopen.service.WechatOpenCrypto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class MpSubscribeServiceTest {

    @Mock private NotifyWxBindingMapper bindingMapper;
    @Mock private NotifySubscribeQuotaMapper quotaMapper;
    @Mock private NotifyMpTemplateMapper templateMapper;
    @Mock private NotifyLogMapper logMapper;
    @Mock private WechatOpenCrypto crypto;
    @Mock private StaffWxIdentityClient identityClient;
    @Mock private MpSubscribeClient subscribeClient;

    private MockedStatic<TenantHelper> tenantHelper;
    private MpSubscribeService service;

    @BeforeEach
    void setUp() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, NotifyMpTemplate.class);
        TableInfoHelper.initTableInfo(assistant, NotifyWxBinding.class);
        TableInfoHelper.initTableInfo(assistant, NotifySubscribeQuota.class);
        TableInfoHelper.initTableInfo(assistant, NotifyLog.class);
        tenantHelper = mockStatic(TenantHelper.class);
        tenantHelper.when(() -> TenantHelper.ignore(any(Supplier.class)))
            .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
        service = new MpSubscribeService(bindingMapper, quotaMapper, templateMapper,
            logMapper, crypto, identityClient, subscribeClient);
    }

    @AfterEach
    void tearDown() {
        tenantHelper.close();
    }

    @Test
    void subscriptionOptionsExcludeDisabledTemplates() {
        NotifyMpTemplate enabled = template();
        NotifyMpTemplate disabled = template();
        disabled.setId(2L);
        disabled.setScene("after_sale");
        disabled.setStatus("1");
        when(templateMapper.selectList(any())).thenReturn(List.of(enabled, disabled));

        var options = service.subscriptionOptions("100001");

        assertEquals(1, options.size());
        assertEquals("risk_alert", options.get(0).scene());
        assertEquals("TPL-1", options.get(0).templateId());
    }

    @Test
    void zeroQuotaSkipsWechatAndRecordsFailure() {
        NotifyMpTemplate template = template();
        NotifyWxBinding binding = binding();
        NotifySubscribeQuota quota = quota(0);
        when(templateMapper.selectOne(any())).thenReturn(template);
        when(bindingMapper.selectOne(any())).thenReturn(binding);
        when(quotaMapper.selectOne(any())).thenReturn(quota);
        NotifyLog row = log();

        NotifyLog result = service.send(row, Map.of("title", "标题"));

        assertEquals(NotifyLog.STATUS_FAIL, result.getStatus());
        verify(subscribeClient, never()).send(anyString(), anyString(), anyString(), anyString(), anyMap());
        verify(logMapper).insert(row);
    }

    @Test
    void successfulWechatSendConsumesOneQuotaAndLogsSuccess() {
        NotifyMpTemplate template = template();
        NotifyWxBinding binding = binding();
        NotifySubscribeQuota quota = quota(2);
        when(templateMapper.selectOne(any())).thenReturn(template);
        when(bindingMapper.selectOne(any())).thenReturn(binding);
        when(quotaMapper.selectOne(any())).thenReturn(quota);
        when(quotaMapper.update(isNull(), any())).thenReturn(1);
        when(crypto.decrypt("openid-cipher")).thenReturn("openid-plain");
        NotifyLog row = log();

        NotifyLog result = service.send(row, Map.of("title", "标题"));

        assertEquals(NotifyLog.STATUS_SUCCESS, result.getStatus());
        verify(subscribeClient).send(eq("100001"), eq("openid-plain"), eq("TPL-1"),
            eq("pages/notify/index"), anyMap());
        verify(quotaMapper).update(isNull(), any());
        verify(logMapper).insert(row);
    }

    @Test
    void resendUpdatesTheExistingLogInsteadOfInsertingAnother() {
        NotifyMpTemplate template = template();
        NotifyWxBinding binding = binding();
        NotifySubscribeQuota quota = quota(2);
        when(templateMapper.selectOne(any())).thenReturn(template);
        when(bindingMapper.selectOne(any())).thenReturn(binding);
        when(quotaMapper.selectOne(any())).thenReturn(quota);
        when(quotaMapper.update(isNull(), any())).thenReturn(1);
        when(crypto.decrypt("openid-cipher")).thenReturn("openid-plain");
        NotifyLog row = log();
        row.setId(77L);

        service.send(row, Map.of("title", "标题"));

        verify(logMapper).updateById(row);
        verify(logMapper, never()).insert(row);
    }

    @Test
    void wechatFailureRestoresReservedQuota() {
        NotifyMpTemplate template = template();
        NotifyWxBinding binding = binding();
        NotifySubscribeQuota quota = quota(1);
        when(templateMapper.selectOne(any())).thenReturn(template);
        when(bindingMapper.selectOne(any())).thenReturn(binding);
        when(quotaMapper.selectOne(any())).thenReturn(quota);
        when(quotaMapper.update(isNull(), any())).thenReturn(1);
        when(crypto.decrypt("openid-cipher")).thenReturn("openid-plain");
        doThrow(new ServiceException("微信拒收")).when(subscribeClient)
            .send(anyString(), anyString(), anyString(), anyString(), anyMap());
        NotifyLog row = log();

        NotifyLog result = service.send(row, Map.of("title", "标题"));

        assertEquals(NotifyLog.STATUS_FAIL, result.getStatus());
        verify(quotaMapper, times(2)).update(isNull(), any());
        verify(logMapper).insert(row);
    }

    @Test
    void bindAndAcceptPersistsEncryptedIdentityAndAddsQuota() {
        when(identityClient.exchange("100001", "js-code"))
            .thenReturn(new StaffWxIdentityClient.Identity("wx-app", "openid-plain"));
        when(crypto.encrypt("openid-plain")).thenReturn("openid-cipher");
        when(bindingMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            NotifyWxBinding saved = invocation.getArgument(0);
            saved.setId(9L);
            return 1;
        }).when(bindingMapper).insert(any(NotifyWxBinding.class));
        when(templateMapper.selectOne(any())).thenReturn(template());
        when(quotaMapper.selectOne(any())).thenReturn(null);
        NotifyPrincipal principal = new NotifyPrincipal("100001", NotifyPrincipal.SYS_USER, 88L, "管理员");

        Map<String, Integer> result = service.bindAndAccept("100001", principal,
            "js-code", Map.of("risk_alert", "accept", "after_sale", "reject"));

        assertEquals(1, result.get("accepted"));
        verify(bindingMapper).insert(any(NotifyWxBinding.class));
        verify(quotaMapper).insert(any(NotifySubscribeQuota.class));
        verify(quotaMapper, never()).update(isNull(), any());
    }

    private NotifyMpTemplate template() {
        NotifyMpTemplate template = new NotifyMpTemplate();
        template.setTenantId("100001");
        template.setScene("risk_alert");
        template.setTemplateId("TPL-1");
        template.setPage("pages/notify/index");
        template.setStatus("0");
        return template;
    }

    private NotifyWxBinding binding() {
        NotifyWxBinding binding = new NotifyWxBinding();
        binding.setId(9L);
        binding.setTenantId("100001");
        binding.setOpenidCipher("openid-cipher");
        return binding;
    }

    private NotifySubscribeQuota quota(int remaining) {
        NotifySubscribeQuota quota = new NotifySubscribeQuota();
        quota.setId(19L);
        quota.setTenantId("100001");
        quota.setRemaining(remaining);
        return quota;
    }

    private NotifyLog log() {
        NotifyLog row = new NotifyLog();
        row.setTenantId("100001");
        row.setScene("risk_alert");
        row.setChannel(NotifyLog.CHANNEL_MP_SUBSCRIBE);
        row.setPrincipalType("SYS_USER");
        row.setPrincipalId(88L);
        row.setTitle("标题");
        row.setContent("正文");
        return row;
    }
}
