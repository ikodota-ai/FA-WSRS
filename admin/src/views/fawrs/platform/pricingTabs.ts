export type PricingTab = 'item' | 'period';

const ITEM_PERMISSION = 'fawrs:platform:package';
const PERIOD_PERMISSION = 'fawrs:platform:servicePlan';
const ALL_PERMISSION = '*:*:*';

export function pricingTabs(permissions: string[]): PricingTab[] {
  const all = permissions.includes(ALL_PERMISSION);
  const tabs: PricingTab[] = [];
  if (all || permissions.includes(ITEM_PERMISSION)) {
    tabs.push('item');
  }
  if (all || permissions.includes(PERIOD_PERMISSION)) {
    tabs.push('period');
  }
  return tabs;
}

export function resolveInitialTab(path: string, queryTab: unknown, available: PricingTab[]): PricingTab | null {
  if (available.length === 0) {
    return null;
  }
  const preferred: PricingTab = queryTab === 'item' || queryTab === 'period' ? queryTab : path.includes('service-plan') ? 'period' : 'item';
  return available.includes(preferred) ? preferred : available[0];
}
