import request from '@/utils/request';
import { AxiosPromise } from 'axios';
import { PageQuery } from './types';

export interface QrcodeRecordQuery {
  activityId?: number;
  codeId?: number;
  keyword?: string;
  merchantId?: number;
  storeId?: number;
  startTime?: string;
  endTime?: string;
}

export interface QrcodeCodeRecordQuery extends QrcodeRecordQuery {
  batchId?: number;
  codeKind?: 'TRACE' | 'ITEM';
  status?: string;
}

export interface QrcodeScanRecordQuery extends QrcodeRecordQuery {
  scene?: string;
  result?: string;
}

export interface QrcodeClaimRecordQuery extends QrcodeRecordQuery {
  status?: string;
  channel?: string;
}

export interface QrcodePaymentRecordQuery extends QrcodeRecordQuery {
  status?: string;
  mchBillNo?: string;
  failCode?: string;
}

export interface QrcodeCodeRecord {
  id: number;
  traceCode: string;
  itemCode?: string;
  barcode?: string;
  brand?: string;
  productCode?: string;
  productName?: string;
  colorName?: string;
  sizeName?: string;
  retailPrice?: number;
  activityId?: number;
  activityName?: string;
  batchId?: number;
  batchName?: string;
  status: string;
  displayStatus?: string;
  displayStatusText?: string;
  merchantId?: number;
  merchantName?: string;
  storeId?: number;
  storeName?: string;
  reportOrderNo?: string;
  reportTime?: string;
  reportOperatorName?: string;
  claimSalespersonId?: number;
  claimSalespersonName?: string;
  claimOwnerSource?: string;
  claimOwnerAssignedTime?: string;
  returnFlag?: string;
  returnTime?: string;
  returnOrderNo?: string;
  claimAmount?: number;
  claimTime?: string;
  channelOrderNo?: string;
  createTime?: string;
}

export interface QrcodeScanRecord {
  id: number;
  time: string;
  codeId?: number;
  traceCode?: string;
  activityId?: number;
  scene: string;
  result: string;
  reason?: string;
  scannerType?: string;
  scannerIdMasked?: string;
  ip?: string;
  userAgent?: string;
  merchantId?: number;
  merchantName?: string;
  storeId?: number;
  storeName?: string;
}

export interface QrcodeClaimRecord {
  id: number;
  time: string;
  codeId: number;
  traceCode: string;
  activityId?: number;
  activityName?: string;
  externalUseridMasked?: string;
  amountFen: number;
  amountYuan?: number;
  prizeId?: number;
  prizeName?: string;
  channel: string;
  channelOrderNo?: string;
  status: string;
  statusText?: string;
  failReason?: string;
  merchantName?: string;
  storeName?: string;
}

export interface QrcodePaymentRecord {
  id: number;
  mchBillNo?: string;
  codeId: number;
  traceCode?: string;
  activityId?: number;
  activityName?: string;
  bindId?: number;
  externalUseridMasked?: string;
  amountFen: number;
  amountYuan?: number;
  prizeId?: number;
  prizeName?: string;
  channel: string;
  mchId?: string;
  appid?: string;
  transferMode?: string;
  channelStatus?: string;
  packageInfoPresent?: boolean;
  status: 'PROCESSING' | 'UNKNOWN' | 'SUCCESS' | 'FAILED' | string;
  statusText?: string;
  channelOrderNo?: string;
  failCode?: string;
  failReason?: string;
  queryCount?: number;
  lastQueryTime?: string;
  nextQueryTime?: string;
  requestTime?: string;
  createTime?: string;
  successTime?: string;
  merchantId?: number;
  merchantName?: string;
  storeId?: number;
  storeName?: string;
}

export interface QrcodeCodeDetail {
  code: QrcodeCodeRecord;
  product: Record<string, any>;
  saleOrder?: Record<string, any>;
  merchant?: Record<string, any>;
  store?: Record<string, any>;
  scanLogs: Record<string, any>[];
  bindings: Record<string, any>[];
  claimLogs: Record<string, any>[];
  claimOwnerLogs: QrcodeClaimOwnerLog[];
  locationRecords: QrcodeLocationRecord[];
  timeline: { time: string; event: string; title: string; detail?: string }[];
  paymentOrders: QrcodePaymentRecord[];
}

export interface QrcodeLocationRecord {
  id: number;
  cycleId?: number;
  bindId?: number;
  customerId?: number;
  status: 'AUTHORIZED' | 'DENIED' | 'TIMEOUT' | 'UNSUPPORTED' | string;
  latitude?: number | null;
  longitude?: number | null;
  accuracyM?: number | null;
  failReason?: string | null;
  ip?: string | null;
  userAgent?: string | null;
  createTime?: string;
}

export interface QrcodeClaimOwnerLog {
  id: number;
  codeId: number;
  reportOrderNo?: string;
  oldSalespersonId?: number;
  newSalespersonId?: number;
  ownerSource?: string;
  changeReason: string;
  operatorName?: string;
  traceNo?: string;
  createTime?: string;
  oldSalespersonName?: string;
  newSalespersonName?: string;
}

export type QrcodeIdentityType = 'claim' | 'payment' | 'bind';

export interface QrcodeCustomerIdentity {
  externalUserid?: string;
  nickname?: string;
  remark?: string;
  contactUserid?: string;
  relationStatus?: string;
  lastSeenTime?: string;
  identitySaved: boolean;
  message?: string;
}

export function pageCodeRecords(query: QrcodeCodeRecordQuery & PageQuery) {
  return request({ url: '/fawrs/qrcode/record/code/page', method: 'get', params: query });
}

export function pageScanRecords(query: QrcodeScanRecordQuery & PageQuery) {
  return request({ url: '/fawrs/qrcode/record/scan/page', method: 'get', params: query });
}

export function pageClaimRecords(query: QrcodeClaimRecordQuery & PageQuery) {
  return request({ url: '/fawrs/qrcode/record/claim/page', method: 'get', params: query });
}

export function pagePaymentRecords(query: QrcodePaymentRecordQuery & PageQuery) {
  return request({ url: '/fawrs/qrcode/payment/page', method: 'get', params: query });
}

export function syncPaymentRecord(id: number): AxiosPromise<QrcodePaymentRecord> {
  return request({ url: `/fawrs/qrcode/payment/${id}/sync`, method: 'post' });
}

export function getCodeRecord(id: number): AxiosPromise<QrcodeCodeDetail> {
  return request({ url: `/fawrs/qrcode/record/code/${id}`, method: 'get' });
}

export function reassignClaimOwner(data: {
  codeIds?: number[];
  reportOrderNo?: string;
  claimSalespersonId: number;
  reason: string;
}) {
  return request({ url: '/fawrs/qrcode/record/claim-owner/batch', method: 'post', data });
}

export function getCustomerIdentity(type: QrcodeIdentityType, recordId: number): AxiosPromise<QrcodeCustomerIdentity> {
  return request({ url: '/fawrs/qrcode/record/identity', method: 'get', params: { type, recordId } });
}

export function codeRecordExportUrl(query: QrcodeCodeRecordQuery): string {
  return exportUrl('/fawrs/qrcode/record/code/export', query);
}

export function scanRecordExportUrl(query: QrcodeScanRecordQuery): string {
  return exportUrl('/fawrs/qrcode/record/scan/export', query);
}

export function claimRecordExportUrl(query: QrcodeClaimRecordQuery): string {
  return exportUrl('/fawrs/qrcode/record/claim/export', query);
}

export function paymentRecordExportUrl(query: QrcodePaymentRecordQuery): string {
  return exportUrl('/fawrs/qrcode/payment/export', query);
}

function exportUrl(path: string, query: Record<string, any>): string {
  const params = new URLSearchParams();
  Object.entries(query).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') {
      params.append(key, String(value));
    }
  });
  const suffix = params.toString();
  return `${path}${suffix ? `?${suffix}` : ''}`;
}
