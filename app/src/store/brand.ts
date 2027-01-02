import { reactive } from 'vue';
import { getBrand } from '@/api/auth';
import type { BrandInfo } from '@/api/types';
import { resolveExtTenantId } from '@/ext';
import { applyTheme, restoreTheme } from './theme';

/**
 * 品牌store：按 ext 租户标识下发租户品牌（代发小程序），否则平台默认品牌；
 * H5 端把主题色写入 CSS 变量 --brand-color 供页面使用
 */
const state = reactive<{ brand: BrandInfo; loaded: boolean }>({
  brand: { platformName: '', logo: '', servicePhone: '' },
  loaded: false
});

export function useBrand() {
  return state;
}

let loadedTenant = '';

export function loadBrand(force = false, tenantId?: string): Promise<BrandInfo> {
  const targetTenant = tenantId || resolveExtTenantId() || '';
  if (state.loaded && !force && loadedTenant === targetTenant) {
    applyTheme(state.brand.mobileTemplate, state.brand.themeColor, targetTenant);
    return Promise.resolve(state.brand);
  }
  if (targetTenant) {
    restoreTheme(targetTenant);
  }
  return getBrand(targetTenant || undefined)
    .then((data) => {
      state.brand = data;
      state.loaded = true;
      loadedTenant = targetTenant;
      applyThemeColor(data.themeColor);
      applyTheme(data.mobileTemplate, data.themeColor, targetTenant);
      return data;
    })
    .catch(() => state.brand);
}

/** H5 注入主题色 CSS 变量 */
function applyThemeColor(color?: string) {
  if (!color) {
    return;
  }
  // #ifdef H5
  document.documentElement.style.setProperty('--brand-color', color);
  // #endif
}
