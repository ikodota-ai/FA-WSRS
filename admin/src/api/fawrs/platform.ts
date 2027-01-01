import request from '@/utils/request';
import { AxiosPromise } from 'axios';

// ============ 租户计费（平台总后台） ============

// 开户
export function openTenant(data: any): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/tenant/open', method: 'post', data });
}

// 停用/恢复租户
export function changeTenantStatus(tenantId: string, status: string): AxiosPromise<void> {
  return request({ url: `/fawrs/platform/tenant/${tenantId}/status/${status}`, method: 'put' });
}

// 租户列表（含余额/计费参数）
export function getPlatformTenantList(): AxiosPromise<any[]> {
  return request({ url: '/fawrs/platform/tenant/list', method: 'get' });
}

export function startImpersonation(tenantId: string, reason?: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/impersonation/tenant/${tenantId}/start`, method: 'post', data: { reason } });
}

export function getCurrentImpersonation(): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/impersonation/current', method: 'get' });
}

export function exitImpersonation(): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/impersonation/exit', method: 'post' });
}

// 保存租户计费参数
export function saveTenantBillingParams(tenantId: string, data: any): AxiosPromise<void> {
  return request({ url: `/fawrs/platform/tenant/${tenantId}/billing-params`, method: 'put', data });
}

// 手动充值
export function manualRecharge(data: { tenantId: string; qty: number; remark?: string }): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/recharge/manual', method: 'post', data });
}

// 计费流水（跨租户）
export function getPlatformFlows(query: any): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/flow/page', method: 'get', params: query });
}

// 支付订单（跨租户）
export function getPlatformPayOrders(query: any): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/pay-order/page', method: 'get', params: query });
}

// 运营报表
export function getOpsStats(): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/ops/stats', method: 'get' });
}

// ============ 充值档位 ============

export function getPackagePage(query: any): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/package/page', method: 'get', params: query });
}

export function addPackage(data: any): AxiosPromise<void> {
  return request({ url: '/fawrs/platform/package', method: 'post', data });
}

export function editPackage(data: any): AxiosPromise<void> {
  return request({ url: '/fawrs/platform/package', method: 'put', data });
}

export function changePackageStatus(id: number, status: string): AxiosPromise<void> {
  return request({ url: `/fawrs/platform/package/status/${id}/${status}`, method: 'put' });
}

// ============ 平台配置中心 ============

export function getPlatformConfig(): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/config', method: 'get' });
}

export function savePlatformConfig(key: string, value: string, remark?: string): AxiosPromise<void> {
  return request({ url: `/fawrs/platform/config/${key}`, method: 'put', data: { value, remark } });
}

export function resetDemoData(): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/demo/reset', method: 'post' });
}
