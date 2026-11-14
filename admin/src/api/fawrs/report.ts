import request from '@/utils/request';
import { AxiosPromise } from 'axios';

export interface ReportQuery {
  startDate?: string;
  endDate?: string;
  dimension?: string;
}

// 销售趋势（按日，缺失日期补零）
export function getReportTrend(query: ReportQuery): AxiosPromise<any[]> {
  return request({
    url: '/fawrs/report/trend',
    method: 'get',
    params: query
  });
}

// 销售排行（store/product/salesperson）
export function getReportRank(query: ReportQuery): AxiosPromise<any[]> {
  return request({
    url: '/fawrs/report/rank',
    method: 'get',
    params: query
  });
}

// 销售占比（TOP5+其他）
export function getReportShare(query: ReportQuery): AxiosPromise<any[]> {
  return request({
    url: '/fawrs/report/share',
    method: 'get',
    params: query
  });
}
