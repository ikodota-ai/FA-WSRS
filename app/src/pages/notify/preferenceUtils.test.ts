import test from 'node:test';
import assert from 'node:assert/strict';
import { nextChannels, storePickerOptions, visibleScenes } from './preferenceUtils';

test('channel toggle keeps one canonical order and avoids duplicates', () => {
  assert.deepEqual(nextChannels(['IN_APP'], 'MP_SUBSCRIBE', true), ['IN_APP', 'MP_SUBSCRIBE']);
  assert.deepEqual(nextChannels(['IN_APP', 'MP_SUBSCRIBE'], 'MP_SUBSCRIBE', false), ['IN_APP']);
  assert.deepEqual(nextChannels(['MP_SUBSCRIBE', 'IN_APP'], 'WECHAT_MP', true), [
    'IN_APP',
    'MP_SUBSCRIBE',
    'WECHAT_MP'
  ]);
});

test('planned scenes remain visible but are not editable', () => {
  const rows = visibleScenes([
    { scene: 'sale_reported', configurable: false, enabled: false, channels: [] },
    { scene: 'sales_daily_store', configurable: true, enabled: true, channels: ['IN_APP'] }
  ]);
  assert.equal(rows.length, 2);
  assert.equal(rows[0].editable, false);
  assert.equal(rows[1].editable, true);
});

test('store picker uses stable ids and friendly labels', () => {
  assert.deepEqual(storePickerOptions([
    { id: 12, code: 'S00012', name: '门店甲' },
    { id: 13, code: 'S00013', name: '门店乙' }
  ]), [
    { value: 12, label: '门店甲（S00012）' },
    { value: 13, label: '门店乙（S00013）' }
  ]);
});
