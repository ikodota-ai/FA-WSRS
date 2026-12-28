export function buildAfterSaleQuery<T extends Record<string, any>>(form: T): Record<string, any> {
  return Object.entries(form).reduce<Record<string, any>>((query, [key, value]) => {
    if (value !== '' && value !== null && value !== undefined) {
      query[key] = value;
    }
    return query;
  }, {});
}

export function rewardText(outcome?: string | null): string {
  const labels: Record<string, string> = {
    NONE: '无奖励',
    FAILED: '发放失败',
    SUCCESS: '已付款'
  };
  return labels[outcome || ''] || '-';
}

export function cycleStatusText(status?: string | null): string {
  const labels: Record<string, string> = {
    REPORTED: '已上报',
    CLAIMED: '已领取',
    RETURNED: '已退货'
  };
  return labels[status || ''] || status || '-';
}
