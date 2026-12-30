export interface WarehouseCartItem {
  uniqueValue: string;
  rawContent: string;
  skuId?: number;
  productName?: string;
  colorName?: string;
  sizeName?: string;
  scannedAt: string;
}

export interface WarehouseCartStorage {
  getStorageSync(key: string): unknown;
  setStorageSync(key: string, value: unknown): void;
  removeStorageSync(key: string): void;
}

export type AddCartResult =
  | { status: 'added'; items: WarehouseCartItem[] }
  | { status: 'duplicate'; items: WarehouseCartItem[] };

export function cartStorageKey(
  tenantId: string | undefined,
  accountKey: string | number | undefined,
  warehouseId: number
): string {
  return `warehouse-cart:${tenantId || 'unknown'}:${accountKey || 'unknown'}:${warehouseId}`;
}

export function addWarehouseCode(items: WarehouseCartItem[], item: WarehouseCartItem): AddCartResult {
  if (items.some((current) => current.uniqueValue === item.uniqueValue)) {
    return { status: 'duplicate', items };
  }
  return { status: 'added', items: [...items, item] };
}

export function removeWarehouseCode(items: WarehouseCartItem[], uniqueValue: string): WarehouseCartItem[] {
  return items.filter((item) => item.uniqueValue !== uniqueValue);
}

export function loadWarehouseCart(storage: WarehouseCartStorage, key: string): WarehouseCartItem[] {
  const value = storage.getStorageSync(key);
  if (!Array.isArray(value)) return [];
  return value.filter((item): item is WarehouseCartItem =>
    !!item && typeof item.uniqueValue === 'string' && typeof item.rawContent === 'string');
}

export function saveWarehouseCart(storage: WarehouseCartStorage, key: string, items: WarehouseCartItem[]): void {
  storage.setStorageSync(key, items);
}

export function clearWarehouseCart(storage: WarehouseCartStorage, key: string): void {
  storage.removeStorageSync(key);
}
