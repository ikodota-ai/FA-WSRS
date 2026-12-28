package org.dromara.fawrs.qrcode.service;

import cn.hutool.json.JSONUtil;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.service.SalespersonWecomService;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.MemberView;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.QrView;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.SyncResult;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class WeworkStaffMappingServiceTest {

    private static final String TENANT = "952446";
    private static final Long STORE_ID = 10L;
    private static final Long MERCHANT_ID = 20L;

    @Mock
    private TenantWeworkConfigService configService;
    @Mock
    private WeworkApiClient wecomApiClient;
    @Mock
    private SalespersonWecomService wecomService;
    @Mock
    private SalespersonMapper salespersonMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private MerchantMapper merchantMapper;

    private WeworkStaffMappingService service;
    private Salesperson bound;
    private Salesperson unbound;

    @BeforeEach
    void setUp() {
        UserScopeService userScopeService = new UserScopeService(null, null, null, null);
        service = new WeworkStaffMappingService(configService, wecomApiClient, wecomService,
            salespersonMapper, storeMapper, merchantMapper, userScopeService);
        bound = staff(1L, "张三", "zhangsan", null);
        unbound = staff(2L, "李四", null, null);
        lenient().when(configService.getByTenant(TENANT)).thenReturn(new TenantWeworkConfig());
        lenient().when(storeMapper.selectList(any())).thenReturn(List.of(store()));
        lenient().when(merchantMapper.selectList(any())).thenReturn(List.of(merchant()));
        lenient().when(salespersonMapper.selectList(any())).thenReturn(List.of(bound, unbound));
    }

    @Test
    void syncReturnsExistingBindingAndDegradesWhenUserDetailFails() {
        when(wecomApiClient.listFollowUsers(any())).thenReturn(List.of("zhangsan", "lisi"));
        when(wecomApiClient.getUserDetail(any(), eq("zhangsan")))
            .thenReturn(new WeworkApiClient.WeworkUserDetail("zhangsan", "张三", "avatar"));
        when(wecomApiClient.getUserDetail(any(), eq("lisi")))
            .thenThrow(new ServiceException("no permission"));

        SyncResult result = service.syncMembers(TENANT, UserScope.unrestricted());

        assertEquals(2, result.members().size());
        assertEquals(1, result.detailFailureCount());
        MemberView zhangsan = result.members().stream()
            .filter(member -> member.userid().equals("zhangsan")).findFirst().orElseThrow();
        assertEquals(1L, zhangsan.boundSalespersonId());
        assertEquals("张三", zhangsan.boundSalespersonName());
        assertEquals("测试门店", zhangsan.boundSalespersonStoreName());
        MemberView lisi = result.members().stream()
            .filter(member -> member.userid().equals("lisi")).findFirst().orElseThrow();
        assertFalse(lisi.detailAvailable());
        assertEquals("lisi", lisi.userid());
        assertNull(lisi.suggestedSalespersonId());
    }

    @Test
    void syncReportsFirstUserDetailErrorCodeForPermissionTroubleshooting() {
        when(wecomApiClient.listFollowUsers(any())).thenReturn(List.of("lisi", "wangwu"));
        when(wecomApiClient.getUserDetail(any(), eq("lisi")))
            .thenThrow(new ServiceException("企微 API 调用失败 errcode=60011, errmsg=no privilege"));
        when(wecomApiClient.getUserDetail(any(), eq("wangwu")))
            .thenThrow(new ServiceException("企微 API 调用失败 errcode=48002, errmsg=api forbidden"));

        SyncResult result = service.syncMembers(TENANT, UserScope.unrestricted());

        assertEquals(2, result.detailFailureCount());
        assertEquals(60011, result.firstDetailErrorCode());
    }

    @Test
    void uniqueSameNameCandidateIsRecommendedButNotBoundAutomatically() {
        when(wecomApiClient.listFollowUsers(any())).thenReturn(List.of("lisi"));
        when(wecomApiClient.getUserDetail(any(), eq("lisi")))
            .thenReturn(new WeworkApiClient.WeworkUserDetail("lisi", "李四", null));

        SyncResult result = service.syncMembers(TENANT, UserScope.unrestricted());

        MemberView member = result.members().get(0);
        assertEquals(2L, member.suggestedSalespersonId());
        assertEquals("UNIQUE_NAME", member.suggestionReason());
        assertNull(result.firstDetailErrorCode());
        verify(wecomService, never()).bindUserid(any(), any(), any(), any(), any());
    }

    @Test
    void duplicateSameNameCandidatesProduceNoRecommendation() {
        Salesperson anotherLisi = staff(3L, "李四", null, null);
        when(salespersonMapper.selectList(any())).thenReturn(List.of(bound, unbound, anotherLisi));
        when(wecomApiClient.listFollowUsers(any())).thenReturn(List.of("lisi"));
        when(wecomApiClient.getUserDetail(any(), eq("lisi")))
            .thenReturn(new WeworkApiClient.WeworkUserDetail("lisi", "李四", null));

        SyncResult result = service.syncMembers(TENANT, UserScope.unrestricted());

        assertNull(result.members().get(0).suggestedSalespersonId());
        assertNull(result.members().get(0).suggestionReason());
    }

    @Test
    void generateQrRejectsStoreOutsideCurrentScope() {
        when(salespersonMapper.selectById(1L)).thenReturn(bound);
        when(storeMapper.selectById(STORE_ID)).thenReturn(store());
        UserScope limited = UserScope.of(Set.of(), Set.of(999L), Set.of(88L));

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.generateQr(TENANT, limited, 1L, false));

        assertTrue(error.getMessage().contains("无权"));
        verifyNoInteractions(wecomApiClient);
    }

    @Test
    void generateQrRequiresWecomUserid() {
        when(salespersonMapper.selectById(2L)).thenReturn(unbound);
        when(storeMapper.selectById(STORE_ID)).thenReturn(store());

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.generateQr(TENANT, UserScope.unrestricted(), 2L, false));

        assertTrue(error.getMessage().contains("企微成员"));
        verifyNoInteractions(wecomApiClient);
    }

    @Test
    void existingQrIsReusedWithoutCallingWecom() {
        bound.setWecomQrUrl("https://old-qr");
        when(salespersonMapper.selectById(1L)).thenReturn(bound);
        when(storeMapper.selectById(STORE_ID)).thenReturn(store());

        QrView result = service.generateQr(TENANT, UserScope.unrestricted(), 1L, false);

        assertEquals("https://old-qr", result.qrUrl());
        verifyNoInteractions(wecomApiClient);
        verify(wecomService, never()).updateQrUrl(any(), any(), any(), any());
    }

    @Test
    void forceRefreshCreatesAndPersistsNewFixedQr() {
        when(salespersonMapper.selectById(1L)).thenReturn(bound);
        when(storeMapper.selectById(STORE_ID)).thenReturn(store());
        when(wecomApiClient.addFixedContactWay(any(), eq("zhangsan")))
            .thenReturn(JSONUtil.createObj().set("qr_code", "https://new-qr"));

        QrView result = service.generateQr(TENANT, UserScope.unrestricted(), 1L, true);

        assertEquals("https://new-qr", result.qrUrl());
        verify(wecomService).updateQrUrl(TENANT, 1L, STORE_ID, "https://new-qr");
    }

    private Salesperson staff(Long id, String name, String userid, String qrUrl) {
        Salesperson staff = new Salesperson();
        staff.setId(id);
        staff.setTenantId(TENANT);
        staff.setStoreId(STORE_ID);
        staff.setName(name);
        staff.setStatus("0");
        staff.setWecomUserid(userid);
        staff.setWecomQrUrl(qrUrl);
        return staff;
    }

    private Store store() {
        Store store = new Store();
        store.setId(STORE_ID);
        store.setTenantId(TENANT);
        store.setMerchantId(MERCHANT_ID);
        store.setName("测试门店");
        return store;
    }

    private Merchant merchant() {
        Merchant merchant = new Merchant();
        merchant.setId(MERCHANT_ID);
        merchant.setTenantId(TENANT);
        merchant.setName("测试商家");
        return merchant;
    }
}
