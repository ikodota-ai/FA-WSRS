import { getToken, setToken } from '@/utils/auth';

const ORIGINAL_TOKEN_KEY = 'fawrs.impersonation.original-token';
const CONTEXT_KEY = 'fawrs.impersonation.context';

export interface ImpersonationContext {
  tenantId: string;
  companyName?: string;
  username?: string;
  platformUsername?: string;
  impersonationId?: string | number;
  returnTo?: string;
  originalToken?: string;
  [key: string]: unknown;
}

export function beginImpersonation(token: string, context: ImpersonationContext): void {
  if (!sessionStorage.getItem(ORIGINAL_TOKEN_KEY)) {
    const originalToken = context.originalToken || getToken();
    if (originalToken) {
      sessionStorage.setItem(ORIGINAL_TOKEN_KEY, originalToken);
    }
  }
  const { originalToken: ignored, ...target } = context;
  sessionStorage.setItem(CONTEXT_KEY, JSON.stringify(target));
  setToken(token);
}

export function getImpersonationContext(): ImpersonationContext | null {
  const raw = sessionStorage.getItem(CONTEXT_KEY);
  if (!raw) return null;
  try {
    const value = JSON.parse(raw) as ImpersonationContext;
    return value && value.tenantId ? value : null;
  } catch {
    sessionStorage.removeItem(CONTEXT_KEY);
    return null;
  }
}

export function clearImpersonation(): void {
  sessionStorage.removeItem(CONTEXT_KEY);
}

export function restorePlatformToken(): string | null {
  const originalToken = sessionStorage.getItem(ORIGINAL_TOKEN_KEY);
  sessionStorage.removeItem(ORIGINAL_TOKEN_KEY);
  sessionStorage.removeItem(CONTEXT_KEY);
  if (originalToken) {
    setToken(originalToken);
  }
  return originalToken;
}
