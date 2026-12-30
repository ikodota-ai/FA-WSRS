import request from '@/utils/request';
import { AxiosPromise } from 'axios';
import { WarehouseForm, WarehouseQuery, WarehouseVO } from './warehouseTypes';

export function listWarehouse(query: WarehouseQuery): AxiosPromise<WarehouseVO[]> {
  return request({ url: '/fawrs/warehouse/page', method: 'get', params: query });
}

export function getWarehouse(id: number): AxiosPromise<WarehouseVO> {
  return request({ url: `/fawrs/warehouse/${id}`, method: 'get' });
}

export function addWarehouse(data: WarehouseForm) {
  return request({ url: '/fawrs/warehouse', method: 'post', data });
}

export function updateWarehouse(data: WarehouseForm) {
  return request({ url: '/fawrs/warehouse', method: 'put', data });
}

export function changeWarehouseStatus(id: number, status: string) {
  return request({ url: `/fawrs/warehouse/status/${id}/${status}`, method: 'put' });
}
