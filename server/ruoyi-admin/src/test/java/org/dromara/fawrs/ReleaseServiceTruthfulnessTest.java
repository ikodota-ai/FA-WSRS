package org.dromara.fawrs;

import cn.hutool.json.JSONUtil;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.wechatopen.domain.TenantBrand;
import org.dromara.fawrs.wechatopen.domain.WechatOpenAuthorizer;
import org.dromara.fawrs.wechatopen.domain.WechatOpenRelease;
import org.dromara.fawrs.wechatopen.mapper.WechatOpenReleaseMapper;
import org.dromara.fawrs.wechatopen.service.BrandService;
import org.dromara.fawrs.wechatopen.service.ReleaseService;
import org.dromara.fawrs.wechatopen.service.WechatOpenApiClient;
import org.dromara.fawrs.wechatopen.service.WechatOpenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
class ReleaseServiceTruthfulnessTest {

    private static final String TENANT = "100001";

    private WechatOpenReleaseMapper releaseMapper;
    private WechatOpenService wechatOpenService;
    private WechatOpenApiClient apiClient;
    private IntegrationProperties properties;
    private ReleaseService releaseService;

    @BeforeEach
    void setUp() {
        releaseMapper = mock(WechatOpenReleaseMapper.class);
        wechatOpenService = mock(WechatOpenService.class);
        BrandService brandService = mock(BrandService.class);
        apiClient = mock(WechatOpenApiClient.class);
        properties = new IntegrationProperties();
        releaseService = new ReleaseService(releaseMapper, wechatOpenService, brandService, apiClient, properties);
        when(wechatOpenService.provider()).thenAnswer(invocation -> properties.getMp().getProvider());

        WechatOpenAuthorizer authorizer = new WechatOpenAuthorizer();
        authorizer.setTenantId(TENANT);
        authorizer.setAuthorizerAppid("wxAUTHORIZER");
        when(wechatOpenService.requireAuthorized(TENANT)).thenReturn(authorizer);
        when(wechatOpenService.authorizerAccessToken(TENANT)).thenReturn("authorizer-token");
        TenantBrand brand = new TenantBrand();
        brand.setBrandName("测试品牌");
        when(brandService.get(TENANT)).thenReturn(brand);
    }

    @Test
    void wechatProviderWithoutTemplateFailsInsteadOfCreatingMockDraft() {
        properties.getMp().setProvider("wechat");
        properties.getMp().getWechat().setReleaseApiBase("https://api.example.com");

        ServiceException error = assertThrows(ServiceException.class,
            () -> releaseService.commitDraft(TENANT));

        assertEquals(501, error.getCode());
        assertTrue(error.getMessage().contains("templateId"));
        verify(releaseMapper, never()).insert(any(WechatOpenRelease.class));
        verify(apiClient, never()).commitCode(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void mockPipelineCannotRunWhenWechatMockIsDisabled() {
        properties.getMp().setProvider("mock");
        properties.setWechatMockAllowed(false);

        ServiceException error = assertThrows(ServiceException.class,
            () -> releaseService.commitDraft(TENANT));

        assertEquals(501, error.getCode());
        assertTrue(error.getMessage().contains("演示通道已禁用"));
        verify(releaseMapper, never()).insert(any(WechatOpenRelease.class));
    }

    @Test
    void realPublishIsBlockedUntilWechatAuditStatusIsSuccess() {
        configureRealProvider();
        WechatOpenRelease latest = auditingRelease();
        when(releaseMapper.selectOne(any())).thenReturn(latest);
        when(apiClient.getAuditStatus(eq("authorizer-token"), anyLong()))
            .thenReturn(JSONUtil.parseObj("{\"errcode\":0,\"status\":2,\"reason\":\"审核中\"}"));

        ServiceException error = assertThrows(ServiceException.class,
            () -> releaseService.publish(TENANT));

        assertTrue(error.getMessage().contains("审核尚未通过"));
        verify(apiClient, never()).release(anyString());
        verify(releaseMapper, never()).updateById(any(WechatOpenRelease.class));
    }

    @Test
    void realProviderCannotInjectAuditRejection() {
        configureRealProvider();
        when(releaseMapper.selectOne(any())).thenReturn(auditingRelease());

        ServiceException error = assertThrows(ServiceException.class,
            () -> releaseService.reject(TENANT, "人工模拟驳回"));

        assertEquals(501, error.getCode());
        verify(releaseMapper, never()).updateById(any(WechatOpenRelease.class));
    }

    private void configureRealProvider() {
        properties.getMp().setProvider("wechat");
        properties.getMp().getWechat().setTemplateId("TPL-1001");
        properties.getMp().getWechat().setReleaseApiBase("https://api.example.com");
    }

    private WechatOpenRelease auditingRelease() {
        WechatOpenRelease release = new WechatOpenRelease();
        release.setId(99L);
        release.setTenantId(TENANT);
        release.setVersion("1.0.0");
        release.setAuditId("123456");
        release.setStatus(WechatOpenRelease.STATUS_AUDITING);
        release.setCreateTime(LocalDateTime.now());
        return release;
    }
}
