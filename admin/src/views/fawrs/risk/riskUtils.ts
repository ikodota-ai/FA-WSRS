export function buildRiskQuery<T extends Record<string, any>>(form: T): Record<string, any> {
  return Object.entries(form).reduce<Record<string, any>>((query, [key, value]) => {
    if (value !== '' && value !== null && value !== undefined) {
      query[key] = value;
    }
    return query;
  }, {});
}

const TYPE_LABELS: Record<string, string> = {
  CODE: '溯源码',
  STAFF: '店员',
  STORE: '门店'
};

const STATUS_LABELS: Record<string, string> = {
  OPEN: '待处理',
  RELEASED: '已解除'
};

const ACTION_LABELS: Record<string, string> = {
  NOTIFY: '通知负责人',
  FREEZE_CODE_CLAIM: '暂停该码领奖',
  FREEZE_STAFF_COMMISSION: '冻结店员佣金',
  BLOCK_NEW_CLAIMS: '拦截新周期领奖'
};

const CHANNEL_LABELS: Record<string, string> = {
  IN_APP: '站内预警',
  WECOM: '企业微信',
  WECHAT_MP: '微信公众号',
  SMS: '短信'
};

export function riskTypeText(type?: string | null): string {
  return TYPE_LABELS[type || ''] || type || '未知';
}

export function riskStatusText(status?: string | null): string {
  return STATUS_LABELS[status || ''] || status || '未知';
}

export function riskActionText(actions?: string | null): string {
  const selected = splitCsv(actions);
  if (!selected.length) {
    return '仅记录风险事件';
  }
  return selected.map((action) => ACTION_LABELS[action] || action).join('、');
}

export function riskChannelText(channel?: string | null): string {
  return CHANNEL_LABELS[channel || ''] || channel || '未知';
}

export function validateRiskConfig(config: Record<string, any>): string | null {
  const dimensions = [
    { key: 'code', label: '码风险' },
    { key: 'staff', label: '店员风险' },
    { key: 'store', label: '门店' }
  ];
  for (const dimension of dimensions) {
    const threshold = config[`${dimension.key}Threshold`];
    if (threshold !== undefined && (!Number.isInteger(threshold) || threshold < 1 || threshold > 100)) {
      return `${dimension.label}阈值必须在 1–100 之间`;
    }
    const windowDays = config[`${dimension.key}WindowDays`];
    if (windowDays !== undefined && (!Number.isInteger(windowDays) || windowDays < 0 || windowDays > 365)) {
      return `${dimension.label}统计窗口必须在 0–365 天之间`;
    }
  }
  if (
    config.smsEscalationMinutes !== undefined &&
    (!Number.isInteger(config.smsEscalationMinutes) || config.smsEscalationMinutes < 0 || config.smsEscalationMinutes > 1440)
  ) {
    return '短信升级时间必须在 0–1440 分钟之间';
  }
  if (
    config.handleTokenHours !== undefined &&
    (!Number.isInteger(config.handleTokenHours) || config.handleTokenHours < 1 || config.handleTokenHours > 168)
  ) {
    return '手机链接有效时长必须在 1–168 小时之间';
  }
  if (config.notifyChannels !== undefined && !splitCsv(config.notifyChannels).includes('IN_APP')) {
    return '站内预警为必选通知通道';
  }
  return null;
}

export function splitCsv(value?: string | null): string[] {
  return (value || '')
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean);
}
