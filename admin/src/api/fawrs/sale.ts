import request from '@/utils/request';
import { AxiosPromise } from 'axios';
import { SaleDetail, SaleOrderVO, SaleQuery } from './types';

// 销售单分页
export function listSale(query: SaleQuery): AxiosPromise<SaleOrderVO[]> {
  return request({
    url: '/fawrs/sale/list',
    method: 'get',
    params: query
  });
}

// 销售单详情（含明细与营业员）
export function getSaleDetail(id: number): AxiosPromise<SaleDetail> {
  return request({
    url: `/fawrs/sale/${id}`,
    method: 'get'
  });
}
