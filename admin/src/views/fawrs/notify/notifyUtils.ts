const PRINCIPAL_LABELS: Record<string, string> = {
  SYS_USER: '系统账号',
  SALESPERSON: '店员',
  STORE: '门店',
  MERCHANT: '商家'
};

const CHANNEL_LABELS: Record<string, string> = {
  IN_APP: '站内',
  WECOM: '企微应用',
  WECOM_BOT: '企微群',
  WECHAT_MP: '公众号',
  SMS: '短信',
  MP_SUBSCRIBE: '小程序订阅'
};

const SCENE_LABELS: Record<string, string> = {
  manual: '手动通知',
  risk_alert: '售后风控',
  low_balance: '余额不足',
  recharge_success: '充值成功',
  arrears: '欠费提醒',
  after_sale: '售后退货',
  commission: '佣金结算',
  warehouse: '仓库作业'
};

export function principalTypeLabel(type?: string): string {
  return PRINCIPAL_LABELS[type || ''] || type || '外部联系人';
}

export function channelLabel(channel?: string): string {
  return CHANNEL_LABELS[channel || ''] || channel || '-';
}

export function sceneLabel(scene?: string): string {
  return SCENE_LABELS[scene || ''] || scene || '-';
}

export function safeInternalLink(link?: string | null): string {
  const value = (link || '').trim();
  if (!value || /[\\\u0000-\u001f\u007f]/.test(value) || /^[a-z][a-z0-9+.-]*:/i.test(value)) {
    return '';
  }
  const rooted = value.startsWith('/') ? value : `/${value}`;
  return rooted.startsWith('//') ? '' : rooted;
}

export function unreadBadge(count: number): string {
  if (!count || count <= 0) return '';
  return count > 99 ? '99+' : String(count);
}
