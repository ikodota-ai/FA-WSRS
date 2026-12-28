import { describe, expect, it } from 'vitest';
import { formatWeworkBoundInfo, formatWeworkDetailFailure, formatWeworkMemberLabel, mergeWeworkMembers } from './wecomMember';

describe('formatWeworkMemberLabel', () => {
  it('shows both display name and stable userid when name is available', () => {
    expect(formatWeworkMemberLabel({ userid: 'zhangsan', name: '张三' })).toBe('张三（zhangsan）');
  });

  it('falls back to userid when name is blank', () => {
    expect(formatWeworkMemberLabel({ userid: 'zhangsan', name: '  ' })).toBe('zhangsan');
  });
});

describe('formatWeworkDetailFailure', () => {
  it('includes failure count, first error code and permission check guidance', () => {
    const message = formatWeworkDetailFailure(2, 60011);

    expect(message).toContain('2 位成员详情读取失败');
    expect(message).toContain('首个错误码 60011');
    expect(message).toContain('应用可见范围和通讯录查看权限');
  });

  it('does not invent an error code when the first failure has no code', () => {
    const message = formatWeworkDetailFailure(1, null);

    expect(message).toContain('1 位成员详情读取失败');
    expect(message).not.toContain('首个错误码');
  });

  it('returns an empty message when all member details loaded', () => {
    expect(formatWeworkDetailFailure(0, null)).toBe('');
  });
});

describe('formatWeworkBoundInfo', () => {
  it('shows the bound salesperson and store together', () => {
    expect(
      formatWeworkBoundInfo({
        boundSalespersonName: '张三',
        boundSalespersonStoreName: '测试门店'
      })
    ).toBe('已绑定：张三 · 测试门店');
  });

  it('keeps a readable fallback when store or staff name is unavailable', () => {
    expect(formatWeworkBoundInfo({})).toBe('已绑定：其他店员');
  });
});

describe('mergeWeworkMembers', () => {
  it('keeps historical ids and replaces placeholders with synced details', () => {
    const merged = mergeWeworkMembers(
      [{ userid: 'old-user', detailAvailable: false, bindingDuplicate: false }],
      [
        { userid: 'zhangsan', name: '张三', detailAvailable: true, bindingDuplicate: false },
        { userid: 'old-user', name: '老成员', detailAvailable: true, bindingDuplicate: false }
      ]
    );

    expect(merged.map((member) => member.userid)).toEqual(['old-user', 'zhangsan']);
    expect(formatWeworkMemberLabel(merged[0])).toBe('老成员（old-user）');
  });
});
