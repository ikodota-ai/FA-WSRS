import request from '@/utils/request';
import { AxiosPromise } from 'axios';

// 子账号分页
export function pageSubUser(query: { pageNum: number; pageSize: number; keyword?: string; status?: string }) {
  return request({
    url: '/fawrs/subuser/page',
    method: 'get',
    params: query
  });
}

// 子账号详情（编辑回显）
export function getSubUser(userId: number): AxiosPromise {
  return request({
    url: `/fawrs/subuser/${userId}`,
    method: 'get'
  });
}

// 新建子账号
export function addSubUser(data: any) {
  return request({
    url: '/fawrs/subuser',
    method: 'post',
    data
  });
}

// 编辑子账号
export function updateSubUser(userId: number, data: any) {
  return request({
    url: `/fawrs/subuser/${userId}`,
    method: 'put',
    data
  });
}

// 停用/启用
export function changeSubUserStatus(userId: number, status: string) {
  return request({
    url: `/fawrs/subuser/${userId}/status/${status}`,
    method: 'put'
  });
}

// 重置密码
export function resetSubUserPassword(userId: number, password: string) {
  return request({
    url: `/fawrs/subuser/${userId}/password`,
    method: 'put',
    data: { password }
  });
}

// 删除子账号
export function deleteSubUser(userId: number) {
  return request({
    url: `/fawrs/subuser/${userId}`,
    method: 'delete'
  });
}

// 本企业角色选项
export function roleOptions(): AxiosPromise {
  return request({
    url: '/fawrs/subuser/role-options',
    method: 'get'
  });
}

// 数据范围勾选树（商家→门店）
export function scopeTree(): AxiosPromise {
  return request({
    url: '/fawrs/subuser/scope-tree',
    method: 'get'
  });
}
