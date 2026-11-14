import request from '@/utils/request';
import { AxiosPromise } from 'axios';

// 平台子账号分页
export function pagePlatformSubUser(query: { pageNum: number; pageSize: number; keyword?: string; status?: string }) {
  return request({
    url: '/fawrs/platform/subuser/page',
    method: 'get',
    params: query
  });
}

// 详情（编辑回显）
export function getPlatformSubUser(userId: number): AxiosPromise {
  return request({
    url: `/fawrs/platform/subuser/${userId}`,
    method: 'get'
  });
}

// 新建
export function addPlatformSubUser(data: any) {
  return request({
    url: '/fawrs/platform/subuser',
    method: 'post',
    data
  });
}

// 编辑
export function updatePlatformSubUser(userId: number, data: any) {
  return request({
    url: `/fawrs/platform/subuser/${userId}`,
    method: 'put',
    data
  });
}

// 停用/启用
export function changePlatformSubUserStatus(userId: number, status: string) {
  return request({
    url: `/fawrs/platform/subuser/${userId}/status/${status}`,
    method: 'put'
  });
}

// 重置密码
export function resetPlatformSubUserPassword(userId: number, password: string) {
  return request({
    url: `/fawrs/platform/subuser/${userId}/password`,
    method: 'put',
    data: { password }
  });
}

// 删除
export function deletePlatformSubUser(userId: number) {
  return request({
    url: `/fawrs/platform/subuser/${userId}`,
    method: 'delete'
  });
}

// 平台角色选项
export function platformRoleOptions(): AxiosPromise {
  return request({
    url: '/fawrs/platform/subuser/role-options',
    method: 'get'
  });
}

// 企业选项（授权勾选）
export function platformTenantOptions(): AxiosPromise {
  return request({
    url: '/fawrs/platform/subuser/tenant-options',
    method: 'get'
  });
}
