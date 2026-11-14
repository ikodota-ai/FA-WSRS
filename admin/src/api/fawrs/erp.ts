import request from '@/utils/request';
import { AxiosPromise } from 'axios';

// 查询本租户 ERP 配置（AppSecret 脱敏）
export function getErpConfig(): AxiosPromise<any> {
  return request({ url: '/fawrs/erp/config', method: 'get' });
}

// 保存 ERP 配置（appSecret 留空=保持不变）
export function saveErpConfig(data: any): AxiosPromise<void> {
  return request({ url: '/fawrs/erp/config', method: 'put', data });
}

// 测试商品查询
export function testErpQuery(barcode: string): AxiosPromise<any> {
  return request({ url: '/fawrs/erp/test', method: 'post', data: { barcode } });
}

// 同步日志分页
export function getErpSyncPage(query: any): AxiosPromise<any> {
  return request({ url: '/fawrs/erp/sync/page', method: 'get', params: query });
}

// 手动重推
export function rePushErpSync(id: number): AxiosPromise<void> {
  return request({ url: `/fawrs/erp/sync/re-push/${id}`, method: 'post' });
}

// 下载《ERP 对接标准接口文档》
export function downloadErpDoc(): AxiosPromise<Blob> {
  return request({ url: '/fawrs/erp/doc', method: 'get', responseType: 'blob' });
}
