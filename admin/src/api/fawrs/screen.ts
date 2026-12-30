import request from '@/utils/request';
import { AxiosPromise } from 'axios';

export type ScreenChannel = 'ALL' | 'STORE' | 'WAREHOUSE' | 'MALL';
export type ScreenDirection = 'ALL' | 'SALE' | 'RETURN' | 'IMPORT';

export interface ScreenKpi {
  orderCount: number;
  netQty: number;
  totalAmount: string;
}

export interface ScreenProvince {
  name: string;
  value: number;
}

export interface ScreenStoreTop {
  storeName: string;
  orgId: number;
  orgType: 'STORE' | 'WAREHOUSE';
  channel: Exclude<ScreenChannel, 'ALL'>;
  netQty: number;
  amount: string;
  orderCount: number;
}

export interface ScreenProductTop {
  productCode: string;
  productName: string;
  netQty: number;
}

export interface ScreenRecentOrder {
  id: number;
  orderNo: string;
  storeName: string;
  totalQty: number;
  totalAmount: string;
  source: string;
  createTime: string;
}

export interface ScreenTrendPoint {
  bizDate: string;
  orderCount: number;
  netQty: number;
  totalAmount: string;
}

export interface ScreenSourceAgg {
  channel: Exclude<ScreenChannel, 'ALL'>;
  orderCount: number;
  netQty: number;
  totalAmount: string;
}

export interface ScreenStats {
  channel: ScreenChannel;
  today: ScreenKpi;
  total: ScreenKpi;
  storeCount: number;
  warehouseCount: number;
  provinceAgg: ScreenProvince[];
  storeTop: ScreenStoreTop[];
  productTop: ScreenProductTop[];
  recentOrders: ScreenRecentOrder[];
  trend7d: ScreenTrendPoint[];
  sourceAgg: ScreenSourceAgg[];
}

export interface ScreenEvent {
  eventKey: string;
  eventType: string;
  channel: Exclude<ScreenChannel, 'ALL'>;
  direction: Exclude<ScreenDirection, 'ALL'>;
  orderNo: string | null;
  returnNo: string | null;
  externalOrderNo: string | null;
  orderId: number | null;
  orgName: string | null;
  warehouseId: number | null;
  warehouseName: string | null;
  operatorName: string | null;
  productSummary: string | null;
  qty: number;
  totalAmount: string | null;
  createTime: string;
}

export interface ScreenEventQuery {
  channel?: ScreenChannel;
  limit?: number;
  direction?: ScreenDirection;
}

export function getScreenStats(channel: ScreenChannel = 'ALL'): AxiosPromise<ScreenStats> {
  return request({
    url: '/fawrs/screen/stats',
    method: 'get',
    params: { channel }
  });
}

export function getScreenEvents(params: ScreenEventQuery): AxiosPromise<ScreenEvent[]> {
  return request({
    url: '/fawrs/screen/events',
    method: 'get',
    params
  });
}
