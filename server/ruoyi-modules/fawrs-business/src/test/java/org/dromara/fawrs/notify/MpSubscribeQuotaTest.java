package org.dromara.fawrs.notify;

import org.dromara.fawrs.commission.service.StaffWxIdentityClient;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.domain.NotifyWxBinding;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.mapper.NotifyMpTemplateMapper;
import org.dromara.fawrs.notify.mapper.NotifySubscribeQuotaMapper;
import org.dromara.fawrs.notify.mapper.NotifyWxBindingMapper;
import org.dromara.fawrs.notify.service.MpSubscribeClient;
import org.dromara.fawrs.notify.service.MpSubscribeService;
import org.dromara.fawrs.wechatopen.service.WechatOpenCrypto;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class MpSubscribeQuotaTest {

    @Mock private NotifyWxBindingMapper bindingMapper;
    @Mock private NotifySubscribeQuotaMapper quotaMapper;
    @Mock private NotifyMpTemplateMapper templateMapper;
    @Mock private NotifyLogMapper logMapper;
    @Mock private WechatOpenCrypto crypto;
    @Mock private StaffWxIdentityClient identityClient;
    @Mock private MpSubscribeClient subscribeClient;

    @Test
    void quotaRequiresBindingAndPositiveRemainingCount() {
        MpSubscribeService service = new MpSubscribeService(bindingMapper, quotaMapper,
            templateMapper, logMapper, crypto, identityClient, subscribeClient);
        NotifyPrincipal principal = new NotifyPrincipal("100001", NotifyPrincipal.SALESPERSON, 88L, "店员甲");
        NotifyWxBinding binding = new NotifyWxBinding();
        binding.setId(5L);
        when(bindingMapper.selectList(any())).thenReturn(List.of(binding));
        when(quotaMapper.selectCount(any())).thenReturn(1L, 0L);

        assertTrue(service.hasQuota("100001", principal, "sale_reported"));
        assertFalse(service.hasQuota("100001", principal, "sale_reported"));
    }
}
