import request from '@/utils/request';
import { AxiosPromise } from 'axios';
import { MerchantForm, MerchantQuery, MerchantVO } from './types';

// 商家分页列表
export function listMerchant(query: MerchantQuery): AxiosPromise<MerchantVO[]> {
  return request({
    url: '/fawrs/org/merchant/list',
    method: 'get',
    params: query
  });
}

// 新建商家（含初始密码）
export function addMerchant(data: MerchantForm) {
  return request({
    url: '/fawrs/org/merchant',
    method: 'post',
    data
  });
}

// 编辑商家
export function updateMerchant(data: MerchantForm) {
  return request({
    url: '/fawrs/org/merchant',
    method: 'put',
    data
  });
}

// 停用/启用商家
export function changeMerchantStatus(id: number, status: string) {
  return request({
    url: `/fawrs/org/merchant/status/${id}/${status}`,
    method: 'put'
  });
}

// 重置商家密码
export function resetMerchantPassword(id: number, password: string) {
  return request({
    url: `/fawrs/org/merchant/reset-password/${id}`,
    method: 'put',
    data: { password }
  });
}
