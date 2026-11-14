import request from '@/utils/request';
import { AxiosPromise } from 'axios';

// 活码活动分页
export function pageQrcodeActivity(query: { pageNum: number; pageSize: number; keyword?: string; status?: string }) {
  return request({
    url: '/fawrs/qrcode/activity/page',
    method: 'get',
    params: query
  });
}

// 活码活动详情
export function getQrcodeActivity(id: number): AxiosPromise {
  return request({
    url: `/fawrs/qrcode/activity/${id}`,
    method: 'get'
  });
}

// 新建活码活动
export function createQrcodeActivity(data: any): AxiosPromise {
  return request({
    url: '/fawrs/qrcode/activity',
    method: 'post',
    data
  });
}

// 编辑活码活动
export function editQrcodeActivity(id: number, data: any): AxiosPromise {
  return request({
    url: `/fawrs/qrcode/activity/${id}`,
    method: 'put',
    data
  });
}

// 活动状态流转（1启用/2停用/3结束）
export function changeQrcodeActivityStatus(id: number, status: string): AxiosPromise {
  return request({
    url: `/fawrs/qrcode/activity/${id}/status/${status}`,
    method: 'put'
  });
}

// 删除活码活动（仅草稿）
export function deleteQrcodeActivity(id: number): AxiosPromise {
  return request({
    url: `/fawrs/qrcode/activity/${id}`,
    method: 'delete'
  });
}

// 批次分页
export function pageQrcodeBatch(query: { pageNum: number; pageSize: number; activityId: number }) {
  return request({
    url: '/fawrs/qrcode/batch/page',
    method: 'get',
    params: query
  });
}

// Excel 导入生成
export function importQrcodeBatch(activityId: number, file: File): AxiosPromise {
  const form = new FormData();
  form.append('file', file);
  return request({
    url: `/fawrs/qrcode/batch/import?activityId=${activityId}`,
    method: 'post',
    data: form,
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}

// 批次 QR zip 下载地址
export function qrcodeZipUrl(batchId: number): string {
  return `/fawrs/qrcode/batch/${batchId}/qrcode.zip`;
}

// 码值 Excel 导出地址
export function qrcodeExportUrl(batchId: number): string {
  return `/fawrs/qrcode/batch/${batchId}/export`;
}
