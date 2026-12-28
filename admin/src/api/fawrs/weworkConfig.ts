import request from '@/utils/request';
import { AxiosPromise } from 'axios';

// 租户级微信凭证详情（脱敏）
export function getWeworkConfig(): AxiosPromise {
  return request({
    url: '/fawrs/wework-config',
    method: 'get'
  });
}

// 分区保存租户级微信凭证（secret 传空保持不变）
export function saveWeworkConfig(data: any, section?: 'basic' | 'contact' | 'payout'): AxiosPromise {
  return request({
    url: '/fawrs/wework-config',
    method: 'put',
    params: section ? { section } : undefined,
    data
  });
}

// 检测已保存的企微 corpid/secret（只验证 access_token，不做付款）
export function testWeworkConnection(): AxiosPromise {
  return request({
    url: '/fawrs/wework-config/test-connection',
    method: 'post'
  });
}

export interface WeworkMember {
  userid: string;
  name?: string;
  avatar?: string;
  detailAvailable: boolean;
  boundSalespersonId?: number;
  boundSalespersonName?: string;
  boundSalespersonStoreName?: string;
  suggestedSalespersonId?: number;
  suggestedSalespersonName?: string;
  suggestionReason?: string;
  bindingDuplicate: boolean;
}

export interface WeworkStaff {
  salespersonId: number;
  staffName: string;
  storeId: number;
  storeName: string;
  merchantId: number;
  merchantName?: string;
  status: string;
  wecomUserid?: string;
  wecomQrUrl?: string;
  bindingDuplicate: boolean;
}

export interface WeworkSyncResult {
  syncedAt: string;
  detailFailureCount: number;
  firstDetailErrorCode?: number | null;
  members: WeworkMember[];
}

export interface WeworkQrView {
  salespersonId: number;
  wecomUserid: string;
  qrUrl: string;
}

export function syncWeworkMembers(): AxiosPromise<WeworkSyncResult> {
  return request({
    url: '/fawrs/wework-config/members/sync',
    method: 'post'
  });
}

export function listWeworkStaff(params: {
  keyword?: string;
  merchantId?: number;
  storeId?: number;
  unboundOnly?: boolean;
}): AxiosPromise<WeworkStaff[]> {
  return request({
    url: '/fawrs/wework-config/staff',
    method: 'get',
    params
  });
}

export function bindWeworkStaff(salespersonId: number, wecomUserid: string): AxiosPromise<void> {
  return request({
    url: `/fawrs/wework-config/staff/${salespersonId}/wecom`,
    method: 'put',
    data: { wecomUserid }
  });
}

export function generateWeworkStaffQrcode(
  salespersonId: number,
  forceRefresh = false
): AxiosPromise<WeworkQrView> {
  return request({
    url: `/fawrs/wework-config/staff/${salespersonId}/qrcode`,
    method: 'post',
    data: { forceRefresh }
  });
}

export function uploadWeworkPayCert(file: File, password: string): AxiosPromise {
  const data = new FormData();
  data.append('file', file);
  data.append('password', password);
  return request({
    url: '/fawrs/wework-config/pay-cert',
    method: 'post',
    data,
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}
