import request from '@/utils/request';
import { AxiosPromise } from 'axios';

// 租户级微信凭证详情（脱敏）
export function getWeworkConfig(): AxiosPromise {
  return request({
    url: '/fawrs/wework-config',
    method: 'get'
  });
}

// 分区保存租户级微信凭证（secret 传空保持不变）
export function saveWeworkConfig(data: any, section?: 'basic' | 'contact' | 'payout'): AxiosPromise {
  return request({
    url: '/fawrs/wework-config',
    method: 'put',
    params: section ? { section } : undefined,
    data
  });
}

// 检测已保存的企微 corpid/secret（只验证 access_token，不做付款）
export function testWeworkConnection(): AxiosPromise {
  return request({
    url: '/fawrs/wework-config/test-connection',
    method: 'post'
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
