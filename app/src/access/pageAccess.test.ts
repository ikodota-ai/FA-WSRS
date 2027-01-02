import test from 'node:test';
import assert from 'node:assert/strict';
import type { LoginResult } from '@/api/types';
import { normalizePagePath, resolvePageAccess } from './pageAccess';

function user(patch: Partial<LoginResult> = {}): LoginResult {
  return {
    access_token: 'token',
    clientId: 'fawrsapp',
    identity: 'staff',
    displayName: '测试用户',
    permissions: [],
    ...patch
  };
}

test('normalizes page routes from navigation urls', () => {
  assert.equal(normalizePagePath('/pages/warehouse/ship?warehouseId=1'), 'pages/warehouse/ship');
  assert.equal(normalizePagePath('/h5/#/pages/sale/scan'), 'pages/sale/scan');
});

test('public pages do not require login', () => {
  assert.equal(resolvePageAccess(null, '/pages/login/index').allowed, true);
  assert.equal(resolvePageAccess(null, '/pages/my/privacy').allowed, true);
});

test('unknown application pages still require login', () => {
  const decision = resolvePageAccess(null, '/pages/future/index');
  assert.equal(decision.allowed, false);
  assert.equal(decision.redirect, '/pages/login/index');
});

test('sale reporting is limited to merchant store and staff identities', () => {
  for (const identity of ['merchant', 'store', 'staff'] as const) {
    assert.equal(resolvePageAccess(user({ identity }), '/pages/sale/scan').allowed, true);
    assert.equal(resolvePageAccess(user({ identity }), '/pages/sale/ocr').allowed, true);
  }

  const employee = resolvePageAccess(user({ identity: 'employee' }), '/pages/sale/scan');
  assert.equal(employee.allowed, false);
  assert.equal(employee.redirect, '/pages/index/index');
});

test('sale detail cannot be opened by warehouse employees', () => {
  assert.equal(resolvePageAccess(user({ identity: 'staff' }), '/pages/sale/detail?id=77').allowed, true);
  assert.equal(resolvePageAccess(user({ identity: 'employee' }), '/pages/sale/detail?id=77').allowed, false);
});

test('salesperson management is only available to store accounts', () => {
  assert.equal(resolvePageAccess(user({ identity: 'store' }), '/pages/org/salesperson').allowed, true);
  assert.equal(resolvePageAccess(user({ identity: 'merchant' }), '/pages/org/salesperson').allowed, false);
  assert.equal(resolvePageAccess(user({ identity: 'employee' }), '/pages/org/salesperson').allowed, false);
});

test('commission page is only available to staff accounts', () => {
  assert.equal(resolvePageAccess(user(), '/pages/commission/index').allowed, true);
  assert.equal(resolvePageAccess(user({ identity: 'store' }), '/pages/commission/index').allowed, false);
});

test('warehouse pages require employee identity and matching permissions', () => {
  const shipPath = '/pages/warehouse/ship';
  assert.equal(resolvePageAccess(user({ identity: 'store' }), shipPath).allowed, false);
  assert.equal(resolvePageAccess(user({ identity: 'employee' }), shipPath).allowed, false);

  const shipper = user({ identity: 'employee', permissions: ['fawrs:warehouse:ship'] });
  assert.equal(resolvePageAccess(shipper, shipPath).allowed, true);
  assert.equal(resolvePageAccess(shipper, '/pages/warehouse/return').allowed, false);

  const receiver = user({ identity: 'employee', permissions: ['fawrs:warehouse:return'] });
  assert.equal(resolvePageAccess(receiver, '/pages/warehouse/return').allowed, true);
});

test('warehouse order history accepts ship or return permission', () => {
  const path = '/pages/warehouse/orders';
  assert.equal(resolvePageAccess(user({ identity: 'employee' }), path).allowed, false);
  assert.equal(resolvePageAccess(user({
    identity: 'employee', permissions: ['fawrs:warehouse:return']
  }), path).allowed, true);
  assert.equal(resolvePageAccess(user({
    identity: 'employee', permissions: ['fawrs:warehouse:ship']
  }), path).allowed, true);
});

test('mall order picking requires list permission and wildcard works', () => {
  const path = '/pages/warehouse/mall-orders';
  assert.equal(resolvePageAccess(user({
    identity: 'employee', permissions: ['fawrs:warehouse:ship']
  }), path).allowed, false);
  assert.equal(resolvePageAccess(user({
    identity: 'employee', permissions: ['fawrs:mallOrder:list']
  }), path).allowed, true);
  assert.equal(resolvePageAccess(user({
    identity: 'employee', permissions: ['*:*:*']
  }), path).allowed, true);
});

test('mobile risk pages are available to enterprise employees for recipient authorization', () => {
  assert.equal(resolvePageAccess(user({ identity: 'staff' }), '/pages/risk/list').allowed, false);
  assert.equal(resolvePageAccess(user({ identity: 'employee' }), '/pages/risk/list').allowed, true);
  assert.equal(resolvePageAccess(user({ identity: 'employee' }), '/pages/risk/detail?id=201').allowed, true);
});

test('appearance settings require the explicit edit permission', () => {
  assert.equal(resolvePageAccess(user({ identity: 'employee' }), '/pages/appearance/index').allowed, false);
  assert.equal(resolvePageAccess(user({
    identity: 'employee', permissions: ['fawrs:appearance:edit']
  }), '/pages/appearance/index').allowed, true);
  assert.equal(resolvePageAccess(user({
    identity: 'staff', permissions: ['fawrs:appearance:edit']
  }), '/pages/appearance/index').allowed, false);
});
