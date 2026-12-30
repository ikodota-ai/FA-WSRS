import request from '@/utils/request';
import { AxiosPromise } from 'axios';

export interface AfterSaleQuery {
  pageNum?: number;
  pageSize?: number;
  returnNo?: string;
  orderNo?: string;
  codeValue?: string;
  storeId?: number;
  merchantId?: number;
  staffId?: number;
  rewardOutcome?: string;
  businessChannel?: string;
  startDate?: string;
  endDate?: string;
}

export interface AfterSaleCodeVO {
  returnId: number;
  returnItemId: number;
  orderId: number;
  orderItemId: number;
  codeId?: number;
  cycleId?: number;
  qty: number;
  uniqueValue?: string;
  returnNo?: string;
  orderNo?: string;
  merchantName?: string;
  storeName?: string;
  productCode?: string;
  productName?: string;
  colorName?: string;
  sizeName?: string;
  cycleNo?: number;
  reportSalespersonId?: number;
  reportSalespersonName?: string;
  cycleStatus?: string;
  rewardOutcome?: string;
  paymentStatus?: string;
  paymentOrderNo?: string;
  returnTime?: string;
  reportTime?: string;
  paymentSuccessTime?: string;
  legacyQuantity?: boolean;
  reactivatable?: boolean;
}

export interface AfterSaleOrderVO {
  id: number;
  orderId: number;
  returnNo: string;
  orderNo: string;
  merchantId?: number;
  merchantName?: string;
  storeId?: number;
  storeName?: string;
  businessChannel?: string;
  operatorName?: string;
  type: string;
  totalQty: number;
  totalAmount: number;
  reason?: string;
  createTime: string;
  codeCount: number;
  legacyQuantity: boolean;
  codes: AfterSaleCodeVO[];
}

export function listAfterSale(query: AfterSaleQuery): AxiosPromise<AfterSaleOrderVO[]> {
  return request({ url: '/fawrs/after-sale/list', method: 'get', params: query });
}

export function getAfterSale(returnId: number): AxiosPromise<any> {
  return request({ url: `/fawrs/after-sale/${returnId}`, method: 'get' });
}

export function reactivateAfterSaleCode(data: { codeId: number; reason: string }) {
  return request({ url: '/fawrs/after-sale/reactivate', method: 'post', data });
}
