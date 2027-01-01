import { describe, expect, it } from 'vitest';
import {
  NOTIFY_CHANNEL_GUIDES,
  channelLabel,
  configurableScenes,
  groupPrincipalOptions,
  principalSelectionPatch,
  principalTypeLabel,
  safeInternalLink,
  sceneLabel,
  toggleChannel,
  validatePolicyRows,
  unreadBadge
} from './notifyUtils';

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

  it('groups principal options by organization type in a stable order', () => {
    const groups = groupPrincipalOptions([
      { type: 'MERCHANT', id: 4, name: '商家丁' },
      { type: 'SYS_USER', id: 1, name: '张三' },
      { type: 'STORE', id: 3, name: '门店丙' },
      { type: 'SYS_USER', id: 2, name: '李四' }
    ]);

    expect(groups.map((group) => group.type)).toEqual(['SYS_USER', 'STORE', 'MERCHANT']);
    expect(groups[0].options.map((item) => item.name)).toEqual(['张三', '李四']);
  });

  it('auto-fills name and contacts after choosing a principal without locking the display name', () => {
    const options = [
      {
        type: 'SYS_USER',
        id: 1,
        name: '张三',
        phone: '13800000000',
        wecomUserid: 'zhangsan'
      }
    ];

    expect(principalSelectionPatch(options, 'SYS_USER:1')).toEqual({
      name: '张三',
      phone: '13800000000',
      wecomUserid: 'zhangsan'
    });
    expect(principalSelectionPatch(options, '')).toEqual({});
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

  it('filters backend scene catalog by owner and configurable flag', () => {
    const rows = configurableScenes(
      [
        { scene: 'low_balance', name: '余额不足', ownerScope: 'TENANT', configurable: true },
        { scene: 'sale_reported', name: '销售上报', ownerScope: 'SELF', configurable: false },
        { scene: 'sales_daily_store', name: '门店日报', ownerScope: 'STORE', configurable: true }
      ],
      'TENANT'
    );
    expect(rows.map((row) => row.scene)).toEqual(['low_balance']);
  });

  it('toggles channels without duplicates', () => {
    expect(toggleChannel(['IN_APP'], 'SMS', true)).toEqual(['IN_APP', 'SMS']);
    expect(toggleChannel(['IN_APP', 'SMS'], 'SMS', false)).toEqual(['IN_APP']);
  });

  it('validates policy channels, digest time and sms limit', () => {
    expect(validatePolicyRows([{ scene: 'risk_alert', enabled: true, allowedChannels: [], digestTime: '' }])).toContain('至少选择一个通道');
    expect(validatePolicyRows([{ scene: 'commission_daily', enabled: true, allowedChannels: ['IN_APP'], digestTime: '9:30' }])).toContain('HH:mm');
    expect(validatePolicyRows([{ scene: 'risk_alert', enabled: true, allowedChannels: ['IN_APP'], smsMonthlyLimit: -1 }])).toContain('不能小于 0');
  });

  it('tells operators where every notification channel is configured', () => {
    expect(NOTIFY_CHANNEL_GUIDES.map((item) => item.channel)).toEqual(['IN_APP', 'WECOM', 'WECOM_BOT', 'MP_SUBSCRIBE', 'WECHAT_MP', 'SMS']);
    for (const guide of NOTIFY_CHANNEL_GUIDES) {
      expect(guide.owner).toBeTruthy();
      expect(guide.location).toBeTruthy();
      expect(guide.description).toBeTruthy();
    }
  });
});
