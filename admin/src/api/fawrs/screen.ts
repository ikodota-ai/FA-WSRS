import request from '@/utils/request';
import { AxiosPromise } from 'axios';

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

export interface ScreenStats {
  today: ScreenKpi;
  total: ScreenKpi;
  storeCount: number;
  provinceAgg: ScreenProvince[];
  storeTop: ScreenStoreTop[];
  productTop: ScreenProductTop[];
  recentOrders: ScreenRecentOrder[];
}

// 企业销售大屏实时聚合（5s 缓存）
export function getScreenStats(): AxiosPromise<ScreenStats> {
  return request({
    url: '/fawrs/screen/stats',
    method: 'get'
  });
}
