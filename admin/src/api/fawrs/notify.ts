import request from '@/utils/request';
import { AxiosPromise } from 'axios';

// ============ 企业·通知记录 ============

// 本租户通知记录分页
export function getNotifyPage(query: any): AxiosPromise<any> {
  return request({ url: '/fawrs/notify/page', method: 'get', params: query });
}

// 本租户接收人查看
export function getNotifyReceiver(): AxiosPromise<any> {
  return request({ url: '/fawrs/notify/receiver', method: 'get' });
}

// 本租户失败重发
export function resendNotify(logId: number): AxiosPromise<any> {
  return request({ url: `/fawrs/notify/resend/${logId}`, method: 'post' });
}

// 微信 openid 绑定链接（接收人微信内打开完成静默授权）
export function getOauthUrl(): AxiosPromise<any> {
  return request({ url: '/fawrs/notify/oauth-url', method: 'get' });
}

// ============ 平台·通知管理 ============

// 发送记录分页（跨租户）
export function getPlatformNotifyPage(query: any): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/notify/page', method: 'get', params: query });
}

// 平台重发
export function platformResendNotify(logId: number): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/notify/resend/${logId}`, method: 'post' });
}

// 查看租户接收人
export function getPlatformReceiver(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/notify/receiver/${tenantId}`, method: 'get' });
}

// 配置租户接收人
export function savePlatformReceiver(tenantId: string, data: any): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/notify/receiver/${tenantId}`, method: 'put', data });
}
