import { request } from './request';
import type {
  BarcodeResolve,
  ReturnCodeResolve,
  ReturnResult,
  SaleDetail,
  SaleOrderVO,
  SubmitResult,
  TableData
} from './types';

/** 条码解析（扫码即显商品信息） */
export function resolveBarcode(barcode: string): Promise<BarcodeResolve> {
  return request<BarcodeResolve>({ url: '/store-api/sale/resolve/' + encodeURIComponent(barcode) });
}

/** 扫码解析分流（普通条码 / 活码URL；活码验签+状态检查，命中返回商品快照+唯一值） */
export function scanContent(content: string): Promise<BarcodeResolve> {
  return request<BarcodeResolve>({ url: '/store-api/sale/scan', method: 'POST', data: { content } });
}

export interface SubmitItem {
  barcode?: string;
  skuId?: number;
  qty: number;
  /** 溯源码列表（一物一码；数量须=qty） */
  traceCodes?: string[];
  /** 旧版客户端兼容字段，与 traceCodes 保持一致 */
  uniqueValues?: string[];
  /** OCR 草稿字段（条码未建档时兜底建档） */
  productCode?: string;
  productName?: string;
  colorName?: string;
  sizeName?: string;
  retailPrice?: string;
  ocrImage?: string;
}

export interface SubmitSaleOptions {
  /** 本次销售业绩归属店员，可多选，与领奖归属独立 */
  salespersonIds?: number[];
  /** 商家代报时必选；门店/店员由服务端按登录态确定 */
  storeId?: number;
  /** 本次领奖归属；不传时店长使用账号默认，商家/未配置店长默认则为空 */
  claimSalespersonId?: number;
}

/** 报销售提交（requestId 幂等） */
export function submitSale(requestId: string, source: string, items: SubmitItem[], options: SubmitSaleOptions = {}): Promise<SubmitResult> {
  return request<SubmitResult>({
    url: '/store-api/sale/submit',
    method: 'POST',
    data: { requestId, source, items, ...options }
  });
}

export interface ReturnItemInput {
  orderItemId: number;
  qty: number;
  traceCodes?: string[];
}

/** 退货扫码校验（只校验并回显，不改变码状态） */
export function scanReturnCode(orderId: number, content: string): Promise<ReturnCodeResolve> {
  return request<ReturnCodeResolve>({
    url: '/store-api/sale/return/scan',
    method: 'POST',
    data: { orderId, content }
  });
}

/** 退货/作废（requestId 幂等；type: partial 部分退 / void 整单作废） */
export function submitReturn(
  requestId: string,
  orderId: number,
  type: 'partial' | 'void',
  reason: string,
  items?: ReturnItemInput[]
): Promise<ReturnResult> {
  return request<ReturnResult>({
    url: '/store-api/sale/return',
    method: 'POST',
    data: { requestId, orderId, type, reason, items }
  });
}

export interface SalePageQuery {
  pageNum: number;
  pageSize: number;
  startDate?: string;
  endDate?: string;
  status?: string;
}

/** 分页查单 */
export function pageSale(query: SalePageQuery): Promise<TableData<SaleOrderVO>> {
  const params = Object.entries(query)
    .filter(([, v]) => v !== undefined && v !== '')
    .map(([k, v]) => k + '=' + encodeURIComponent(String(v)))
    .join('&');
  return request<TableData<SaleOrderVO>>({ url: '/store-api/sale/page?' + params });
}

/** 单据详情 */
export function getSaleDetail(id: number): Promise<SaleDetail> {
  return request<SaleDetail>({ url: '/store-api/sale/' + id });
}
