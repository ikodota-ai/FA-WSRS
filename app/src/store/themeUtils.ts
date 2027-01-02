export type MobileTemplate = 'TAG_WORKSHOP' | 'NIGHT_FULFILLMENT' | 'SOFT_RETAIL';

export interface TemplateOption {
  value: MobileTemplate;
  label: string;
  description: string;
  navigationBarBackgroundColor: string;
  navigationBarFrontColor: '#000000' | '#ffffff';
  tabBackgroundColor: string;
  tabSelectedColor: string;
}

export const TEMPLATE_OPTIONS: TemplateOption[] = [
  {
    value: 'TAG_WORKSHOP', label: '吊牌工坊',
    description: '冷灰白、墨黑与信号橙，专业克制',
    navigationBarBackgroundColor: '#f3f5f3', navigationBarFrontColor: '#000000',
    tabBackgroundColor: '#fbfcfa', tabSelectedColor: '#ef5a2a'
  },
  {
    value: 'NIGHT_FULFILLMENT', label: '夜间履约舱',
    description: '深墨绿与荧光黄绿，仓库任务更清晰',
    navigationBarBackgroundColor: '#08110e', navigationBarFrontColor: '#ffffff',
    tabBackgroundColor: '#0c1712', tabSelectedColor: '#b9f36a'
  },
  {
    value: 'SOFT_RETAIL', label: '柔光零售',
    description: '蓝紫渐变与大圆角，轻盈亲和',
    navigationBarBackgroundColor: '#f5f7ff', navigationBarFrontColor: '#000000',
    tabBackgroundColor: '#ffffff', tabSelectedColor: '#5b5ce2'
  }
];

export function normalizeTemplate(raw?: string | null): MobileTemplate {
  const value = String(raw || '').trim().toUpperCase();
  return TEMPLATE_OPTIONS.some((item) => item.value === value)
    ? value as MobileTemplate
    : 'TAG_WORKSHOP';
}

export function templateOption(raw?: string | null): TemplateOption {
  const value = normalizeTemplate(raw);
  return TEMPLATE_OPTIONS.find((item) => item.value === value) || TEMPLATE_OPTIONS[0];
}

export function templateClass(raw?: string | null): string {
  return `theme-${normalizeTemplate(raw).toLowerCase().replaceAll('_', '-')}`;
}

export function themeTokens(raw?: string | null): Record<string, string> {
  const template = normalizeTemplate(raw);
  if (template === 'NIGHT_FULFILLMENT') {
    return {
      '--f-bg': '#08110e', '--f-surface': '#101b16', '--f-surface-2': '#17251d',
      '--f-text': '#edf7ef', '--f-text-2': '#b4c4b9', '--f-muted': '#8b9d92',
      '--f-line': '#23352b', '--f-primary': '#b9f36a', '--f-primary-contrast': '#0b1710',
      '--f-accent': '#b9f36a', '--f-hero': '#b9f36a', '--f-hero-text': '#0b1710',
      '--f-hero-muted': '#49614e', '--f-success': '#81e6ad', '--f-warning': '#ffbd70',
      '--f-primary-soft': '#1c2c20', '--f-success-soft': '#173025',
      '--f-warning-soft': '#33291b', '--f-danger-soft': '#35201e',
      '--f-danger': '#ff8f87', '--f-radius': '18rpx', '--f-radius-lg': '28rpx',
      '--f-shadow': '0 10rpx 30rpx rgba(0,0,0,.24)'
    };
  }
  if (template === 'SOFT_RETAIL') {
    return {
      '--f-bg': '#f5f7ff', '--f-surface': '#ffffff', '--f-surface-2': '#eef1fc',
      '--f-text': '#1b2340', '--f-text-2': '#59627f', '--f-muted': '#7b84a3',
      '--f-line': '#e9ecf8', '--f-primary': '#5b5ce2', '--f-primary-contrast': '#ffffff',
      '--f-accent': '#7c6cf0', '--f-hero': 'linear-gradient(135deg,#5d63e8 0%,#8b6cf0 58%,#b18af4 100%)',
      '--f-hero-text': '#ffffff', '--f-hero-muted': 'rgba(255,255,255,.76)',
      '--f-success': '#319b78', '--f-warning': '#b66a24', '--f-danger': '#df5f68',
      '--f-primary-soft': '#eceefe', '--f-success-soft': '#e7f5f0',
      '--f-warning-soft': '#fbf0e4', '--f-danger-soft': '#fbecee',
      '--f-radius': '26rpx', '--f-radius-lg': '36rpx',
      '--f-shadow': '0 12rpx 34rpx rgba(76,84,150,.10)'
    };
  }
  return {
    '--f-bg': '#f3f5f3', '--f-surface': '#fbfcfa', '--f-surface-2': '#e7ebe8',
    '--f-text': '#111b20', '--f-text-2': '#4d5b61', '--f-muted': '#68757a',
    '--f-line': '#dce2df', '--f-primary': '#ef5a2a', '--f-primary-contrast': '#ffffff',
    '--f-accent': '#ef5a2a', '--f-hero': '#12232b', '--f-hero-text': '#f7f8f4',
    '--f-hero-muted': '#aab8ba', '--f-success': '#28765b', '--f-warning': '#b6431d',
    '--f-primary-soft': '#fbe9e3', '--f-success-soft': '#e7f3ec',
    '--f-warning-soft': '#fbf0e3', '--f-danger-soft': '#faeae8',
    '--f-danger': '#cf443c', '--f-radius': '12rpx', '--f-radius-lg': '20rpx',
    '--f-shadow': '0 8rpx 24rpx rgba(17,27,32,.06)'
  };
}

export function themeRootStyle(raw?: string | null, brandColor?: string): Record<string, string> {
  const tokens = themeTokens(raw);
  return {
    ...tokens,
    color: tokens['--f-text'],
    ...(brandColor ? { '--brand-color': brandColor } : {})
  };
}
