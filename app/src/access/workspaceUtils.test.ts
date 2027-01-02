import test from 'node:test';
import assert from 'node:assert/strict';
import {
  enterpriseRecordLinks,
  defaultIdentityForWorkspace,
  identitiesForWorkspace,
  normalizeWorkspace,
  recordPageTitle,
  workspaceForIdentity
} from './workspaceUtils';

test('workspace defaults to merchant and rejects unknown cached values', () => {
  assert.equal(normalizeWorkspace(null), 'merchant');
  assert.equal(normalizeWorkspace(''), 'merchant');
  assert.equal(normalizeWorkspace('enterprise'), 'enterprise');
  assert.equal(normalizeWorkspace('admin'), 'merchant');
});

test('each workspace exposes only its own login identities', () => {
  assert.deepEqual(identitiesForWorkspace('merchant'), ['merchant', 'store', 'staff']);
  assert.deepEqual(identitiesForWorkspace('enterprise'), ['employee']);
  assert.equal(defaultIdentityForWorkspace('merchant'), 'store');
  assert.equal(defaultIdentityForWorkspace('enterprise'), 'employee');
});

test('server identity corrects the remembered workspace', () => {
  assert.equal(workspaceForIdentity('employee'), 'enterprise');
  assert.equal(workspaceForIdentity('staff'), 'merchant');
});

test('record page title follows the corrected workspace identity', () => {
  assert.equal(recordPageTitle('employee'), '记录与待办');
  assert.equal(recordPageTitle('merchant'), '销售单据');
  assert.equal(recordPageTitle(undefined), '销售单据');
});

test('enterprise record hub never depends on warehouse permission', () => {
  const links = enterpriseRecordLinks([]);
  assert.deepEqual(links.map((item) => item.key), ['risk', 'messages']);
  assert.equal(links.some((item) => item.url.includes('warehouse')), false);
});

test('enterprise record links are granted by matching permissions and wildcards', () => {
  const links = enterpriseRecordLinks(['fawrs:warehouse:ship', 'fawrs:mallOrder:list', 'fawrs:appearance:edit']);
  assert.deepEqual(links.map((item) => item.key),
    ['risk', 'warehouse-orders', 'mall-orders', 'appearance', 'messages']);

  const all = enterpriseRecordLinks(['*:*:*']);
  assert.equal(all.length, 5);
});
