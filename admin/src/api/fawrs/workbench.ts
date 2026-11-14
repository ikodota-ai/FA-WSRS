import request from '@/utils/request';
import { AxiosPromise } from 'axios';
import { WorkbenchStats } from './types';

// 工作台统计
export function getWorkbenchStats(): AxiosPromise<WorkbenchStats> {
  return request({
    url: '/fawrs/workbench/stats',
    method: 'get'
  });
}
