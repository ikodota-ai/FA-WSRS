package org.dromara.fawrs.risk;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskEvent;
import org.dromara.fawrs.risk.mapper.QrcodeRiskActionMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskDeliveryMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskEventMapper;
import org.dromara.fawrs.risk.service.RiskQueryService;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class RiskQueryServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, QrcodeRiskAlert.class);
        TableInfoHelper.initTableInfo(assistant, QrcodeRiskEvent.class);
    }

    @Mock private QrcodeRiskAlertMapper alertMapper;
    @Mock private QrcodeRiskEventMapper eventMapper;
    @Mock private QrcodeRiskActionMapper actionMapper;
    @Mock private QrcodeRiskDeliveryMapper deliveryMapper;
    @Mock private UserScopeService userScopeService;

    private RiskQueryService queryService;

    @BeforeEach
    void setUp() {
        queryService = new RiskQueryService(alertMapper, eventMapper, actionMapper,
            deliveryMapper, userScopeService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void publicDetailReturnsOnlySafeAlertFields() {
        LocalDateTime now = LocalDateTime.now();
        QrcodeRiskAlert alert = new QrcodeRiskAlert();
        alert.setId(201L);
        alert.setTenantId("100001");
        alert.setType(QrcodeRiskAlert.TYPE_STAFF);
        alert.setTargetName("张三");
        alert.setStatus(QrcodeRiskAlert.STATUS_OPEN);
        alert.setTriggerCount(2);
        alert.setThresholdCount(2);
        alert.setTokenHash("must-not-leak");
        alert.setTokenExpireTime(now.plusHours(2));
        alert.setReleaseIp("1.2.3.4");
        alert.setReleaseUserAgent("private device");
        when(alertMapper.selectOne(any())).thenReturn(alert);

        QrcodeRiskEvent event = new QrcodeRiskEvent();
        event.setReturnNo("RT20261228001");
        event.setOrderNo("XS20261228001");
        event.setUniqueValue("TRACE001");
        event.setStoreName("测试门店");
        event.setStaffName("张三");
        event.setOccurredTime(now.minusHours(1));
        when(eventMapper.selectList(any())).thenReturn(List.of(event));

        Map<String, Object> result = queryService.publicDetail("raw-token");
        Object alertView = result.get("alert");
        assertInstanceOf(Map.class, alertView);
        Map<String, Object> safeAlert = (Map<String, Object>) alertView;

        assertEquals("STAFF", safeAlert.get("type"));
        assertEquals("张三", safeAlert.get("targetName"));
        assertEquals(2, safeAlert.get("triggerCount"));
        assertFalse(safeAlert.containsKey("tokenHash"));
        assertFalse(safeAlert.containsKey("tokenExpireTime"));
        assertFalse(safeAlert.containsKey("tokenUsedTime"));
        assertFalse(safeAlert.containsKey("releaseIp"));
        assertFalse(safeAlert.containsKey("releaseUserAgent"));
        assertFalse(safeAlert.containsKey("tenantId"));
        assertFalse(safeAlert.containsKey("openKey"));

        List<Map<String, Object>> events = (List<Map<String, Object>>) result.get("events");
        assertEquals("RT20261228001", events.get(0).get("returnNo"));
        assertFalse(events.get(0).containsKey("customerOpenid"));
    }

    @Test
    void publicDetailShowsAdminReleasedResultEvenWhenTokenWasNotUsed() {
        QrcodeRiskAlert alert = new QrcodeRiskAlert();
        alert.setId(202L);
        alert.setTenantId("100001");
        alert.setType(QrcodeRiskAlert.TYPE_CODE);
        alert.setStatus(QrcodeRiskAlert.STATUS_RELEASED);
        alert.setReleaseReason("管理员已核实");
        alert.setTokenExpireTime(LocalDateTime.now().minusDays(1));
        when(alertMapper.selectOne(any())).thenReturn(alert);
        when(eventMapper.selectList(any())).thenReturn(List.of());

        Map<String, Object> result = queryService.publicDetail("old-token");

        assertEquals(true, result.get("released"));
        assertEquals("RELEASED", ((Map<?, ?>) result.get("alert")).get("status"));
    }
}
