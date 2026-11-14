import { reactive } from 'vue';
import { getBrand } from '@/api/auth';
import type { BrandInfo } from '@/api/types';
import { resolveExtTenantId } from '@/ext';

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

export function loadBrand(force = false): Promise<BrandInfo> {
  if (state.loaded && !force) {
    return Promise.resolve(state.brand);
  }
  return getBrand(resolveExtTenantId() || undefined)
    .then((data) => {
      state.brand = data;
      state.loaded = true;
      applyThemeColor(data.themeColor);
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
