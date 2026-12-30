const STATUS_LABELS: Record<string, string> = {
  PENDING: '溯源商品待发货',
  PARTIAL_SHIPPED: '溯源商品部分发货',
  SHIPPED: '溯源商品已发完',
  CLOSED: '未发余量已关闭',
  CANCELLED: '未发货已取消'
};

export function mallStatusLabel(status?: string): string {
  return STATUS_LABELS[status || ''] || status || '-';
}

export function mallStatusTagType(status?: string): 'success' | 'warning' | 'info' | 'danger' | 'primary' {
  if (status === 'SHIPPED') return 'success';
  if (status === 'PARTIAL_SHIPPED') return 'warning';
  if (status === 'CANCELLED') return 'danger';
  if (status === 'CLOSED') return 'info';
  return 'primary';
}
