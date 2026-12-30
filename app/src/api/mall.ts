import { request } from './request';
import type { TableData } from './types';

export interface MallOrderItemVO {
  id: number;
  skuId: number;
  barcode: string;
  productCode: string;
  productName: string;
  colorName: string;
  sizeName: string;
  orderedQty: number;
  shippedQty: number;
}

export interface MallOrderVO {
  order: {
    id: number;
    externalOrderNo: string;
    status: string;
    salespersonName?: string;
    storeId?: number;
    externalSaleTime?: string;
  };
  items: MallOrderItemVO[];
  orderedQty: number;
  shippedQty: number;
  remainingQty: number;
}

export interface MallShipResult {
  shipmentId: number;
  shipmentNo: string;
  saleOrderId: number;
  duplicated: boolean;
  exceptionCount?: number;
  orderStatus?: string;
}

export function pageMallOrders(query: {
  warehouseId: number;
  pageNum?: number;
  pageSize?: number;
  status?: string;
  keyword?: string;
}): Promise<TableData<MallOrderVO>> {
  const params = Object.entries({ pageNum: 1, pageSize: 50, ...query })
    .filter(([, value]) => value !== undefined && value !== '')
    .map(([key, value]) => `${key}=${encodeURIComponent(String(value))}`)
    .join('&');
  return request<TableData<MallOrderVO>>({ url: `/store-api/mall/order/page?${params}` });
}

export function getMallOrder(id: number): Promise<MallOrderVO & { storeName?: string }> {
  return request<MallOrderVO & { storeName?: string }>({ url: `/store-api/mall/order/${id}` });
}

export function shipMallOrder(id: number, data: {
  requestId: string;
  warehouseId: number;
  contents: string[];
  override?: boolean;
  overrideReason?: string;
}): Promise<MallShipResult> {
  return request<MallShipResult>({
    url: `/store-api/mall/order/${id}/ship`,
    method: 'POST',
    data
  });
}
