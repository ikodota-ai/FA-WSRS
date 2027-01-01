package org.dromara.fawrs.notify;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.notify.catalog.NotifySceneCatalog;
import org.dromara.fawrs.notify.domain.NotifyScenePolicy;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.mapper.NotifyScenePolicyMapper;
import org.dromara.fawrs.notify.service.NotifyScenePolicyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifyScenePolicyServiceTest {

    @Mock private NotifyScenePolicyMapper policyMapper;
    @Mock private NotifyLogMapper logMapper;
    private NotifyScenePolicyService service;

    @BeforeEach
    void setUp() {
        service = new NotifyScenePolicyService(policyMapper, logMapper, new NotifySceneCatalog());
    }

    @Test
    void missingRowUsesCatalogDefaultsAndDailyDigestTime() {
        when(policyMapper.selectOne(any())).thenReturn(null);
        NotifyScenePolicyService.EffectivePolicy policy = service.effective("100001", "commission_daily");
        assertTrue(policy.enabled());
        assertEquals("22:00", policy.digestTime());
        assertFalse(policy.explicit());
    }

    @Test
    void savedPolicyIntersectsChannelsAndRejectsInvalidTime() {
        NotifyScenePolicy row = new NotifyScenePolicy();
        row.setEnabled(true);
        row.setAllowedChannels("IN_APP,SMS");
        row.setDigestTime("21:30");
        when(policyMapper.selectOne(any())).thenReturn(row);

        assertEquals(Set.of("IN_APP"), service.filterChannels(
            "100001", "sale_reported", Set.of("IN_APP", "SMS")));
        assertThrows(ServiceException.class, () -> service.validateDigestTime("24:00"));
        assertThrows(ServiceException.class, () -> service.validateDigestTime("9:30"));
    }
}
