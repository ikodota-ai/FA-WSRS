const CHANNEL_ORDER = ['IN_APP', 'MP_SUBSCRIBE', 'WECHAT_MP', 'SMS'];

export interface StoreOption {
  id: number;
  code?: string;
  name?: string;
}

export function nextChannels(current: string[], channel: string, checked: boolean): string[] {
  const selected = new Set(current || []);
  if (checked) selected.add(channel);
  else selected.delete(channel);
  return [...selected].sort((left, right) => {
    const leftIndex = CHANNEL_ORDER.indexOf(left);
    const rightIndex = CHANNEL_ORDER.indexOf(right);
    return (leftIndex < 0 ? CHANNEL_ORDER.length : leftIndex) - (rightIndex < 0 ? CHANNEL_ORDER.length : rightIndex);
  });
}

export function visibleScenes<T extends { configurable: boolean }>(rows: T[]): Array<T & { editable: boolean }> {
  return (rows || []).map((row) => ({ ...row, editable: row.configurable }));
}

export function storePickerOptions(stores: StoreOption[]): Array<{ value: number; label: string }> {
  return (stores || []).map((store) => ({
    value: store.id,
    label: store.code ? `${store.name || store.code}（${store.code}）` : store.name || `门店 #${store.id}`
  }));
}
