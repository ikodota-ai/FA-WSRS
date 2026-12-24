import type { R, TableData } from './types';
import { resolveApiBase } from '@/ext';

/**
 * H5：apiBase 为空时走同源 /store-api（开发环境由 Vite 代理）。
 * 微信小程序：优先读取代发 ext.json 的 apiBase；普通小程序可用 VITE_API_BASE 注入完整 HTTPS 域名。
 */
export const BASE_URL = resolveApiBase();
export const CLIENT_ID = 'fawrsapp';

interface RequestOptions {
  url: string;
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE';
  data?: any;
  /** 静默模式：出错不弹 toast（如品牌下发失败） */
  silent?: boolean;
}

function toLogin() {
  uni.removeStorageSync('token');
  uni.removeStorageSync('userInfo');
  uni.reLaunch({ url: '/pages/login/index' });
}

export function request<T = any>(options: RequestOptions): Promise<T> {
  return new Promise<T>((resolve, reject) => {
    const token = uni.getStorageSync('token') as string;
    const header: Record<string, string> = { clientid: CLIENT_ID };
    if (token) {
      header['Authorization'] = 'Bearer ' + token;
    }
    uni.request({
      url: BASE_URL + options.url,
      method: options.method || 'GET',
      data: options.data,
      header,
      success: (res) => {
        const body = res.data as R & TableData;
        if (res.statusCode === 401 || body?.code === 401) {
          toLogin();
          reject(new Error('登录已过期，请重新登录'));
          return;
        }
        if (res.statusCode !== 200 || !body || (body.code !== undefined && body.code !== 200)) {
          const msg = body?.msg || `请求失败(${res.statusCode})`;
          if (!options.silent) {
            uni.showToast({ title: msg, icon: 'none', duration: 2500 });
          }
          reject(new Error(msg));
          return;
        }
        // TableDataInfo（分页）直出 body；R 包装取 data
        if (Array.isArray((body as TableData).rows)) {
          resolve(body as unknown as T);
          return;
        }
        resolve(body.data as T);
      },
      fail: (err) => {
        if (!options.silent) {
          uni.showToast({ title: '网络异常，请稍后重试', icon: 'none' });
        }
        reject(err);
      }
    });
  });
}
