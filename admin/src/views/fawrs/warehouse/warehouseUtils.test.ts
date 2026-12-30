import { describe, expect, it } from 'vitest';
import { warehouseChannelLabel, warehouseMerchantLabel } from './warehouseUtils';

describe('warehouseUtils', () => {
  it('labels business channels', () => {
    expect(warehouseChannelLabel('WAREHOUSE')).toBe('仓库发货');
    expect(warehouseChannelLabel('MALL')).toBe('商城销售');
    expect(warehouseChannelLabel('STORE')).toBe('门店销售');
  });

  it('uses enterprise direct for warehouse orders without a merchant', () => {
    expect(warehouseMerchantLabel({ businessChannel: 'WAREHOUSE', merchantId: null })).toBe('企业直营');
    expect(warehouseMerchantLabel({ merchantId: 20, merchantName: '商家A' })).toBe('商家A');
  });
});
