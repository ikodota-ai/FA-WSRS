import type { R, TableData } from './types';

/**
 * H5 开发：留空走 vite 代理（/store-api → localhost:8081）
 * 微信小程序/真机调试：改为 http://<电脑局域网IP>:8081 并在开发者工具勾选"不校验合法域名"
 */
export const BASE_URL = '';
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
