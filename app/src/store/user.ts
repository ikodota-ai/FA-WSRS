import type { LoginResult, StoreIdentity } from '@/api/types';

const TOKEN_KEY = 'token';
const USER_KEY = 'userInfo';

export function saveLogin(result: LoginResult) {
  uni.setStorageSync(TOKEN_KEY, result.access_token);
  uni.setStorageSync(USER_KEY, result);
}

export function getToken(): string {
  return (uni.getStorageSync(TOKEN_KEY) as string) || '';
}

export function getUser(): LoginResult | null {
  const info = uni.getStorageSync(USER_KEY);
  return info ? (info as LoginResult) : null;
}

export function clearLogin() {
  uni.removeStorageSync(TOKEN_KEY);
  uni.removeStorageSync(USER_KEY);
}

export function isLoggedIn(): boolean {
  return !!getToken();
}

export function identityLabel(identity?: StoreIdentity): string {
  if (identity === 'merchant') return '商家';
  if (identity === 'store') return '门店';
  if (identity === 'staff') return '店员';
  if (identity === 'employee') return '企业员工';
  return '';
}
