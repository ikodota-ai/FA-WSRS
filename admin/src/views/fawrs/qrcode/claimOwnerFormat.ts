export interface ClaimOwnerEditableDetail {
  code?: { status?: string | null } | null;
  paymentOrders?: unknown[] | null;
}

const CLAIM_OWNER_SOURCE_TEXT: Record<string, string> = {
  SELF: '店员本人',
  STORE_DEFAULT: '店长默认',
  SELECTED: '上报时选择',
  BACKFILL: '历史数据回填',
  MANUAL_FIX: '后台改派'
};

export function claimOwnerSourceText(source?: string | null): string {
  if (!source) return '未指定';
  return CLAIM_OWNER_SOURCE_TEXT[source] || source;
}

export function canEditClaimOwner(detail: ClaimOwnerEditableDetail | null | undefined, permitted: boolean): boolean {
  return !!permitted
    && detail?.code?.status === '1'
    && (detail.paymentOrders?.length || 0) === 0;
}
