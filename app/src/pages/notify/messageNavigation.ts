import type { StoreIdentity } from '@/api/types';
import { safePageUrl } from './notifyUtils';

interface MessageNavigationSource {
  scene?: string;
  bizId?: string | number;
  link?: string;
}

export function messageBusinessUrl(message: MessageNavigationSource,
                                   identity?: StoreIdentity): string {
  const bizId = String(message.bizId || '');
  if (message.scene === 'risk_alert' && identity === 'employee' && /^[1-9]\d*$/.test(bizId)) {
    return `/pages/risk/detail?id=${bizId}`;
  }
  return safePageUrl(message.link);
}
