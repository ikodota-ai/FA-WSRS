import { request } from './request';
import type { StoreOption } from './types';

/** 商家账号选择本人名下启用门店；门店/店员无需调用 */
export function listMyStores(): Promise<StoreOption[]> {
  return request<StoreOption[]>({ url: '/store-api/org/store/list' });
}
