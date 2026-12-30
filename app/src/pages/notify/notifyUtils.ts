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

const TAB_PAGES = new Set(['/pages/index/index', '/pages/sale/list', '/pages/my/index']);

export function sceneText(scene?: string): string {
  return SCENE_LABELS[scene || ''] || scene || '通知';
}

export function safePageUrl(link?: string): string {
  const value = (link || '').trim();
  if (!value.startsWith('/pages/') || value.startsWith('//') || /[\\\u0000-\u001f]/.test(value)) {
    return '';
  }
  return value;
}

export function openPage(url: string) {
  if (TAB_PAGES.has(url.split('?')[0])) {
    uni.switchTab({ url: url.split('?')[0] });
  } else {
    uni.navigateTo({ url });
  }
}
