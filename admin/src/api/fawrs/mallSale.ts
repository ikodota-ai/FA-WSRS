import request from '@/utils/request';
import { AxiosPromise } from 'axios';
import { PageQuery } from './types';

export interface MallSaleImportError {
  id?: number;
  rowNo?: number;
  externalOrderNo?: string;
  uniqueValue?: string;
  errorMessage: string;
}

export interface MallSaleImportResult {
  batchId: number;
  batchNo: string;
  status: string;
  totalRows: number;
  orderCount: number;
  duplicateCount: number;
  errorCount: number;
  message?: string;
  errors: Array<{
    rowNumber?: number;
    externalOrderNo?: string;
    traceCode?: string;
    message: string;
  }>;
}

export interface SaleImportBatch {
  id: number;
  batchNo: string;
  fileName?: string;
  status: string;
  totalRows: number;
  orderCount: number;
  duplicateCount: number;
  errorCount: number;
  errorMessage?: string;
  operatorName?: string;
  createTime?: string;
}

export function downloadMallSaleTemplate(): Promise<Blob> {
  return request<Blob, Blob>({
    url: '/fawrs/mall-sale/import/template',
    method: 'get',
    responseType: 'blob'
  });
}

export function importMallSales(file: File): AxiosPromise<MallSaleImportResult> {
  const data = new FormData();
  data.append('file', file);
  return request({
    url: '/fawrs/mall-sale/import',
    method: 'post',
    data,
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}

export function listMallSaleBatch(query: PageQuery): AxiosPromise<SaleImportBatch[]> {
  return request({
    url: '/fawrs/mall-sale/batch/page',
    method: 'get',
    params: query
  });
}

export function getMallSaleBatch(id: number): AxiosPromise<{ batch: SaleImportBatch; errors: MallSaleImportError[] }> {
  return request({
    url: `/fawrs/mall-sale/batch/${id}`,
    method: 'get'
  });
}
