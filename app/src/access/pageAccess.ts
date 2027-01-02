import type { LoginResult, StoreIdentity } from '@/api/types';

export interface PageAccessDecision {
  allowed: boolean;
  reason?: string;
  redirect?: string;
}

interface PageRule {
  identities?: StoreIdentity[];
  anyPermissions?: string[];
}

const HOME_PATH = '/pages/index/index';
const LOGIN_PATH = '/pages/login/index';

const PUBLIC_PAGES = new Set([
  'pages/login/index',
  'pages/my/privacy'
]);

const PAGE_RULES: Record<string, PageRule> = {
  'pages/sale/scan': { identities: ['merchant', 'store', 'staff'] },
  'pages/sale/ocr': { identities: ['merchant', 'store', 'staff'] },
  'pages/sale/detail': { identities: ['merchant', 'store', 'staff'] },
  'pages/org/salesperson': { identities: ['store'] },
  'pages/commission/index': { identities: ['staff'] },
  'pages/warehouse/ship': {
    identities: ['employee'],
    anyPermissions: ['fawrs:warehouse:ship']
  },
  'pages/warehouse/return': {
    identities: ['employee'],
    anyPermissions: ['fawrs:warehouse:return']
  },
  'pages/warehouse/orders': {
    identities: ['employee'],
    anyPermissions: ['fawrs:warehouse:ship', 'fawrs:warehouse:return']
  },
  'pages/warehouse/mall-orders': {
    identities: ['employee'],
    anyPermissions: ['fawrs:mallOrder:list']
  },
  'pages/risk/list': {
    identities: ['employee']
  },
  'pages/risk/detail': {
    identities: ['employee']
  },
  'pages/appearance/index': {
    identities: ['employee'],
    anyPermissions: ['fawrs:appearance:edit']
  }
};

export function normalizePagePath(rawPath: string): string {
  let path = (rawPath || '').trim();
  const hashIndex = path.indexOf('#');
  if (hashIndex >= 0) {
    path = path.slice(hashIndex + 1);
  }
  path = path.split('?')[0];
  path = path.replace(/^https?:\/\/[^/]+/i, '');
  path = path.replace(/^\/?h5\//i, '/');
  path = path.replace(/^\/+/, '');
  path = path.replace(/\/+$/, '');
  return path;
}

export function resolvePageAccess(user: LoginResult | null | undefined, rawPath: string): PageAccessDecision {
  const path = normalizePagePath(rawPath);
  if (PUBLIC_PAGES.has(path)) {
    return { allowed: true };
  }
  if (!user?.access_token) {
    return { allowed: false, reason: '请先登录', redirect: LOGIN_PATH };
  }

  const rule = PAGE_RULES[path];
  if (!rule) {
    return { allowed: true };
  }
  if (rule.identities && !rule.identities.includes(user.identity)) {
    return deny();
  }
  if (rule.anyPermissions && !hasAnyPermission(user, rule.anyPermissions)) {
    return deny();
  }
  return { allowed: true };
}

function hasAnyPermission(user: LoginResult, permissions: string[]): boolean {
  const owned = new Set(user.permissions || []);
  return owned.has('*:*:*') || permissions.some((permission) => owned.has(permission));
}

function deny(): PageAccessDecision {
  return {
    allowed: false,
    reason: '当前账号无权打开该页面',
    redirect: HOME_PATH
  };
}
