import test from 'node:test';
import assert from 'node:assert/strict';
import { messageBusinessUrl } from './messageNavigation';

test('risk inbox messages open native detail only for employees with numeric biz id', () => {
  assert.equal(messageBusinessUrl({ scene: 'risk_alert', bizId: '201' }, 'employee'),
    '/pages/risk/detail?id=201');
  assert.equal(messageBusinessUrl({ scene: 'risk_alert', bizId: 202 }, 'employee'),
    '/pages/risk/detail?id=202');
  assert.equal(messageBusinessUrl({ scene: 'risk_alert', bizId: '201?x=1' }, 'employee'), '');
  assert.equal(messageBusinessUrl({ scene: 'risk_alert', bizId: '201' }, 'staff'), '');
});

test('ordinary messages keep only safe application page links', () => {
  assert.equal(messageBusinessUrl({ scene: 'commission', link: '/pages/commission/index' }, 'staff'),
    '/pages/commission/index');
  assert.equal(messageBusinessUrl({ scene: 'manual', link: 'https://evil.example' }, 'employee'), '');
});
