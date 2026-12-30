import { describe, expect, it } from 'vitest';
import { channelLabel, principalTypeLabel, safeInternalLink, sceneLabel, unreadBadge } from './notifyUtils';

describe('notifyUtils', () => {
  it('formats principal and channel labels for operators', () => {
    expect(principalTypeLabel('SYS_USER')).toBe('系统账号');
    expect(principalTypeLabel('SALESPERSON')).toBe('店员');
    expect(principalTypeLabel('STORE')).toBe('门店');
    expect(principalTypeLabel('MERCHANT')).toBe('商家');
    expect(channelLabel('IN_APP')).toBe('站内');
    expect(channelLabel('WECOM_BOT')).toBe('企微群');
    expect(channelLabel('MP_SUBSCRIBE')).toBe('小程序订阅');
    expect(sceneLabel('risk_alert')).toBe('售后风控');
    expect(sceneLabel('custom_scene')).toBe('custom_scene');
  });

  it('allows only root-relative internal links', () => {
    expect(safeInternalLink('/fawrs/risk/index?id=1')).toBe('/fawrs/risk/index?id=1');
    expect(safeInternalLink('https://evil.example/path')).toBe('');
    expect(safeInternalLink('//evil.example/path')).toBe('');
    expect(safeInternalLink('javascript:alert(1)')).toBe('');
  });

  it('caps the unread badge at 99+', () => {
    expect(unreadBadge(0)).toBe('');
    expect(unreadBadge(12)).toBe('12');
    expect(unreadBadge(120)).toBe('99+');
  });
});
