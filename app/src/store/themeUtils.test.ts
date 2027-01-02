import test from 'node:test';
import assert from 'node:assert/strict';
import { normalizeTemplate, templateOption, themeRootStyle, TEMPLATE_OPTIONS } from './themeUtils';

test('unknown and missing templates always fall back to workshop', () => {
  assert.equal(normalizeTemplate(undefined), 'TAG_WORKSHOP');
  assert.equal(normalizeTemplate(''), 'TAG_WORKSHOP');
  assert.equal(normalizeTemplate('custom-css'), 'TAG_WORKSHOP');
  assert.equal(normalizeTemplate('night_fulfillment'), 'NIGHT_FULFILLMENT');
});

test('all built-in templates expose display metadata and navigation colors', () => {
  assert.equal(TEMPLATE_OPTIONS.length, 3);
  for (const value of ['TAG_WORKSHOP', 'NIGHT_FULFILLMENT', 'SOFT_RETAIL'] as const) {
    const option = templateOption(value);
    assert.ok(option.label);
    assert.ok(option.navigationBarBackgroundColor);
    assert.ok(option.navigationBarFrontColor === '#000000' || option.navigationBarFrontColor === '#ffffff');
  }
});

test('root style carries an explicit foreground color for inherited page text', () => {
  assert.equal(themeRootStyle('NIGHT_FULFILLMENT').color, '#edf7ef');
  assert.equal(themeRootStyle('SOFT_RETAIL').color, '#1b2340');
});
