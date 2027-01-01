import request from '@/utils/request';
import { AxiosPromise } from 'axios';

export interface RiskAlertVO {
  id: number;
  tenantId?: string;
  type: 'CODE' | 'STAFF' | 'STORE' | string;
  targetId: number;
  targetName?: string;
  status: 'OPEN' | 'RELEASED' | string;
  thresholdCount: number;
  triggerCount: number;
  windowStart?: string;
  actions?: string;
  notifyChannels?: string;
  firstNotifyTime?: string;
  lastNotifyTime?: string;
  smsEscalatedTime?: string;
  releaseTime?: string;
  releaseReason?: string;
  releaseSource?: string;
  releaseOperatorName?: string;
  createTime?: string;
}

export interface RiskEventVO {
  id: number;
  codeId?: number;
  cycleId?: number;
  uniqueValue?: string;
  staffId?: number;
  staffName?: string;
  merchantId?: number;
  merchantName?: string;
  storeId?: number;
  storeName?: string;
  orderNo?: string;
  returnNo?: string;
  rewardAmountFen?: number;
  occurredTime?: string;
}

export interface RiskActionVO {
  id: number;
  action: string;
  detail?: string;
  operatorType?: string;
  operatorName?: string;
  ip?: string;
  createTime?: string;
}

export interface RiskDeliveryVO {
  id: number;
  channel: string;
  target?: string;
  status: string;
  error?: string;
  escalation?: string;
  createTime?: string;
}

export interface RiskAlertDetail {
  alert: RiskAlertVO;
  events: RiskEventVO[];
  actions: RiskActionVO[];
  deliveries: RiskDeliveryVO[];
  canHandle: boolean;
}

export interface RiskQuery {
  pageNum?: number;
  pageSize?: number;
  type?: string;
  status?: string;
  keyword?: string;
  startDate?: string;
  endDate?: string;
}

export interface RiskConfigVO {
  id?: number;
  codeEnabled: string;
  codeThreshold: number;
  codeWindowDays: number;
  codeActions: string;
  staffEnabled: string;
  staffThreshold: number;
  staffWindowDays: number;
  staffActions: string;
  storeEnabled: string;
  storeThreshold: number;
  storeWindowDays: number;
  storeActions: string;
  notifyChannels: string;
  smsEscalationMinutes: number;
  handleTokenHours: number;
}

export interface RiskRecipientVO {
  id?: number;
  principalType?: string;
  principalId?: number;
  name: string;
  phone?: string;
  mpOpenid?: string;
  wecomUserid?: string;
  channels: string;
  status: string;
  createTime?: string;
}

export function listRiskAlerts(query: RiskQuery): AxiosPromise<RiskAlertVO[]> {
  return request({ url: '/fawrs/risk/alerts', method: 'get', params: query });
}

export function getRiskAlert(id: number): AxiosPromise<RiskAlertDetail> {
  return request({ url: `/fawrs/risk/alerts/${id}`, method: 'get' });
}

export function releaseRiskAlert(id: number, reason: string) {
  return request({ url: `/fawrs/risk/alerts/${id}/release`, method: 'post', data: { reason } });
}

export function createRiskHandleLink(id: number): AxiosPromise<{ path: string }> {
  return request({ url: `/fawrs/risk/alerts/${id}/link`, method: 'post' });
}

export function getRiskConfig(): AxiosPromise<RiskConfigVO> {
  return request({ url: '/fawrs/risk/config', method: 'get' });
}

export function saveRiskConfig(data: RiskConfigVO): AxiosPromise<RiskConfigVO> {
  return request({ url: '/fawrs/risk/config', method: 'put', data });
}

export function listRiskRecipients(): AxiosPromise<RiskRecipientVO[]> {
  return request({ url: '/fawrs/risk/recipients', method: 'get' });
}

export function listRiskPrincipals(keyword?: string): AxiosPromise<any[]> {
  return request({ url: '/fawrs/risk/principals', method: 'get', params: { keyword } });
}

export function saveRiskRecipient(data: RiskRecipientVO): AxiosPromise<RiskRecipientVO> {
  return request({ url: '/fawrs/risk/recipients', method: 'post', data });
}

export function deleteRiskRecipient(id: number) {
  return request({ url: `/fawrs/risk/recipients/${id}`, method: 'delete' });
}
