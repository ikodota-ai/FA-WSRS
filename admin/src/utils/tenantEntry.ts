export const CREATE_TENANT_LABEL = '新增企业';

export function createTenantLocation() {
  return {
    path: '/tenant/tenant',
    query: { create: '1' }
  };
}

export function shouldOpenCreateTenantDialog(query: Record<string, unknown>) {
  return query.create === '1';
}
