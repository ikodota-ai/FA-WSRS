/**
 * ext 配置（小程序代发注入位）
 * 平台代发流水线（M5.3）在提交草稿时把渲染后的 ext.json 内容注入本模块：
 *   tenantId   租户标识（品牌下发/数据路由）
 *   apiBase    服务端地址（代发实例）
 * H5 开发期覆盖：URL query ?tenant=100001（写入 storage 后持久生效，?tenant= 空串清除）
 */
const ext = {
  tenantId: readExtValue('tenantId'),
  apiBase: readExtValue('apiBase')
};

function readExtValue(key: string): string {
  try {
    if (typeof uni !== 'undefined' && typeof uni.getExtConfigSync === 'function') {
      const config = uni.getExtConfigSync();
      const value = config?.[key];
      return typeof value === 'string' ? value.trim() : '';
    }
  } catch {
    // 普通小程序或 H5 无 ext 配置时按空值处理
  }
  return '';
}

/** 解析当前生效的租户标识（ext 注入 > URL query > storage） */
export function resolveExtTenantId(): string {
  // #ifdef H5
  if (typeof window !== 'undefined') {
    const query = new URLSearchParams(window.location.search);
    if (query.has('tenant')) {
      const value = query.get('tenant') || '';
      if (value) {
        uni.setStorageSync('ext_tenant_id', value);
      } else {
        uni.removeStorageSync('ext_tenant_id');
      }
      return value;
    }
    const cached = uni.getStorageSync('ext_tenant_id');
    if (cached) {
      return cached;
    }
  }
  // #endif
  return ext.tenantId;
}

/** 小程序必须是完整 HTTPS 域名；H5 留空时走同源 /store-api 反代 */
export function resolveApiBase(): string {
  const configured = ext.apiBase || (import.meta.env?.VITE_API_BASE as string | undefined) || '';
  return configured.trim().replace(/\/+$/, '');
}

export default ext;
