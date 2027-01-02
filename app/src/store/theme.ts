import { computed, reactive } from 'vue';
import { onReady, onShow } from '@dcloudio/uni-app';
import { getUser } from './user';
import { templateOption, themeRootStyle, type MobileTemplate } from './themeUtils';

interface ThemeState {
  template: MobileTemplate;
  brandColor: string;
  tenantId: string;
}

const state = reactive<ThemeState>({
  template: 'TAG_WORKSHOP',
  brandColor: '',
  tenantId: ''
});

export function useTheme() {
  const rootStyle = computed<Record<string, string>>(() => themeRootStyle(state.template, state.brandColor));
  const syncNavigationTheme = () => {
    if (!state.tenantId) {
      const tenantId = getUser()?.tenantId || '';
      if (tenantId) {
        restoreTheme(tenantId);
        return;
      }
    }
    applyTheme(state.template, state.brandColor, state.tenantId);
  };
  onShow(syncNavigationTheme);
  onReady(syncNavigationTheme);
  return { theme: state, rootStyle };
}

export function applyTheme(template?: string | null, brandColor?: string, tenantId = '') {
  const option = templateOption(template);
  state.template = option.value;
  state.brandColor = brandColor || '';
  state.tenantId = tenantId;
  if (tenantId) {
    uni.setStorageSync(`fawrs.mobile.theme.${tenantId}`, {
      template: state.template,
      brandColor: state.brandColor
    });
  }
  uni.setNavigationBarColor({
    frontColor: option.navigationBarFrontColor,
    backgroundColor: option.navigationBarBackgroundColor,
    fail: () => {}
  });
  uni.setTabBarStyle({
    color: '#909399',
    selectedColor: option.tabSelectedColor,
    backgroundColor: option.tabBackgroundColor,
    borderStyle: option.value === 'NIGHT_FULFILLMENT' ? 'black' : 'white',
    fail: () => {}
  });
}

export function restoreTheme(tenantId: string) {
  if (!tenantId) return;
  const cached = uni.getStorageSync(`fawrs.mobile.theme.${tenantId}`) as
    { template?: string; brandColor?: string } | '';
  if (cached) {
    applyTheme(cached.template, cached.brandColor, tenantId);
  }
}

export function clearTheme() {
  state.template = 'TAG_WORKSHOP';
  state.brandColor = '';
  state.tenantId = '';
  applyTheme();
}
