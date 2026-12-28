import { describe, expect, it } from 'vitest';
import {
  buildCommissionQuery,
  commissionStatusText,
  fenToYuan,
  payoutStatusText,
  validateCommissionConfig,
  yuanToFen
} from './commissionUtils';

describe('commissionUtils', () => {
  it('converts amounts without floating point drift', () => {
    expect(fenToYuan(995)).toBe('9.95');
    expect(fenToYuan(null)).toBe('0.00');
    expect(yuanToFen('1.01')).toBe(101);
    expect(yuanToFen('199')).toBe(19900);
    expect(yuanToFen('0.001')).toBeNull();
    expect(yuanToFen('abc')).toBeNull();
  });

  it('formats commission and payout states for operations', () => {
    expect(commissionStatusText('PENDING')).toBe('待结算');
    expect(commissionStatusText('AVAILABLE')).toBe('可付款');
    expect(commissionStatusText('FROZEN')).toBe('风控冻结');
    expect(commissionStatusText('PAYING')).toBe('付款处理中');
    expect(commissionStatusText('PAID')).toBe('已付款');
    expect(commissionStatusText('CANCELLED')).toBe('已取消');
    expect(payoutStatusText('UNKNOWN')).toBe('结果未知');
  });

  it('validates rate, settlement days and independent transfer scene', () => {
    expect(validateCommissionConfig({ rate: 100.001, settleDays: 7, channels: 'OFFLINE_WECHAT' })).toBe(
      '佣金比例必须在 0～100 之间，且最多两位小数'
    );
    expect(validateCommissionConfig({ rate: 5, settleDays: 91, channels: 'OFFLINE_WECHAT' })).toBe(
      '账期天数必须在 0～90 之间'
    );
    expect(validateCommissionConfig({ rate: 5, settleDays: 7, channels: 'WX_TRANSFER' })).toBe(
      '启用微信商家转账时必须填写独立转账场景 ID'
    );
    expect(
      validateCommissionConfig({ rate: 5, settleDays: 7, channels: 'WX_TRANSFER', wxSceneId: 'staff-scene' })
    ).toBeNull();
  });

  it('omits empty filters', () => {
    expect(buildCommissionQuery({ status: '', keyword: null, staffId: 55, pageNum: 1 })).toEqual({
      staffId: 55,
      pageNum: 1
    });
  });
});
