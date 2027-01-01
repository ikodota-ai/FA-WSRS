import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getToken } from '@/utils/auth';
import {
  beginImpersonation,
  clearImpersonation,
  getImpersonationContext,
  restorePlatformToken
} from '@/utils/impersonation';

describe('impersonation session', () => {
  beforeEach(() => {
    const createStorage = () => {
      const values = new Map<string, string>();
      return {
        getItem: (key: string) => values.get(key) ?? null,
        setItem: (key: string, value: string) => values.set(key, value),
        removeItem: (key: string) => values.delete(key),
        clear: () => values.clear()
      };
    };
    vi.stubGlobal('sessionStorage', createStorage());
    vi.stubGlobal('localStorage', createStorage());
  });

  it('saves the platform token once and restores it after exit', () => {
    beginImpersonation('target-token', {
      originalToken: 'platform-token',
      tenantId: '990424',
      companyName: '演示企业',
      platformUsername: 'admin',
      returnTo: '/fawrs/tenant/tenant-billing'
    });

    expect(getToken()).toBe('target-token');
    expect(getImpersonationContext()).toMatchObject({ tenantId: '990424' });

    const restored = restorePlatformToken();
    expect(restored).toBe('platform-token');
    expect(getToken()).toBe('platform-token');
    expect(getImpersonationContext()).toBeNull();
  });

  it('does not overwrite the original token when beginning again', () => {
    beginImpersonation('first-target', { originalToken: 'platform-token', tenantId: '990424' });
    beginImpersonation('second-target', { tenantId: '952446' });

    expect(getToken()).toBe('second-target');
    expect(restorePlatformToken()).toBe('platform-token');
  });

  it('clears target context without clearing the saved platform token', () => {
    beginImpersonation('target-token', { originalToken: 'platform-token', tenantId: '990424' });
    clearImpersonation();

    expect(getImpersonationContext()).toBeNull();
    expect(sessionStorage.getItem('fawrs.impersonation.original-token')).toBe('platform-token');
  });
});
