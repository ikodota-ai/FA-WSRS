// 统一请求封装
// 上线时把 BASE_URL 改成你的正式后端域名（https）
import { TENANT_ID } from '../config'

export const BASE_URL = 'http://127.0.0.1:8080'

export function request(url, { method = 'GET', data = {}, auth = true } = {}) {
  return new Promise((resolve, reject) => {
    const token = uni.getStorageSync('token')
    uni.request({
      url: BASE_URL + url,
      method,
      data,
      header: {
        'Content-Type': 'application/json',
        'X-Tenant-Id': uni.getStorageSync('tenantId') || TENANT_ID,
        ...(auth && token ? { Authorization: 'Bearer ' + token } : {})
      },
      success: (res) => {
        if (res.statusCode === 401) {
          uni.removeStorageSync('token')
          uni.reLaunch({ url: '/pages/login/login' })
          reject(new Error('登录已过期，请重新登录'))
          return
        }
        const body = res.data || {}
        if (body.code === 0) resolve(body.data)
        else reject(new Error(body.msg || '请求失败'))
      },
      fail: (e) => reject(new Error(e.errMsg || '网络错误'))
    })
  })
}
