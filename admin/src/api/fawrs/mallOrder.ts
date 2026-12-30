import request from '@/utils/request';
import { AxiosPromise } from 'axios';
import { PageQuery } from './types';

export interface MallOrderQuery extends PageQuery {
  keyword?: string;
  status?: string;
  storeId?: number;
}

export function pageMallOrders(query: MallOrderQuery): AxiosPromise<any[]> {
  return request({ url: '/fawrs/mall-order/page', method: 'get', params: query });
}

export function getMallOrder(id: number): AxiosPromise<any> {
  return request({ url: `/fawrs/mall-order/${id}`, method: 'get' });
}

export function importMallOrders(file: File): AxiosPromise<any> {
  const data = new FormData();
  data.append('file', file);
  return request({
    url: '/fawrs/mall-order/import',
    method: 'post',
    data,
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}

export function downloadMallOrderTemplate(): Promise<Blob> {
  return request<Blob, Blob>({
    url: '/fawrs/mall-order/import/template',
    method: 'get',
    responseType: 'blob'
  });
}

export function pageMallImportBatches(query: PageQuery): AxiosPromise<any[]> {
  return request({ url: '/fawrs/mall-order/batch/page', method: 'get', params: query });
}

export function getMallImportBatch(batchId: number): AxiosPromise<any> {
  return request({ url: `/fawrs/mall-order/batch/${batchId}`, method: 'get' });
}

export function reprocessMallSkippedRows(batchId: number) {
  return request({
    url: `/fawrs/mall-order/batch/${batchId}/reprocess-skipped`,
    method: 'post'
  });
}

export function cancelMallOrder(id: number, reason: string) {
  return request({ url: `/fawrs/mall-order/${id}/cancel`, method: 'post', data: { reason } });
}

export function closeMallOrderRemainder(id: number, reason: string) {
  return request({ url: `/fawrs/mall-order/${id}/close-remainder`, method: 'post', data: { reason } });
}

export function adjustMallOrderItem(itemId: number, orderedQty: number, reason: string) {
  return request({
    url: `/fawrs/mall-order/item/${itemId}/adjust`,
    method: 'post',
    data: { orderedQty, reason }
  });
}
