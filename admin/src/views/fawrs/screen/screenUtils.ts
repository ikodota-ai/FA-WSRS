import type { ScreenChannel, ScreenDirection, ScreenEvent, ScreenSourceAgg } from '@/api/fawrs/screen';

export const CHANNEL_OPTIONS: { value: ScreenChannel; label: string }[] = [
  { value: 'ALL', label: '全部来源' },
  { value: 'STORE', label: '门店上报' },
  { value: 'WAREHOUSE', label: '仓库发货' },
  { value: 'MALL', label: '商城履约' }
];

const CHANNEL_LABELS: Record<string, string> = {
  ALL: '全部来源',
  STORE: '门店销售',
  WAREHOUSE: '企业仓库',
  MALL: '商城履约'
};

const EVENT_LABELS: Record<string, string> = {
  STORE_REPORT: '门店销售',
  WAREHOUSE_REPORT: '仓库发货',
  MALL_REPORT: '商城上报',
  STORE_RETURN: '门店退货',
  WAREHOUSE_RETURN: '仓库退货',
  MALL_RETURN: '商城退货',
  MALL_IMPORT: '商城导入'
};

export const EVENT_COLORS: Record<string, string> = {
  STORE_REPORT: '#87E8D0',
  STORE_RETURN: '#C4A7E7',
  WAREHOUSE_REPORT: '#E8C468',
  WAREHOUSE_RETURN: '#C4A7E7',
  MALL_REPORT: '#FF7B72',
  MALL_RETURN: '#C4A7E7',
  MALL_IMPORT: '#6EA8FE'
};

const PROVINCE_FULL_NAMES: Record<string, string> = {
  北京: '北京市',
  天津: '天津市',
  河北: '河北省',
  山西: '山西省',
  内蒙古: '内蒙古自治区',
  辽宁: '辽宁省',
  吉林: '吉林省',
  黑龙江: '黑龙江省',
  上海: '上海市',
  江苏: '江苏省',
  浙江: '浙江省',
  安徽: '安徽省',
  福建: '福建省',
  江西: '江西省',
  山东: '山东省',
  河南: '河南省',
  湖北: '湖北省',
  湖南: '湖南省',
  广东: '广东省',
  广西: '广西壮族自治区',
  海南: '海南省',
  重庆: '重庆市',
  四川: '四川省',
  贵州: '贵州省',
  云南: '云南省',
  西藏: '西藏自治区',
  陕西: '陕西省',
  甘肃: '甘肃省',
  青海: '青海省',
  宁夏: '宁夏回族自治区',
  新疆: '新疆维吾尔自治区',
  台湾: '台湾省',
  香港: '香港特别行政区',
  澳门: '澳门特别行政区'
};

export function channelLabel(channel?: string): string {
  return CHANNEL_LABELS[channel || ''] || channel || '未知来源';
}

export function eventTypeLabel(eventType?: string): string {
  return EVENT_LABELS[eventType || ''] || eventType || '业务事件';
}

export function filterEvents(events: ScreenEvent[], direction: ScreenDirection): ScreenEvent[] {
  if (direction === 'ALL') {
    return [...events];
  }
  return events.filter((event) => event.direction === direction);
}

export function formatEventQty(qty: number, direction: ScreenEvent['direction']): string {
  const value = Number(qty || 0);
  if (direction === 'RETURN') {
    return String(value > 0 ? -value : value);
  }
  return direction === 'SALE' ? `+${value}` : String(value);
}

export function sourceSharePercents(items: ScreenSourceAgg[]): Record<string, number> {
  const positive = items.map((item) => Math.max(0, Number(item.netQty) || 0));
  const total = positive.reduce((sum, value) => sum + value, 0);
  return Object.fromEntries(
    items.map((item, index) => [item.channel, total <= 0 ? 0 : Math.round((positive[index] / total) * 1000) / 10])
  );
}

export function stageScale(width: number, height: number): number {
  return Math.min(width / 1920, height / 1080);
}

export function chartPixelRatio(devicePixelRatio: number, scale: number): number {
  return Math.min(2, Math.max(devicePixelRatio || 1, scale));
}

export function formatAmount(value?: string | number | null): string {
  const number = Number(value || 0);
  return Number.isFinite(number) ? number.toFixed(2) : '0.00';
}

export function mapProvinceName(value?: string | null): string {
  const raw = (value || '').trim();
  const shortName = raw.replace(/(壮族自治区|回族自治区|维吾尔自治区|自治区|特别行政区|省|市)$/, '');
  return PROVINCE_FULL_NAMES[shortName] || raw;
}
