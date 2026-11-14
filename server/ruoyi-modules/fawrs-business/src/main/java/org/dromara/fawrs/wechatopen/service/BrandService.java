package org.dromara.fawrs.wechatopen.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.config.FawrsBrandProperties;
import org.dromara.fawrs.wechatopen.domain.TenantBrand;
import org.dromara.fawrs.wechatopen.mapper.TenantBrandMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 租户品牌配置（平台维护）；门店端品牌下发（租户品牌优先，回退平台品牌）
 */
@Service
@RequiredArgsConstructor
public class BrandService {

    private final TenantBrandMapper tenantBrandMapper;
    private final FawrsBrandProperties platformBrand;

    /**
     * 查询租户品牌（平台）
     */
    public TenantBrand get(String tenantId) {
        return TenantHelper.ignore(() -> tenantBrandMapper.selectOne(new LambdaQueryWrapper<TenantBrand>()
            .eq(TenantBrand::getTenantId, tenantId)));
    }

    /**
     * 保存租户品牌（upsert；平台）
     */
    public void save(String tenantId, String brandName, String logo, String themeColor) {
        TenantHelper.ignore(() -> {
            TenantBrand row = get(tenantId);
            if (row == null) {
                row = new TenantBrand();
                row.setTenantId(tenantId);
                row.setCreateTime(LocalDateTime.now());
            }
            row.setBrandName(brandName);
            row.setLogo(logo);
            row.setThemeColor(themeColor);
            row.setUpdateTime(LocalDateTime.now());
            if (row.getId() == null) {
                tenantBrandMapper.insert(row);
            } else {
                tenantBrandMapper.updateById(row);
            }
        });
    }

    /**
     * 门店端品牌下发：tenantId 有品牌配置用租户的，否则回退平台默认
     */
    public Map<String, Object> brandForClient(String tenantId) {
        Map<String, Object> data = new LinkedHashMap<>();
        TenantBrand brand = tenantId == null ? null : get(tenantId);
        if (brand != null) {
            data.put("platformName", brand.getBrandName());
            data.put("logo", brand.getLogo() == null ? "" : brand.getLogo());
            data.put("themeColor", brand.getThemeColor() == null ? "#409EFF" : brand.getThemeColor());
        } else {
            data.put("platformName", platformBrand.getPlatformName());
            data.put("logo", platformBrand.getLogo());
            data.put("themeColor", "#409EFF");
        }
        data.put("servicePhone", platformBrand.getServicePhone());
        return data;
    }
}
