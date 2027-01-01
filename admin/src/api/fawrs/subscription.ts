import request from '@/utils/request';
import { AxiosPromise } from 'axios';

export function getCurrentSubscription(): AxiosPromise<any> {
  return request({ url: '/fawrs/subscription/current', method: 'get' });
}

export function getServicePlans(): AxiosPromise<any[]> {
  return request({ url: '/fawrs/subscription/plans', method: 'get' });
}

export function getSubscriptionPayConfig(): AxiosPromise<any> {
  return request({ url: '/fawrs/subscription/pay-config', method: 'get' });
}

export function getMyRenewalRecords(limit = 20): AxiosPromise<any[]> {
  return request({ url: '/fawrs/subscription/records', method: 'get', params: { limit } });
}

export function createServiceOrder(planId: number | string): AxiosPromise<any> {
  return request({ url: '/fawrs/subscription/orders', method: 'post', data: { planId } });
}

export function getServiceOrder(orderNo: string): AxiosPromise<any> {
  return request({ url: `/fawrs/subscription/orders/${orderNo}`, method: 'get' });
}

export function getPlatformServicePlans(): AxiosPromise<any[]> {
  return request({ url: '/fawrs/platform/service-plans', method: 'get' });
}

export function addServicePlan(data: any): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/service-plans', method: 'post', data });
}

export function updateServicePlan(data: any): AxiosPromise<any> {
  return request({ url: '/fawrs/platform/service-plans', method: 'put', data });
}

export function deleteServicePlan(id: number | string): AxiosPromise<void> {
  return request({ url: `/fawrs/platform/service-plans/${id}`, method: 'delete' });
}

export function getTenantSubscription(tenantId: string): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/subscription/${tenantId}`, method: 'get' });
}

export function renewTenant(tenantId: string, data: any): AxiosPromise<any> {
  return request({ url: `/fawrs/platform/subscription/${tenantId}/renew`, method: 'put', data });
}

export function getTenantRenewalRecords(tenantId: string, limit = 50): AxiosPromise<any[]> {
  return request({ url: `/fawrs/platform/subscription/${tenantId}/records`, method: 'get', params: { limit } });
}
