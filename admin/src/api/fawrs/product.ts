import request from '@/utils/request';
import { AxiosPromise } from 'axios';
import { ProductDetail, ProductForm, ProductImportResult, ProductQuery, ProductVO } from './types';

// 商品分页列表
export function listProduct(query: ProductQuery): AxiosPromise<ProductVO[]> {
  return request({
    url: '/fawrs/product/list',
    method: 'get',
    params: query
  });
}

// 商品详情（含 SKU 与条码）
export function getProductDetail(id: number): AxiosPromise<ProductDetail> {
  return request({
    url: `/fawrs/product/${id}`,
    method: 'get'
  });
}

// 保存商品（新建/更新；全量替换 SKU 与条码）
export function saveProduct(data: ProductForm): AxiosPromise<number> {
  return request({
    url: '/fawrs/product',
    method: 'post',
    data
  });
}

// 停用/启用商品
export function changeProductStatus(id: number, status: string) {
  return request({
    url: `/fawrs/product/status/${id}/${status}`,
    method: 'put'
  });
}

export function downloadProductImportTemplate(): Promise<Blob> {
  return request<Blob, Blob>({
    url: '/fawrs/product/import/template',
    method: 'get',
    responseType: 'blob'
  });
}

export function importProducts(file: File): AxiosPromise<ProductImportResult> {
  const data = new FormData();
  data.append('file', file);
  return request({
    url: '/fawrs/product/import',
    method: 'post',
    data,
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}
