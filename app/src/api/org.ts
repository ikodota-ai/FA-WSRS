import { request } from './request';
import type { Salesperson } from './types';

/** 本店营业员列表（store 看全部；staff 仅在岗） */
export function listSalespersons(): Promise<Salesperson[]> {
  return request<Salesperson[]>({ url: '/store-api/org/salesperson/list' });
}

/** 新增营业员（仅门店账号） */
export function addSalesperson(name: string, password: string): Promise<void> {
  return request<void>({ url: '/store-api/org/salesperson', method: 'POST', data: { name, password } });
}

/** 停用/启用（仅门店账号；status: 0在岗 1停用） */
export function changeSalespersonStatus(id: number, status: '0' | '1'): Promise<void> {
  return request<void>({ url: `/store-api/org/salesperson/status/${id}/${status}`, method: 'PUT' });
}

/** 设为默认营业员（仅门店账号） */
export function setDefaultSalesperson(id: number): Promise<void> {
  return request<void>({ url: `/store-api/org/salesperson/default/${id}`, method: 'PUT' });
}

/** 重置营业员密码（仅门店账号） */
export function resetSalespersonPassword(id: number, password: string): Promise<void> {
  return request<void>({ url: `/store-api/org/salesperson/reset-password/${id}`, method: 'PUT', data: { password } });
}
