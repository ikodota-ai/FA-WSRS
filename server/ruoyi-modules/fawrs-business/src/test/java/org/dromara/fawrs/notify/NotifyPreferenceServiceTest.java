package org.dromara.fawrs.notify;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.catalog.NotifySceneCatalog;
import org.dromara.fawrs.notify.catalog.NotifySceneDefinition;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.dromara.fawrs.notify.service.MpSubscribeService;
import org.dromara.fawrs.notify.service.NotifyDirectoryService;
import org.dromara.fawrs.notify.service.NotifyPreferenceService;
import org.dromara.fawrs.notify.service.NotifyPreferenceService.SaveStorePreference;
import org.dromara.fawrs.notify.service.NotifyScenePolicyService;
import org.dromara.fawrs.notify.service.NotifySubscriptionService;
import org.dromara.fawrs.notify.service.NotifySubjectService;
import org.dromara.fawrs.notify.service.NotifySubjectService.ManagedNotifySubject;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifyPreferenceServiceTest {

    @Mock private NotifySubjectService subjectService;
    @Mock private NotifyReceiverMapper receiverMapper;
    @Mock private NotifySubscriptionService subscriptionService;
    @Mock private NotifyScenePolicyService policyService;
    @Mock private NotifyDirectoryService directoryService;
    @Mock private MpSubscribeService mpSubscribeService;
    @Spy private NotifySceneCatalog catalog = new NotifySceneCatalog();
    @InjectMocks private NotifyPreferenceService service;

    @org.junit.jupiter.api.BeforeEach
    void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, NotifyReceiver.class);
    }

    @Test
    void storeViewUsesOnlyStoreScenesAndDoesNotExposeTenantScenes() {
        when(policyService.effective(anyString(), anyString())).thenReturn(
            new NotifyScenePolicyService.EffectivePolicy(true,
                Set.of("IN_APP", "MP_SUBSCRIBE", "WECHAT_MP", "SMS"),
                "21:30", null, false));
        ManagedNotifySubject subject = new ManagedNotifySubject(
            "100001", NotifyOwnerScope.STORE, 12L,
            NotifyPrincipal.STORE, 12L, "门店甲", 12L);
        when(subjectService.resolve(any(), any())).thenReturn(subject);
        when(subjectService.manageableStores(any())).thenReturn(List.of());
        when(receiverMapper.selectOne(any())).thenReturn(receiver(subject));
        when(subscriptionService.viewMap(70L)).thenReturn(Map.of());
        when(directoryService.resolve("100001", NotifyPrincipal.STORE, 12L))
            .thenReturn(new NotifyDirectoryService.ResolvedPrincipal(
                NotifyPrincipal.STORE, 12L, "门店甲", "13800000000", null, "S00001"));

        NotifyPreferenceService.StorePreferenceView view =
            service.storePreferences(storeUser(12L), null);

        assertTrue(view.scenes().stream()
            .allMatch(item -> NotifyOwnerScope.STORE.equals(item.ownerScope())));
        assertTrue(view.scenes().stream()
            .noneMatch(item -> "low_balance".equals(item.scene())));
    }

    @Test
    void enablingMpSubscribeRequiresAvailableWechatQuota() {
        ManagedNotifySubject subject = selfStaff();
        when(subjectService.resolve(any(), any())).thenReturn(subject);
        when(receiverMapper.selectOne(any())).thenReturn(receiver(subject));
        when(subscriptionService.viewMap(70L)).thenReturn(Map.of());
        when(policyService.filterChannels(eq("100001"), eq("sale_reported"), anySet()))
            .thenReturn(Set.of("MP_SUBSCRIBE"));
        doReturn(configurableSelfScene()).when(catalog)
            .requireConfigurable("sale_reported", NotifyOwnerScope.SELF);
        when(mpSubscribeService.hasQuota(eq("100001"), any(NotifyPrincipal.class),
            eq("sale_reported"))).thenReturn(false);

        assertThrows(ServiceException.class, () -> service.saveStorePreference(
            staffUser(88L, 12L),
            new SaveStorePreference(null, "sale_reported", true, List.of("MP_SUBSCRIBE"))));
    }

    @Test
    void personalReceiverLookupIsSeparatedFromTenantReceiver() {
        ManagedNotifySubject subject = selfStaff();
        when(subjectService.resolve(any(), any())).thenReturn(subject);
        when(receiverMapper.selectOne(any())).thenReturn(null);
        when(receiverMapper.insert(any(NotifyReceiver.class))).thenAnswer(invocation -> {
            invocation.<NotifyReceiver>getArgument(0).setId(70L);
            return 1;
        });
        when(subscriptionService.viewMap(70L)).thenReturn(Map.of());
        when(policyService.effective(anyString(), anyString())).thenReturn(
            new NotifyScenePolicyService.EffectivePolicy(true, Set.of("IN_APP"), null, null, false));

        service.storePreferences(staffUser(88L, 12L), null);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<NotifyReceiver>> captor =
            ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(receiverMapper).selectOne(captor.capture());
        assertTrue(captor.getValue().getSqlSegment().contains("owner_scope"),
            "个人订阅查询必须带 owner_scope，避免复用同一系统账号的企业岗位接收人");
    }

    @Test
    void plannedSceneCannotBeEnabledBeforeBusinessEventsAreConnected() {
        ManagedNotifySubject subject = selfStaff();
        when(subjectService.resolve(any(), any())).thenReturn(subject);
        when(receiverMapper.selectOne(any())).thenReturn(receiver(subject));

        assertThrows(ServiceException.class, () -> service.saveStorePreference(
            staffUser(88L, 12L),
            new SaveStorePreference(null, "commission_daily", true, List.of("IN_APP"))));
    }

    @Test
    void personalSceneListMatchesSalespersonOrWarehouseEmployeePrincipal() {
        ManagedNotifySubject employee = new ManagedNotifySubject(
            "100001", NotifyOwnerScope.SELF, 901L,
            NotifyPrincipal.SYS_USER, 901L, "仓管甲", null);
        when(subjectService.resolve(any(), any())).thenReturn(employee);
        when(subjectService.manageableStores(any())).thenReturn(List.of());
        when(receiverMapper.selectOne(any())).thenReturn(receiver(employee));
        when(subscriptionService.viewMap(70L)).thenReturn(Map.of());
        when(policyService.effective(anyString(), anyString())).thenReturn(
            new NotifyScenePolicyService.EffectivePolicy(true, Set.of("IN_APP"), null, null, false));

        NotifyPreferenceService.StorePreferenceView view = service.storePreferences(
            employeeUser(901L), null);

        assertTrue(view.scenes().stream().noneMatch(item -> "sale_reported".equals(item.scene())));
        NotifyPreferenceService.ScenePreferenceView warehouse = view.scenes().stream()
            .filter(item -> "warehouse_exception".equals(item.scene()))
            .findFirst().orElseThrow();
        assertTrue(warehouse.enabled());
        assertEquals(List.of("IN_APP"), warehouse.channels());
        assertThrows(ServiceException.class, () -> service.saveStorePreference(
            employeeUser(901L),
            new SaveStorePreference(null, "sale_reported", true, List.of("IN_APP"))));
    }

    private NotifySceneDefinition configurableSelfScene() {
        return new NotifySceneDefinition("sale_reported", "销售上报结果", "测试场景",
            NotifyOwnerScope.SELF, "店员本人", "PERSONAL", List.of("IN_APP"),
            List.of("IN_APP", "MP_SUBSCRIBE"), "REALTIME", 1, true, true);
    }

    private ManagedNotifySubject selfStaff() {
        return new ManagedNotifySubject("100001", NotifyOwnerScope.SELF, 88L,
            NotifyPrincipal.SALESPERSON, 88L, "店员甲", 12L);
    }

    private StoreLoginUser staffUser(Long salespersonId, Long storeId) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setIdentity(StoreIdentities.STAFF);
        user.setSalespersonId(salespersonId);
        user.setStoreId(storeId);
        return user;
    }

    private StoreLoginUser storeUser(Long storeId) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setIdentity(StoreIdentities.STORE);
        user.setStoreId(storeId);
        return user;
    }

    private StoreLoginUser employeeUser(Long userId) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setIdentity(StoreIdentities.EMPLOYEE);
        user.setUserId(userId);
        return user;
    }

    private NotifyReceiver receiver(ManagedNotifySubject subject) {
        NotifyReceiver row = new NotifyReceiver();
        row.setId(70L);
        row.setTenantId(subject.tenantId());
        row.setOwnerScope(subject.ownerScope());
        row.setOwnerId(subject.ownerId());
        row.setPrincipalType(subject.principalType());
        row.setPrincipalId(subject.principalId());
        row.setName(subject.displayName());
        row.setChannels("IN_APP");
        row.setScenes("");
        row.setStatus("0");
        return row;
    }
}
