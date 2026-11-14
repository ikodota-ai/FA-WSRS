import request from '@/utils/request';
import { AxiosPromise } from 'axios';

// ============ 平台·小程序代发 ============

// 品牌配置
export function getTenantBrand(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/brand/${tenantId}`, method: 'get' });
}
export function saveTenantBrand(tenantId: string, data: any): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/brand/${tenantId}`, method: 'put', data });
}

// 授权托管
export function preAuth(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/preauth/${tenantId}`, method: 'post' });
}
export function mockAuthorize(tenantId: string, preAuthCode: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/mock-authorize/${tenantId}`, method: 'post', data: { preAuthCode } });
}
// 通道模式（mock/wechat/disabled；wechat 时隐藏 mock 入口）
export function getOpenMode(): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/wechatopen/mode', method: 'get' });
}
export function getAuthorizer(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/authorizer/${tenantId}`, method: 'get' });
}
export function unbindAuthorizer(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/authorizer/${tenantId}`, method: 'delete' });
}

// 代发布
export function previewExtJson(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/ext-json/${tenantId}`, method: 'get' });
}
export function commitDraft(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/release/commit/${tenantId}`, method: 'post' });
}
export function submitAudit(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/release/submit-audit/${tenantId}`, method: 'post' });
}
export function publishRelease(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/release/publish/${tenantId}`, method: 'post' });
}
export function rejectRelease(tenantId: string, reason: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/release/reject/${tenantId}`, method: 'post', data: { reason } });
}
export function undoAudit(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/release/undo-audit/${tenantId}`, method: 'post' });
}
export function experienceQrcode(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/release/qrcode/${tenantId}`, method: 'get' });
}
export function auditStatus(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/release/audit-status/${tenantId}`, method: 'get' });
}
export function templateLib(): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/wechatopen/templates', method: 'get' });
}
export function currentRelease(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/release/current/${tenantId}`, method: 'get' });
}
export function releaseHistory(tenantId: string, query: any): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/wechatopen/release/history/${tenantId}`, method: 'get', params: query });
}
