import request from '@/utils/request';
import { AxiosPromise } from 'axios';

export interface CommissionRecordVO {
  id: number;
  cycleId: number;
  orderId: number;
  orderNo?: string;
  uniqueValue?: string;
  salespersonId: number;
  salespersonName?: string;
  merchantName?: string;
  storeName?: string;
  productCode?: string;
  productName?: string;
  colorName?: string;
  sizeName?: string;
  barcode?: string;
  tagPrice?: number;
  rate?: number;
  amountFen: number;
  deductedFen: number;
  status: string;
  expectedSettleTime?: string;
  availableTime?: string;
  paidTime?: string;
  statusReason?: string;
  createTime?: string;
}

export interface CommissionRecoveryVO {
  id: number;
  commissionId: number;
  cycleId: number;
  salespersonId: number;
  salespersonName?: string;
  amountFen: number;
  recoveredFen: number;
  outstandingFen: number;
  status: string;
  createTime?: string;
}

export interface CommissionPayoutVO {
  id: number;
  payoutNo: string;
  requestNo: string;
  salespersonId: number;
  salespersonName?: string;
  channel: string;
  amountFen: number;
  status: string;
  appid?: string;
  mchId?: string;
  channelOrderNo?: string;
  failCode?: string;
  failReason?: string;
  queryCount?: number;
  nextQueryTime?: string;
  requestTime?: string;
  successTime?: string;
  transactionNo?: string;
  voucherUrl?: string;
  operatorName?: string;
  createTime?: string;
}

export interface CommissionConfigVO {
  id?: number;
  enabled: string;
  rate: number;
  settleDays: number;
  channels: string;
  wxSceneId?: string;
  wxSceneReport?: string;
}

export interface CommissionBalanceVO {
  pendingFen: number;
  availableFen: number;
  frozenFen: number;
  payingFen: number;
  paidFen: number;
  recoveryOutstandingFen: number;
  withdrawableFen: number;
}

export interface StaffOptionVO {
  id: number;
  name: string;
  storeId?: number;
}

export interface CommissionPayoutBody {
  salespersonId: number;
  commissionIds: number[];
  channel: string;
  requestNo: string;
  transactionNo?: string;
  voucherUrl?: string;
  remark?: string;
  paidTime?: string;
}

export interface OfflineRecoveryBody {
  amountFen: number;
  requestNo: string;
  transactionNo?: string;
  voucherUrl?: string;
  remark?: string;
}

export function listCommissionRecords(params: Record<string, any>): AxiosPromise<CommissionRecordVO[]> {
  return request({ url: '/fawrs/commission/records', method: 'get', params });
}

export function listCommissionRecoveries(params: Record<string, any>): AxiosPromise<CommissionRecoveryVO[]> {
  return request({ url: '/fawrs/commission/recoveries', method: 'get', params });
}

export function listCommissionPayouts(params: Record<string, any>): AxiosPromise<CommissionPayoutVO[]> {
  return request({ url: '/fawrs/commission/payouts', method: 'get', params });
}

export function listCommissionStaffOptions(): AxiosPromise<StaffOptionVO[]> {
  return request({ url: '/fawrs/commission/staff-options', method: 'get' });
}

export function getCommissionBalance(salespersonId: number): AxiosPromise<CommissionBalanceVO> {
  return request({ url: '/fawrs/commission/balance', method: 'get', params: { salespersonId } });
}

export function getCommissionConfig(): AxiosPromise<CommissionConfigVO> {
  return request({ url: '/fawrs/commission/config', method: 'get' });
}

export function saveCommissionConfig(data: CommissionConfigVO) {
  return request({ url: '/fawrs/commission/config', method: 'put', data });
}

export function createOfflinePayout(data: CommissionPayoutBody): AxiosPromise<CommissionPayoutVO> {
  return request({ url: '/fawrs/commission/payouts/offline', method: 'post', data });
}

export function createWxPayout(data: CommissionPayoutBody): AxiosPromise<CommissionPayoutVO> {
  return request({ url: '/fawrs/commission/payouts/wx', method: 'post', data });
}

export function syncCommissionPayout(id: number): AxiosPromise<CommissionPayoutVO> {
  return request({ url: `/fawrs/commission/payouts/${id}/sync`, method: 'post' });
}

export function createOfflineRecovery(id: number, data: OfflineRecoveryBody) {
  return request({ url: `/fawrs/commission/recoveries/${id}/offline`, method: 'post', data });
}
