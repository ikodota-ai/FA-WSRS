import type { StoreIdentity } from '@/api/types';

export type WorkspaceMode = 'merchant' | 'enterprise';

export const WORKSPACE_STORAGE_KEY = 'fawrs.mobile.workspace';

const MERCHANT_IDENTITIES: StoreIdentity[] = ['merchant', 'store', 'staff'];

export interface EnterpriseRecordLink {
  key: 'risk' | 'warehouse-orders' | 'mall-orders' | 'appearance' | 'messages';
  title: string;
  description: string;
  url: string;
}

export function normalizeWorkspace(raw: unknown): WorkspaceMode {
  return raw === 'enterprise' ? 'enterprise' : 'merchant';
}

export function workspaceForIdentity(identity?: StoreIdentity): WorkspaceMode {
  return identity === 'employee' ? 'enterprise' : 'merchant';
}

export function recordPageTitle(identity?: StoreIdentity): string {
  return identity === 'employee' ? '记录与待办' : '销售单据';
}

export function identitiesForWorkspace(mode: WorkspaceMode): StoreIdentity[] {
  return mode === 'enterprise' ? ['employee'] : [...MERCHANT_IDENTITIES];
}

export function defaultIdentityForWorkspace(mode: WorkspaceMode): StoreIdentity {
  return mode === 'enterprise' ? 'employee' : 'store';
}

export function enterpriseRecordLinks(permissions: string[] = []): EnterpriseRecordLink[] {
  const allowed = new Set(permissions);
  const can = (permission: string) => allowed.has('*:*:*') || allowed.has(permission);
  const links: EnterpriseRecordLink[] = [
    {
      key: 'risk',
      title: '风险复核',
      description: '分配给我的预警、退货异常与解除记录',
      url: '/pages/risk/list'
    }
  ];
  if (can('fawrs:warehouse:ship') || can('fawrs:warehouse:return')) {
    links.push({
      key: 'warehouse-orders',
      title: '仓库作业记录',
      description: '发货、退货收货与溯源码核验记录',
      url: '/pages/warehouse/orders'
    });
  }
  if (can('fawrs:mallOrder:list')) {
    links.push({
      key: 'mall-orders',
      title: '商城履约订单',
      description: '待拣货、部分发货与异常订单',
      url: '/pages/warehouse/mall-orders'
    });
  }
  if (can('fawrs:appearance:edit')) {
    links.push({
      key: 'appearance',
      title: '移动外观',
      description: '选择企业工作台主题风格',
      url: '/pages/appearance/index'
    });
  }
  links.push({
    key: 'messages',
    title: '消息中心',
    description: '通知、处理进度与个人提醒',
    url: '/pages/notify/index'
  });
  return links;
}
