const COMMISSION_STATUS: Record<string, string> = {
  PENDING: '待结算',
  AVAILABLE: '可付款',
  FROZEN: '风控冻结',
  PAYING: '付款处理中',
  PAID: '已付款',
  CANCELLED: '已取消'
};

const PAYOUT_STATUS: Record<string, string> = {
  CREATED: '待发送',
  PROCESSING: '处理中',
  UNKNOWN: '结果未知',
  SUCCESS: '成功',
  FAILED: '失败'
};

const RECOVERY_STATUS: Record<string, string> = {
  OPEN: '待追回',
  PARTIAL: '部分追回',
  SETTLED: '已结清'
};

const CHANNEL_LABELS: Record<string, string> = {
  WX_TRANSFER: '微信商家转账',
  OFFLINE_WECHAT: '线下微信',
  OFFLINE_ALIPAY: '线下支付宝',
  OFFLINE_BANK: '线下银行',
  OFFLINE_CASH: '线下现金'
};

export function fenToYuan(fen?: number | null): string {
  return ((fen || 0) / 100).toFixed(2);
}

export function yuanToFen(value?: string | number | null): number | null {
  const text = String(value ?? '').trim();
  if (!/^\d+(\.\d{1,2})?$/.test(text)) return null;
  const [yuan, decimal = ''] = text.split('.');
  const fen = Number(yuan) * 100 + Number(decimal.padEnd(2, '0'));
  return Number.isSafeInteger(fen) ? fen : null;
}

export function commissionStatusText(status?: string | null): string {
  return COMMISSION_STATUS[status || ''] || status || '未知';
}

export function payoutStatusText(status?: string | null): string {
  return PAYOUT_STATUS[status || ''] || status || '未知';
}

export function recoveryStatusText(status?: string | null): string {
  return RECOVERY_STATUS[status || ''] || status || '未知';
}

export function channelText(channel?: string | null): string {
  return CHANNEL_LABELS[channel || ''] || channel || '未知';
}

export function splitCsv(value?: string | null): string[] {
  return (value || '').split(',').map((item) => item.trim()).filter(Boolean);
}

export function buildCommissionQuery<T extends Record<string, any>>(form: T): Record<string, any> {
  return Object.entries(form).reduce<Record<string, any>>((query, [key, value]) => {
    if (value !== '' && value !== null && value !== undefined) query[key] = value;
    return query;
  }, {});
}

export function validateCommissionConfig(config: Record<string, any>): string | null {
  const rate = Number(config.rate);
  if (!Number.isFinite(rate) || rate < 0 || rate > 100 || !/^\d+(\.\d{1,2})?$/.test(String(config.rate))) {
    return '佣金比例必须在 0～100 之间，且最多两位小数';
  }
  const days = Number(config.settleDays);
  if (!Number.isInteger(days) || days < 0 || days > 90) {
    return '账期天数必须在 0～90 之间';
  }
  const channels = Array.isArray(config.channels) ? config.channels : splitCsv(config.channels);
  if (channels.includes('WX_TRANSFER') && !String(config.wxSceneId || '').trim()) {
    return '启用微信商家转账时必须填写独立转账场景 ID';
  }
  return null;
}
