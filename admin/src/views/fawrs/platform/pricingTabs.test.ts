import { describe, expect, it } from 'vitest';
import { pricingTabs, resolveInitialTab } from './pricingTabs';

const ITEM_PERMISSION = 'fawrs:platform:package';
const PERIOD_PERMISSION = 'fawrs:platform:servicePlan';

describe('pricingTabs', () => {
  it('shows both pricing modes to a super administrator', () => {
    expect(pricingTabs(['*:*:*'])).toEqual(['item', 'period']);
  });

  it('keeps item-only and period-only permissions independent', () => {
    expect(pricingTabs([ITEM_PERMISSION])).toEqual(['item']);
    expect(pricingTabs([PERIOD_PERMISSION])).toEqual(['period']);
    expect(pricingTabs([])).toEqual([]);
  });
});

describe('resolveInitialTab', () => {
  it('opens the matching tab for each legacy path', () => {
    expect(resolveInitialTab('/platform/package', undefined, ['item', 'period'])).toBe('item');
    expect(resolveInitialTab('/platform/service-plan', undefined, ['item', 'period'])).toBe('period');
  });

  it('lets a valid tab query override the path', () => {
    expect(resolveInitialTab('/platform/package', 'period', ['item', 'period'])).toBe('period');
  });

  it('falls back to the legacy path when the query is invalid', () => {
    expect(resolveInitialTab('/platform/service-plan', 'unknown', ['item', 'period'])).toBe('period');
  });

  it('never selects a tab that the user cannot access', () => {
    expect(resolveInitialTab('/platform/package', 'period', ['period'])).toBe('period');
    expect(resolveInitialTab('/platform/service-plan', 'item', ['period'])).toBe('period');
    expect(resolveInitialTab('/platform/package', undefined, ['period'])).toBe('period');
    expect(resolveInitialTab('/platform/package', undefined, [])).toBeNull();
  });
});
