import { request } from './request';
import type { TableData } from './types';

export interface NotifyMessage {
  id: number;
  title?: string;
  content?: string;
  scene?: string;
  bizType?: string;
  bizId?: string | number;
  link?: string;
  readTime?: string;
  createTime?: string;
}

export interface SubscribeOption {
  scene: string;
  templateId: string;
}

export interface NotifyPreferenceScene {
  scene: string;
  name: string;
  description?: string;
  ownerScope: string;
  frequency?: string;
  configurable: boolean;
  enabled: boolean;
  channels: string[];
  allowedChannels: string[];
  digestTime?: string | null;
  mpAuthorized?: boolean;
  editable?: boolean;
}

export interface NotifyPreferenceView {
  ownerScope: string;
  ownerId: number;
  selectedStoreId?: number | null;
  stores: Array<{ id: number; code?: string; name?: string }>;
  scenes: NotifyPreferenceScene[];
}

export function pageNotifyMessages(query: { pageNum: number; pageSize: number; unreadOnly?: boolean }): Promise<TableData<NotifyMessage>> {
  const params = new URLSearchParams();
  params.set('pageNum', String(query.pageNum));
  params.set('pageSize', String(query.pageSize));
  if (query.unreadOnly) params.set('unreadOnly', 'true');
  return request<TableData<NotifyMessage>>({ url: `/store-api/notify?${params.toString()}` });
}

export function getNotifyUnreadCount(): Promise<{ unreadCount: number }> {
  return request<{ unreadCount: number }>({ url: '/store-api/notify/unread-count' });
}

export function readNotifyMessage(id: number): Promise<void> {
  return request<void>({ url: `/store-api/notify/${id}/read`, method: 'POST' });
}

export function readAllNotifyMessages(): Promise<{ updated: number }> {
  return request<{ updated: number }>({ url: '/store-api/notify/read-all', method: 'POST' });
}

export function getSubscribeOptions(): Promise<SubscribeOption[]> {
  return request<SubscribeOption[]>({ url: '/store-api/notify/subscribe-templates' });
}

export function bindNotifySubscribe(code: string, scenes: Record<string, string>): Promise<{ accepted: number }> {
  return request<{ accepted: number }>({ url: '/store-api/notify/subscribe', method: 'POST', data: { code, scenes } });
}

export function getNotifyPreferences(storeId?: number): Promise<NotifyPreferenceView> {
  const query = storeId ? `?storeId=${storeId}` : '';
  return request<NotifyPreferenceView>({ url: `/store-api/notify/preferences${query}` });
}

export function saveNotifyPreference(data: {
  storeId?: number;
  scene: string;
  enabled: boolean;
  channels: string[];
}): Promise<NotifyPreferenceView> {
  return request<NotifyPreferenceView>({ url: '/store-api/notify/preferences', method: 'PUT', data });
}
