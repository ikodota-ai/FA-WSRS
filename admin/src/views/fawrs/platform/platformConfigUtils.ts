export type PlatformConfigGroup = 'notify' | 'billing' | 'claim' | 'other';

export const PLATFORM_CONFIG_GROUPS: Array<{ value: PlatformConfigGroup; label: string }> = [
  { value: 'notify', label: '通知模板' },
  { value: 'billing', label: '计费默认值' },
  { value: 'claim', label: '领奖与安全' },
  { value: 'other', label: '其他参数' }
];

const SCENE_NAMES: Record<string, string> = {
  low_balance: '余额不足',
  arrears: '欠费提醒',
  recharge_success: '充值成功',
  risk_alert: '售后风控',
  manual: '手动通知'
};

export function configGroup(key?: string): PlatformConfigGroup {
  const value = key || '';
  if (value.startsWith('notify.') || value.startsWith('billing.notify.')) return 'notify';
  if (value.startsWith('billing.')) return 'billing';
  if (value.startsWith('qrcode.claim.')) return 'claim';
  return 'other';
}

export function configDisplayName(key?: string): string {
  const value = key || '';
  const parts = value.split('.');
  const scene = SCENE_NAMES[parts[parts.length - 1]] || parts[parts.length - 1];
  if (value.startsWith('notify.mp.tplid.')) return `公众号模板 ID · ${scene}`;
  if (value.startsWith('notify.sms.tplcode.')) return `短信模板编码 · ${scene}`;
  if (value.startsWith('notify.tpl.')) return `通知文案 · ${scene}`;
  if (value === 'billing.notify.template.sms') return '短信模板编码 · 余额不足（旧版兼容键）';
  if (value === 'billing.default.alert_threshold') return '默认余额提醒阈值';
  if (value === 'billing.default.block_on_overdraft') return '欠费后是否阻断报单';
  if (value === 'billing.default.overdraft_limit') return '默认允许透支数量';
  if (value === 'billing.default.price_per_item') return '默认单件价格';
  if (value === 'billing.threshold.min') return '租户提醒阈值下限';
  if (value === 'billing.threshold.max') return '租户提醒阈值上限';
  if (value === 'qrcode.claim.ticket_hours') return '顾客会话有效小时数';
  if (value === 'qrcode.claim.min_amount_fen') return '单码最低红包金额（分）';
  return value;
}
