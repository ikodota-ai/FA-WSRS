import { describe, expect, it } from 'vitest';
import { createTenantLocation, shouldOpenCreateTenantDialog } from './tenantEntry';

describe('tenant entry navigation', () => {
  it('opens the tenant billing page with the create dialog requested', () => {
    expect(createTenantLocation()).toEqual({
      path: '/tenant/tenant',
      query: { create: '1' }
    });
  });

  it('only opens the dialog for an explicit create request', () => {
    expect(shouldOpenCreateTenantDialog({ create: '1' })).toBe(true);
    expect(shouldOpenCreateTenantDialog({ create: ['0', '1'] })).toBe(false);
    expect(shouldOpenCreateTenantDialog({})).toBe(false);
  });
});
