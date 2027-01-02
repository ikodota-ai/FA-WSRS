import type { LoginResult } from '@/api/types';
import { getUser } from '@/store/user';
import { resolvePageAccess } from './pageAccess';

export interface PageGuardActions {
  showToast: (title: string) => void;
  reLaunch: (url: string) => void;
}

export function enforcePageAccess(path: string, user: LoginResult | null, actions: PageGuardActions): boolean {
  const decision = resolvePageAccess(user, path);
  if (decision.allowed) {
    return true;
  }
  if (decision.reason) {
    actions.showToast(decision.reason);
  }
  if (decision.redirect) {
    actions.reLaunch(decision.redirect);
  }
  return false;
}

export function ensurePageAccess(path: string): boolean {
  return enforcePageAccess(path, getUser(), {
    showToast: (title) => uni.showToast({ title, icon: 'none', duration: 2200 }),
    reLaunch: (url) => uni.reLaunch({ url })
  });
}
