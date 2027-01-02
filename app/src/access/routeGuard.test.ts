import test from 'node:test';
import assert from 'node:assert/strict';
import type { LoginResult } from '@/api/types';
import { enforcePageAccess } from './routeGuard';

const staff: LoginResult = {
  access_token: 'token',
  clientId: 'fawrsapp',
  identity: 'staff',
  displayName: '店员'
};

test('allowed page does not toast or redirect', () => {
  let calls = 0;
  const allowed = enforcePageAccess('/pages/sale/scan', staff, {
    showToast: () => calls++,
    reLaunch: () => calls++
  });
  assert.equal(allowed, true);
  assert.equal(calls, 0);
});

test('denied page explains why and relaunches the home page', () => {
  const toasts: string[] = [];
  const redirects: string[] = [];
  const allowed = enforcePageAccess('/pages/org/salesperson', staff, {
    showToast: (title) => toasts.push(title),
    reLaunch: (url) => redirects.push(url)
  });
  assert.equal(allowed, false);
  assert.deepEqual(toasts, ['当前账号无权打开该页面']);
  assert.deepEqual(redirects, ['/pages/index/index']);
});
