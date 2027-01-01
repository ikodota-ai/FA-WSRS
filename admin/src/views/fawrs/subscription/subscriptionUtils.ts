export type BillingMode = 'ITEM' | 'PERIOD' | 'NONE';

export interface SubscriptionLike {
  billingMode?: string | null;
  status?: string | null;
  disabledReason?: string | null;
  expireTime?: string | null;
  trialEndTime?: string | null;
}

export type SubscriptionViewState = 'TRIAL' | 'ACTIVE' | 'EXPIRING' | 'GRACE' | 'EXPIRED' | 'EXPIRED_DISABLED' | 'MANUAL' | 'DISABLED';

export interface SubscriptionCopy {
  title: string;
  message: string;
  type: 'success' | 'warning' | 'danger' | 'info';
  renewalOnly: boolean;
}

const DAY_MS = 24 * 60 * 60 * 1000;

export function billingModeLabel(mode?: string | null): string {
  const labels: Record<string, string> = {
    ITEM: '按件计费',
    PERIOD: '包年/包月',
    NONE: '不计件'
  };
  return labels[mode || 'ITEM'] || mode || '按件计费';
}

export function parseServerDate(value?: string | null): number | null {
  if (!value) return null;
  const normalized = value.includes('T') ? value : value.replace(' ', 'T');
  const time = new Date(normalized).getTime();
  return Number.isNaN(time) ? null : time;
}

export function subscriptionDaysLeft(expireTime?: string | null, now = Date.now()): number | null {
  const expiry = parseServerDate(expireTime);
  return expiry === null ? null : Math.ceil((expiry - now) / DAY_MS);
}

export function getSubscriptionViewState(subscription: SubscriptionLike, now = Date.now(), graceDays = 7): SubscriptionViewState {
  if (subscription.status === '1') {
    if (subscription.disabledReason === 'MANUAL') return 'MANUAL';
    if (subscription.disabledReason === 'EXPIRED') return 'EXPIRED_DISABLED';
    return 'DISABLED';
  }
  const expiry = parseServerDate(subscription.expireTime);
  if (expiry === null) return 'ACTIVE';
  if (now > expiry) {
    return graceDays > 0 && now <= expiry + graceDays * DAY_MS ? 'GRACE' : 'EXPIRED';
  }
  const trialEnd = parseServerDate(subscription.trialEndTime);
  if (trialEnd !== null && now <= trialEnd) return 'TRIAL';
  return expiry - now <= 7 * DAY_MS ? 'EXPIRING' : 'ACTIVE';
}

export function subscriptionCopy(state: SubscriptionViewState): SubscriptionCopy {
  const copies: Record<SubscriptionViewState, SubscriptionCopy> = {
    TRIAL: { title: '试用中', message: '当前处于试用期，到期后请及时续费。', type: 'success', renewalOnly: false },
    ACTIVE: { title: '服务正常', message: '企业服务在有效期内。', type: 'success', renewalOnly: false },
    EXPIRING: { title: '即将到期', message: '企业服务将在 7 天内到期，请及时续费。', type: 'warning', renewalOnly: false },
    GRACE: {
      title: '续费宽限期',
      message: '服务已到期，当前处于续费宽限期。后台仅可访问订阅与续费功能，门店和仓库作业已暂停。',
      type: 'danger',
      renewalOnly: true
    },
    EXPIRED: { title: '已过期', message: '服务已超过续费宽限期，请联系平台续费。', type: 'danger', renewalOnly: false },
    EXPIRED_DISABLED: { title: '到期停用', message: '企业因服务到期已停用，完成续费后可由平台恢复。', type: 'danger', renewalOnly: false },
    MANUAL: { title: '人工停用', message: '企业已被平台人工停用，续费不会自动恢复，需平台明确启用。', type: 'danger', renewalOnly: false },
    DISABLED: { title: '已停用', message: '企业当前已停用，请联系平台处理。', type: 'info', renewalOnly: false }
  };
  return copies[state];
}

export function validateTenantOpening(form: {
  tenantId?: string | number | null;
  username?: string | null;
  billingMode?: string | null;
  trialDays?: number | string | null;
  expireTime?: string | null;
  accountCount?: number | string | null;
}): string | null {
  const tenantId = String(form.tenantId ?? '').trim();
  if (tenantId === '000000') {
    return '企业编号 000000 为平台保留编号，请更换';
  }
  if (tenantId && (tenantId.length < 2 || tenantId.length > 20)) {
    return '企业编号长度须为 2~20 位';
  }
  if (tenantId && !/^[A-Za-z0-9_-]+$/.test(tenantId)) {
    return '企业编号仅支持字母、数字、下划线和短横线';
  }
  const username = String(form.username ?? '').trim();
  if (username && (username.includes('@') || /\s/.test(username))) {
    return '管理员账号前缀不能包含 @ 或空格';
  }
  if (username && username.length + (tenantId || '000000').length + 1 > 30) {
    return '管理员账号前缀过长，完整账号（含 @企业编号）不能超过 30 个字符';
  }
  const accountCount = Number(form.accountCount ?? -1);
  if (!Number.isFinite(accountCount) || accountCount < -1) {
    return '用户数量必须大于等于 -1（-1 表示不限）';
  }
  const trialDays = Number(form.trialDays ?? 15);
  if (!Number.isFinite(trialDays) || trialDays < 0 || trialDays > 3650) {
    return '试用天数须在 0~3650 之间';
  }
  if ((form.billingMode || 'ITEM') === 'PERIOD' && !form.expireTime && trialDays <= 0) {
    return '包年/包月企业请填写试用天数或选择固定服务到期时间';
  }
  return null;
}

export function resolveOpeningPackageId(
  packages: Array<{ packageId: string | number }>,
  selected?: string | number | null
): string | number | undefined {
  if (selected !== undefined && selected !== null && selected !== '') return selected;
  const preferred = packages.find((item) => String(item.packageId) === '900001');
  return preferred?.packageId ?? packages[0]?.packageId;
}

export function renewActionLabel(mode?: string | null): string {
  if (mode === 'ITEM') return '续费 / 改方式';
  if (mode === 'NONE') return '改计费方式';
  return '服务续费';
}

export function fenToYuan(amountFen?: number | null): string {
  return ((amountFen || 0) / 100).toFixed(2);
}

export function yuanToFen(amountYuan?: number | string | null): number {
  return Math.round(Number(amountYuan || 0) * 100);
}

export type RenewTermMode = 'keep' | 'months' | 'fixed';

export function buildTenantRenewCommand(form: {
  billingMode: string;
  termMode: RenewTermMode;
  months: number;
  newExpireTime?: string;
  amountYuan?: number;
  payChannel: string;
  remark?: string;
  restoreManual?: boolean;
}) {
  return {
    billingMode: form.billingMode,
    adjustExpiry: form.termMode !== 'keep',
    months: form.termMode === 'months' ? form.months : 0,
    newExpireTime: form.termMode === 'fixed' ? form.newExpireTime : undefined,
    amountFen: yuanToFen(form.amountYuan),
    payChannel: form.payChannel,
    remark: form.remark,
    restoreStatus: true,
    restoreManual: form.restoreManual
  };
}
