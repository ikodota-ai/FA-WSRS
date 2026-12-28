import { describe, expect, it } from 'vitest';
import { buildAfterSaleQuery, cycleStatusText, rewardText } from './afterSaleUtils';

describe('afterSaleUtils', () => {
  it('removes empty query parameters', () => {
    expect(buildAfterSaleQuery({ returnNo: 'R1', codeValue: '', staffId: null, storeId: undefined }))
      .toEqual({ returnNo: 'R1' });
  });

  it('formats reward and cycle states', () => {
    expect(rewardText('SUCCESS')).toBe('已付款');
    expect(rewardText('FAILED')).toBe('发放失败');
    expect(cycleStatusText('RETURNED')).toBe('已退货');
    expect(cycleStatusText('REPORTED')).toBe('已上报');
  });
});
