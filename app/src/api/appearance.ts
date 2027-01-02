import { request } from './request';
import type { BrandInfo } from './types';

export interface MobileTemplateOption {
  value: string;
  label: string;
  description: string;
}

export interface AppearanceInfo extends BrandInfo {
  templates?: MobileTemplateOption[];
}

export function getAppearance(): Promise<AppearanceInfo> {
  return request<AppearanceInfo>({ url: '/store-api/appearance' });
}

export function saveAppearanceTemplate(mobileTemplate: string): Promise<void> {
  return request<void>({
    url: '/store-api/appearance/template',
    method: 'PUT',
    data: { mobileTemplate }
  });
}
