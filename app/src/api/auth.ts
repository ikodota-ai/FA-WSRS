import { request } from './request';
import type { BrandInfo, LoginResult, StoreIdentity } from './types';

/** 品牌配置下发（免登录；代发小程序带 tenantId 下发租户品牌） */
export function getBrand(tenantId?: string): Promise<BrandInfo> {
  return request<BrandInfo>({ url: '/store-api/auth/brand', data: tenantId ? { tenantId } : {}, silent: true });
}

/** 登录：merchant=商家账号 / store=门店编码 / staff=门店编码+店员姓名 / employee=企业子账号 */
export function login(identity: StoreIdentity, code: string, password: string, staffName?: string): Promise<LoginResult> {
  return request<LoginResult>({
    url: '/store-api/auth/login',
    method: 'POST',
    data: { identity, code, staffName, password }
  });
}

export function logout(): Promise<void> {
  return request<void>({ url: '/store-api/auth/logout', method: 'POST', silent: true });
}
