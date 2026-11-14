import { BASE_URL, CLIENT_ID } from './request';
import type { OcrDraft, R } from './types';

/** 吊牌拍照识别（multipart 上传；原图留存备查，返回可编辑草稿） */
export function recognizeTag(filePath: string): Promise<OcrDraft> {
  return new Promise<OcrDraft>((resolve, reject) => {
    const token = uni.getStorageSync('token') as string;
    const header: Record<string, string> = { clientid: CLIENT_ID };
    if (token) {
      header['Authorization'] = 'Bearer ' + token;
    }
    uni.uploadFile({
      url: BASE_URL + '/store-api/ocr/recognize',
      filePath,
      name: 'file',
      header,
      success: (res) => {
        let body: R<OcrDraft> | null = null;
        try {
          body = JSON.parse(res.data) as R<OcrDraft>;
        } catch (e) {
          uni.showToast({ title: '识别响应异常', icon: 'none' });
          reject(new Error('识别响应异常'));
          return;
        }
        if (res.statusCode === 401 || body.code === 401) {
          uni.removeStorageSync('token');
          uni.removeStorageSync('userInfo');
          uni.reLaunch({ url: '/pages/login/index' });
          reject(new Error('登录已过期，请重新登录'));
          return;
        }
        if (res.statusCode !== 200 || body.code !== 200 || !body.data) {
          const msg = body.msg || `识别失败(${res.statusCode})`;
          uni.showToast({ title: msg, icon: 'none', duration: 2500 });
          reject(new Error(msg));
          return;
        }
        resolve(body.data);
      },
      fail: (err) => {
        uni.showToast({ title: '上传失败，请检查网络', icon: 'none' });
        reject(err);
      }
    });
  });
}
