import { describe, expect, it } from 'vitest';
import { configDisplayName, configGroup } from './platformConfigUtils';

describe('platformConfigUtils', () => {
  it('groups raw platform keys by operator task', () => {
    expect(configGroup('notify.sms.tplcode.arrears')).toBe('notify');
    expect(configGroup('billing.notify.template.sms')).toBe('notify');
    expect(configGroup('billing.default.price_per_item')).toBe('billing');
    expect(configGroup('qrcode.claim.ticket_hours')).toBe('claim');
    expect(configGroup('unknown.setting')).toBe('other');
  });

  it('turns notification template keys into readable names', () => {
    expect(configDisplayName('notify.sms.tplcode.arrears')).toBe('短信模板编码 · 欠费提醒');
    expect(configDisplayName('notify.mp.tplid.low_balance')).toBe('公众号模板 ID · 余额不足');
    expect(configDisplayName('notify.tpl.risk_alert')).toBe('通知文案 · 售后风控');
  });
});
