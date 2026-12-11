import request from '@/utils/request';
import { AxiosPromise } from 'axios';

// 租户级微信凭证详情（脱敏）
export function getWeworkConfig(): AxiosPromise {
  return request({
    url: '/fawrs/wework-config',
    method: 'get'
  });
}

// 保存租户级微信凭证（secret 传空保持不变）
export function saveWeworkConfig(data: any): AxiosPromise {
  return request({
    url: '/fawrs/wework-config',
    method: 'put',
    data
  });
}

export function uploadWeworkPayCert(file: File, password: string): AxiosPromise {
  const data = new FormData();
  data.append('file', file);
  data.append('password', password);
  return request({
    url: '/fawrs/wework-config/pay-cert',
    method: 'post',
    data,
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}
