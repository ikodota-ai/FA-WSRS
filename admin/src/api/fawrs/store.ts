import request from '@/utils/request';
import { AxiosPromise } from 'axios';
import { SalespersonVO, StoreForm, StoreQuery, StoreVO } from './types';
import type { WeworkQrView, WeworkSyncResult } from './weworkConfig';

// 门店分页列表
export function listStore(query: StoreQuery): AxiosPromise<StoreVO[]> {
  return request({
    url: '/fawrs/org/store/list',
    method: 'get',
    params: query
  });
}

// 新建门店（自动生成默认店员；含初始密码）
export function addStore(data: StoreForm) {
  return request({
    url: '/fawrs/org/store',
    method: 'post',
    data
  });
}

// 编辑门店
export function updateStore(data: StoreForm) {
  return request({
    url: '/fawrs/org/store',
    method: 'put',
    data
  });
}

// 停用/启用门店
export function changeStoreStatus(id: number, status: string) {
  return request({
    url: `/fawrs/org/store/status/${id}/${status}`,
    method: 'put'
  });
}

// 重置门店密码
export function resetStorePassword(id: number, password: string) {
  return request({
    url: `/fawrs/org/store/reset-password/${id}`,
    method: 'put',
    data: { password }
  });
}

// 门店店员列表
export function listSalesperson(storeId: number): AxiosPromise<SalespersonVO[]> {
  return request({
    url: `/fawrs/org/salesperson/list/${storeId}`,
    method: 'get'
  });
}

// 新增店员
export function addSalesperson(storeId: number, name: string, password?: string) {
  return request({
    url: `/fawrs/org/salesperson/${storeId}`,
    method: 'post',
    data: { name, password }
  });
}

// 停用/启用店员
export function changeSalespersonStatus(storeId: number, id: number, status: string) {
  return request({
    url: `/fawrs/org/salesperson/status/${storeId}/${id}/${status}`,
    method: 'put'
  });
}

// 设为默认店员
export function setDefaultSalesperson(storeId: number, id: number) {
  return request({
    url: `/fawrs/org/salesperson/default/${storeId}/${id}`,
    method: 'put'
  });
}

// 保存员工企微成员与专属联系二维码
export function updateSalespersonWecomProfile(
  storeId: number,
  id: number,
  data: { wecomUserId?: string; wecomQrUrl?: string; mallDistributionId?: string }
) {
  return request({
    url: `/fawrs/org/salesperson/profile/${storeId}/${id}`,
    method: 'put',
    data
  });
}

export function syncStoreWecomMembers(storeId: number): AxiosPromise<WeworkSyncResult> {
  return request({
    url: `/fawrs/org/salesperson/wecom-members/${storeId}`,
    method: 'get'
  });
}

export function generateStoreSalespersonQrcode(
  storeId: number,
  id: number,
  forceRefresh: boolean
): AxiosPromise<WeworkQrView> {
  return request({
    url: `/fawrs/org/salesperson/qrcode/${storeId}/${id}`,
    method: 'post',
    data: { forceRefresh }
  });
}

// 设为店长账号默认的领奖归属员工（与业绩默认店员分开）
export function setStoreClaimOwner(storeId: number, id: number) {
  return request({
    url: `/fawrs/org/store/claim-owner/${storeId}/${id}`,
    method: 'put'
  });
}

// 重置店员密码
export function resetSalespersonPassword(storeId: number, id: number, password: string) {
  return request({
    url: `/fawrs/org/salesperson/reset-password/${storeId}/${id}`,
    method: 'put',
    data: { password }
  });
}
