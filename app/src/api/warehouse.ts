import { request } from './request';
import type {
  ReturnResult,
  SaleDetail,
  TableData,
  WarehouseReturnScanResult,
  WarehouseScanResult,
  WarehouseShipResult,
  StoreOption,
  SaleOrderVO
} from './types';

export function getWarehouseOptions(): Promise<StoreOption[]> {
  return request<StoreOption[]>({ url: '/store-api/warehouse/options' });
}

export function scanWarehouseCode(warehouseId: number, content: string): Promise<WarehouseScanResult> {
  return request<WarehouseScanResult>({
    url: '/store-api/warehouse/scan',
    method: 'POST',
    data: { warehouseId, content }
  });
}

export function shipWarehouse(data: {
  requestId: string;
  warehouseId: number;
  contents: string[];
}): Promise<WarehouseShipResult> {
  return request<WarehouseShipResult>({ url: '/store-api/warehouse/ship', method: 'POST', data });
}

export function scanWarehouseReturn(warehouseId: number, content: string): Promise<WarehouseReturnScanResult> {
  return request<WarehouseReturnScanResult>({
    url: '/store-api/warehouse/return/scan',
    method: 'POST',
    data: { warehouseId, content }
  });
}

export function submitWarehouseReturn(data: {
  requestId: string;
  warehouseId: number;
  orderId: number;
  reason: string;
  type?: 'partial';
  items: Array<{ orderItemId: number; qty: number; traceCodes: string[] }>;
}): Promise<ReturnResult> {
  return request<ReturnResult>({ url: '/store-api/warehouse/return', method: 'POST', data });
}

export interface WarehouseOrderQuery {
  warehouseId: number;
  pageNum: number;
  pageSize: number;
  startDate?: string;
  endDate?: string;
  status?: string;
  keyword?: string;
}

export function pageWarehouseOrders(query: WarehouseOrderQuery): Promise<TableData<SaleOrderVO>> {
  const params = Object.entries(query)
    .filter(([, value]) => value !== undefined && value !== '')
    .map(([key, value]) => `${key}=${encodeURIComponent(String(value))}`)
    .join('&');
  return request<TableData<SaleOrderVO>>({ url: `/store-api/warehouse/order/page?${params}` });
}

export function getWarehouseOrderDetail(id: number): Promise<SaleDetail> {
  return request<SaleDetail>({ url: `/store-api/warehouse/order/${id}` });
}
