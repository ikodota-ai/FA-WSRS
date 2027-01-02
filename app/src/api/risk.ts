import { request } from './request';
import type { TableData } from './types';

export interface RiskAlert {
  id: number;
  type: 'CODE' | 'STAFF' | 'STORE' | string;
  targetName?: string;
  status: 'OPEN' | 'RELEASED' | string;
  thresholdCount?: number;
  triggerCount?: number;
  actions?: string;
  createTime?: string;
  releaseTime?: string;
  releaseReason?: string;
  releaseOperatorName?: string;
}

export interface RiskEvent {
  id: number;
  uniqueValue?: string;
  returnNo?: string;
  orderNo?: string;
  storeName?: string;
  staffName?: string;
  merchantName?: string;
  occurredTime?: string;
  reason?: string;
}

export interface RiskAction {
  id: number;
  action?: string;
  detail?: string;
  operatorName?: string;
  createTime?: string;
}

export interface RiskDelivery {
  id: number;
  channel?: string;
  target?: string;
  status?: string;
  error?: string;
  createTime?: string;
}

export interface RiskDetail {
  alert: RiskAlert;
  events: RiskEvent[];
  actions: RiskAction[];
  deliveries: RiskDelivery[];
  canHandle: boolean;
}

export function pageRiskAlerts(query: {
  pageNum: number;
  pageSize: number;
  status?: string;
  keyword?: string;
}, silent = false): Promise<TableData<RiskAlert>> {
  const params = new URLSearchParams();
  params.set('pageNum', String(query.pageNum));
  params.set('pageSize', String(query.pageSize));
  if (query.status) params.set('status', query.status);
  if (query.keyword) params.set('keyword', query.keyword);
  return request<TableData<RiskAlert>>({
    url: `/fawrs/risk/mobile/alerts?${params.toString()}`,
    silent
  });
}

export function getRiskDetail(id: number): Promise<RiskDetail> {
  return request<RiskDetail>({ url: `/fawrs/risk/mobile/alerts/${id}` });
}

export function releaseRiskAlert(id: number, reason: string): Promise<void> {
  return request<void>({
    url: `/fawrs/risk/mobile/alerts/${id}/release`,
    method: 'POST',
    data: { reason }
  });
}
