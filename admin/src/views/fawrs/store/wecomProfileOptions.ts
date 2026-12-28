import type { WeworkMember } from '@/api/fawrs/weworkConfig';

export function withCurrentWecomMember(
  members: WeworkMember[],
  currentUserid?: string
): WeworkMember[] {
  const userid = currentUserid?.trim();
  if (!userid || members.some((member) => member.userid === userid)) {
    return members;
  }
  return [
    ...members,
    {
      userid,
      detailAvailable: false,
      bindingDuplicate: false
    }
  ];
}
