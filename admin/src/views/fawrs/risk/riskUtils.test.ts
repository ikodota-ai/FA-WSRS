import { describe, expect, it } from 'vitest';
import { buildRiskQuery, riskActionText, riskChannelText, riskStatusText, riskTypeText, validateRiskConfig } from './riskUtils';

describe('riskUtils', () => {
  it('removes empty alert query parameters', () => {
    expect(
      buildRiskQuery({
        type: 'STAFF',
        status: '',
        keyword: null,
        startDate: undefined,
        endDate: '2026-12-28'
      })
    ).toEqual({ type: 'STAFF', endDate: '2026-12-28' });
  });

  it('formats risk dimensions, states, actions and channels for people', () => {
    expect(riskTypeText('CODE')).toBe('溯源码');
    expect(riskTypeText('STAFF')).toBe('店员');
    expect(riskTypeText('STORE')).toBe('门店');
    expect(riskStatusText('OPEN')).toBe('待处理');
    expect(riskStatusText('RELEASED')).toBe('已解除');
    expect(riskActionText('NOTIFY,FREEZE_CODE_CLAIM')).toBe('通知负责人、暂停该码领奖');
    expect(riskActionText('')).toBe('仅记录风险事件');
    expect(riskChannelText('IN_APP')).toBe('站内预警');
    expect(riskChannelText('WECOM')).toBe('企业微信');
  });

  it('validates thresholds, windows and notification limits', () => {
    expect(validateRiskConfig({ codeThreshold: 0 })).toBe('码风险阈值必须在 1–100 之间');
    expect(validateRiskConfig({ staffThreshold: 101 })).toBe('店员风险阈值必须在 1–100 之间');
    expect(validateRiskConfig({ storeWindowDays: 366 })).toBe('门店统计窗口必须在 0–365 天之间');
    expect(validateRiskConfig({ smsEscalationMinutes: -1 })).toBe('短信升级时间必须在 0–1440 分钟之间');
    expect(validateRiskConfig({ handleTokenHours: 169 })).toBe('手机链接有效时长必须在 1–168 小时之间');
    expect(validateRiskConfig({ notifyChannels: 'WECOM' })).toBe('站内预警为必选通知通道');
    expect(validateRiskConfig({ codeThreshold: 2, staffThreshold: 2, storeThreshold: 5 })).toBeNull();
  });
});
