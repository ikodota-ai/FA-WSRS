import request from '@/utils/request';
import { AxiosPromise } from 'axios';

// 计费总览（余额+生效参数）
export function getBillingOverview(): AxiosPromise<any> {
  return request({ url: '/fawrs/billing/overview', method: 'get' });
}

// 计费流水分页
export function getBillingFlows(query: any): AxiosPromise<any> {
  return request({ url: '/fawrs/billing/flows', method: 'get', params: query });
}

// 上架充值档位
export function getBillingPackages(): AxiosPromise<any[]> {
  return request({ url: '/fawrs/billing/packages', method: 'get' });
}

// 创建充值支付单
export function createRechargeOrder(packageId: number): AxiosPromise<any> {
  return request({ url: `/fawrs/billing/recharge/${packageId}`, method: 'post' });
}

// 支付单状态轮询
export function getPayOrder(orderNo: string): AxiosPromise<any> {
  return request({ url: `/fawrs/billing/pay-order/${orderNo}`, method: 'get' });
}

// 充值记录分页
export function getPayOrders(query: any): AxiosPromise<any> {
  return request({ url: '/fawrs/billing/pay-orders', method: 'get', params: query });
}

// 提醒阈值自调
export function updateThreshold(threshold: number): AxiosPromise<void> {
  return request({ url: '/fawrs/billing/threshold', method: 'put', data: { threshold } });
}

// 开发期 Mock 支付成功回调
export function mockPayNotify(orderNo: string): AxiosPromise<any> {
  return request({ url: '/fawrs/pay/mock-notify', method: 'post', data: { orderNo } });
}
