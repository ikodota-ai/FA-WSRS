import { request } from './request';
import type { TableData } from './types';

export interface CommissionSummary {
  pendingFen: number;
  availableFen: number;
  frozenFen: number;
  payingFen: number;
  paidFen: number;
  recoveryOutstandingFen: number;
  withdrawableFen: number;
}

export interface CommissionRecord {
  id: number;
  orderNo?: string;
  uniqueValue?: string;
  productCode?: string;
  productName?: string;
  colorName?: string;
  sizeName?: string;
  amountFen: number;
  deductedFen: number;
  status: string;
  expectedSettleTime?: string;
  paidTime?: string;
  statusReason?: string;
  createTime?: string;
}

export interface CommissionRecovery {
  id: number;
  amountFen: number;
  recoveredFen: number;
  outstandingFen: number;
  status: string;
  createTime?: string;
}

export interface CommissionPayout {
  id: number;
  payoutNo: string;
  channel: string;
  amountFen: number;
  status: string;
  failReason?: string;
  requestTime?: string;
  successTime?: string;
}

export interface CommissionBinding {
  appid?: string;
  configRequired?: boolean;
  bound: boolean;
  bindTime?: string;
}

export function getCommissionSummary(): Promise<CommissionSummary> {
  return request<CommissionSummary>({ url: '/store-api/commission/summary' });
}

export function pageCommissionRecords(query: { pageNum: number; pageSize: number; status?: string }): Promise<TableData<CommissionRecord>> {
  return request<TableData<CommissionRecord>>({ url: '/store-api/commission/records?' + queryString(query) });
}

export function pageCommissionRecoveries(query: { pageNum: number; pageSize: number; status?: string }): Promise<TableData<CommissionRecovery>> {
  return request<TableData<CommissionRecovery>>({ url: '/store-api/commission/recoveries?' + queryString(query) });
}

export function pageCommissionPayouts(query: { pageNum: number; pageSize: number; status?: string }): Promise<TableData<CommissionPayout>> {
  return request<TableData<CommissionPayout>>({ url: '/store-api/commission/payouts?' + queryString(query) });
}

export function getCommissionBinding(): Promise<CommissionBinding> {
  return request<CommissionBinding>({ url: '/store-api/commission/binding' });
}

export function bindCommissionWx(code: string): Promise<void> {
  return request<void>({ url: '/store-api/commission/bind-wx', method: 'POST', data: { code } });
}

function queryString(query: Record<string, any>): string {
  return Object.entries(query)
    .filter(([, value]) => value !== undefined && value !== null && value !== '')
    .map(([key, value]) => key + '=' + encodeURIComponent(String(value)))
    .join('&');
}
