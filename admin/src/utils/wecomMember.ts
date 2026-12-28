import type { WeworkMember } from '@/api/fawrs/weworkConfig';

export function formatWeworkMemberLabel(member: Pick<WeworkMember, 'userid' | 'name'>): string {
  const userid = member.userid?.trim() || '';
  const name = member.name?.trim();
  return name ? `${name}（${userid}）` : userid;
}

export function formatWeworkBoundInfo(member: Pick<WeworkMember, 'boundSalespersonName' | 'boundSalespersonStoreName'>): string {
  const staffName = member.boundSalespersonName?.trim() || '其他店员';
  const storeName = member.boundSalespersonStoreName?.trim();
  return `已绑定：${staffName}${storeName ? ` · ${storeName}` : ''}`;
}

export function formatWeworkDetailFailure(failureCount?: number, firstDetailErrorCode?: number | null): string {
  const count = failureCount || 0;
  if (count <= 0) return '';
  const codeText = firstDetailErrorCode ? `，首个错误码 ${firstDetailErrorCode}` : '';
  return `${count} 位成员详情读取失败，已降级显示 userid${codeText}；请检查应用可见范围和通讯录查看权限，并确认客户联系使用范围。`;
}

export function mergeWeworkMembers(current: WeworkMember[], incoming: WeworkMember[]): WeworkMember[] {
  const merged = new Map<string, WeworkMember>();
  [...current, ...incoming].forEach((member) => {
    const userid = member.userid?.trim();
    if (!userid) return;
    const existing = merged.get(userid);
    merged.set(
      userid,
      existing
        ? {
            ...existing,
            ...member,
            userid,
            name: member.name?.trim() || existing.name,
            avatar: member.avatar || existing.avatar
          }
        : { ...member, userid }
    );
  });
  return [...merged.values()];
}
