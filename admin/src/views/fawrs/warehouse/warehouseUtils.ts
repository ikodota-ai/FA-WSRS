export type BusinessChannel = 'STORE' | 'WAREHOUSE' | 'MALL' | string;

export function warehouseChannelLabel(channel?: BusinessChannel): string {
  if (channel === 'WAREHOUSE') return '仓库发货';
  if (channel === 'MALL') return '商城销售';
  if (channel === 'STORE') return '门店销售';
  return channel || '-';
}

export function warehouseMerchantLabel(row?: {
  businessChannel?: BusinessChannel;
  merchantId?: number | null;
  merchantName?: string | null;
}): string {
  if (!row) return '-';
  if (row.merchantName) return row.merchantName;
  if (row.businessChannel === 'WAREHOUSE' && row.merchantId == null) return '企业直营';
  return row.merchantId == null ? '-' : String(row.merchantId);
}
