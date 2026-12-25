import { describe, expect, it } from 'vitest';
import { canEditClaimOwner, claimOwnerSourceText } from './claimOwnerFormat';

describe('claimOwnerSourceText', () => {
  it.each([
    ['SELF', '店员本人'],
    ['STORE_DEFAULT', '店长默认'],
    ['SELECTED', '上报时选择'],
    ['BACKFILL', '历史数据回填'],
    ['MANUAL_FIX', '后台改派'],
    [null, '未指定']
  ])('maps %s to readable text', (source, expected) => {
    expect(claimOwnerSourceText(source)).toBe(expected);
  });
});

describe('canEditClaimOwner', () => {
  it('allows an authorized user to correct a reported code without payment orders', () => {
    expect(canEditClaimOwner({ paymentOrders: [], code: { status: '1' } }, true)).toBe(true);
  });

  it('blocks correction once any payment order exists', () => {
    expect(canEditClaimOwner({ paymentOrders: [{ id: 1 }], code: { status: '1' } }, true)).toBe(false);
  });

  it('blocks claimed and unreported codes', () => {
    expect(canEditClaimOwner({ paymentOrders: [], code: { status: '2' } }, true)).toBe(false);
    expect(canEditClaimOwner({ paymentOrders: [], code: { status: '0' } }, true)).toBe(false);
  });

  it('blocks users without correction permission', () => {
    expect(canEditClaimOwner({ paymentOrders: [], code: { status: '1' } }, false)).toBe(false);
  });
});
