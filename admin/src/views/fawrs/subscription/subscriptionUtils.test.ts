import { describe, expect, it } from 'vitest';
import {
  billingModeLabel,
  buildTenantRenewCommand,
  getSubscriptionViewState,
  renewActionLabel,
  resolveOpeningPackageId,
  subscriptionCopy,
  validateTenantOpening,
  type SubscriptionLike
} from './subscriptionUtils';

const NOW = new Date('2026-12-31T12:00:00').getTime();

function subscription(overrides: Partial<SubscriptionLike> = {}): SubscriptionLike {
  return {
    billingMode: 'PERIOD',
    status: '0',
    disabledReason: null,
    expireTime: '2027-01-31 12:00:00',
    trialEndTime: null,
    ...overrides
  };
}

describe('subscription state', () => {
  it('distinguishes trial, active and expiring service periods', () => {
    expect(
      getSubscriptionViewState(
        subscription({
          expireTime: '2027-01-10 12:00:00',
          trialEndTime: '2027-01-10 12:00:00'
        }),
        NOW
      )
    ).toBe('TRIAL');
    expect(getSubscriptionViewState(subscription({ expireTime: '2027-06-30 12:00:00' }), NOW)).toBe('ACTIVE');
    expect(getSubscriptionViewState(subscription({ expireTime: '2027-01-03 12:00:00' }), NOW)).toBe('EXPIRING');
  });

  it('allows renewal-only mode during grace and marks later expiry', () => {
    const grace = getSubscriptionViewState(subscription({ expireTime: '2026-12-30 12:00:00' }), NOW, 7);
    expect(grace).toBe('GRACE');
    expect(subscriptionCopy(grace).renewalOnly).toBe(true);
    expect(subscriptionCopy(grace).message).toContain('宽限期');

    const expired = getSubscriptionViewState(subscription({ expireTime: '2026-12-20 12:00:00' }), NOW, 7);
    expect(expired).toBe('EXPIRED');
    expect(subscriptionCopy(expired).renewalOnly).toBe(false);

    const configuredGrace = getSubscriptionViewState(subscription({ expireTime: '2026-12-20 12:00:00' }), NOW, 15);
    expect(configuredGrace).toBe('GRACE');
  });

  it('distinguishes manual and expired automatic suspension', () => {
    expect(getSubscriptionViewState(subscription({ status: '1', disabledReason: 'MANUAL' }), NOW)).toBe('MANUAL');
    expect(subscriptionCopy('MANUAL').message).toContain('人工停用');
    expect(getSubscriptionViewState(subscription({ status: '1', disabledReason: 'EXPIRED' }), NOW)).toBe('EXPIRED_DISABLED');
  });

  it('labels all billing modes', () => {
    expect(billingModeLabel('ITEM')).toBe('按件计费');
    expect(billingModeLabel('PERIOD')).toBe('包年/包月');
    expect(billingModeLabel('NONE')).toBe('不计件');
  });
});

describe('tenant opening validation', () => {
  it('selects the standard package by default without discarding an explicit selection', () => {
    const packages = [{ packageId: 900002 }, { packageId: 900001 }];
    expect(resolveOpeningPackageId(packages, '')).toBe(900001);
    expect(resolveOpeningPackageId(packages, 900002)).toBe(900002);
    expect(resolveOpeningPackageId([{ packageId: 1001 }], null)).toBe(1001);
    expect(resolveOpeningPackageId([])).toBeUndefined();
  });

  it('requires a trial or fixed expiry for PERIOD opening', () => {
    expect(validateTenantOpening({ billingMode: 'PERIOD', trialDays: 0, expireTime: '' })).toContain('试用天数');
    expect(validateTenantOpening({ billingMode: 'PERIOD', trialDays: 15, expireTime: '' })).toBeNull();
    expect(validateTenantOpening({ billingMode: 'PERIOD', trialDays: 0, expireTime: '2027-12-31 00:00:00' })).toBeNull();
  });

  it('validates trial range and account quota', () => {
    expect(validateTenantOpening({ billingMode: 'PERIOD', trialDays: 3651 })).toContain('0~3650');
    expect(validateTenantOpening({ billingMode: 'ITEM', accountCount: -2 })).toContain('-1');
    expect(validateTenantOpening({ billingMode: 'ITEM', accountCount: -1 })).toBeNull();
    expect(validateTenantOpening({ billingMode: 'NONE', trialDays: 0, expireTime: '' })).toBeNull();
  });

  it('validates the optional enterprise number used by the admin account suffix', () => {
    expect(validateTenantOpening({ billingMode: 'ITEM', tenantId: 'csc-a' })).toBeNull();
    expect(validateTenantOpening({ billingMode: 'ITEM', tenantId: 'bad id' })).toContain('企业编号');
    expect(validateTenantOpening({ billingMode: 'ITEM', tenantId: '000000' })).toContain('企业编号');
    expect(validateTenantOpening({ billingMode: 'ITEM', tenantId: 'a' })).toContain('2~20');
  });

  it('validates the admin prefix against the real enterprise suffix length', () => {
    expect(validateTenantOpening({ billingMode: 'ITEM', tenantId: 'csc', username: 'boss' })).toBeNull();
    expect(validateTenantOpening({ billingMode: 'ITEM', tenantId: 'csc', username: 'bad prefix' })).toContain('账号前缀');
    expect(validateTenantOpening({ billingMode: 'ITEM', tenantId: 'csc', username: 'x'.repeat(27) })).toContain('账号前缀');
  });
});

describe('tenant renewal command', () => {
  it('shows the renewal and billing-mode entry for every billing mode', () => {
    expect(renewActionLabel('ITEM')).toBe('续费 / 改方式');
    expect(renewActionLabel('PERIOD')).toBe('服务续费');
    expect(renewActionLabel('NONE')).toBe('改计费方式');
  });

  const form = {
    billingMode: 'PERIOD',
    termMode: 'keep' as const,
    months: 12,
    newExpireTime: '',
    amountYuan: 300,
    payChannel: 'OFFLINE_BANK',
    remark: '商务调整',
    restoreManual: false
  };

  it('includes the new billing mode and can preserve the current expiry', () => {
    expect(buildTenantRenewCommand(form)).toEqual({
      billingMode: 'PERIOD',
      adjustExpiry: false,
      months: 0,
      newExpireTime: undefined,
      amountFen: 30000,
      payChannel: 'OFFLINE_BANK',
      remark: '商务调整',
      restoreStatus: true,
      restoreManual: false
    });
  });

  it('sends months or a fixed expiry only for the selected term mode', () => {
    expect(buildTenantRenewCommand({ ...form, termMode: 'months', months: 3 })).toMatchObject({
      billingMode: 'PERIOD',
      adjustExpiry: true,
      months: 3,
      newExpireTime: undefined
    });
    expect(buildTenantRenewCommand({ ...form, termMode: 'fixed', newExpireTime: '2027-12-31 00:00:00' })).toMatchObject({
      billingMode: 'PERIOD',
      adjustExpiry: true,
      months: 0,
      newExpireTime: '2027-12-31 00:00:00'
    });
  });
});
