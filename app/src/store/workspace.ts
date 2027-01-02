import { reactive } from 'vue';
import type { StoreIdentity } from '@/api/types';
import { clearLogin } from './user';
import {
  defaultIdentityForWorkspace,
  normalizeWorkspace,
  workspaceForIdentity,
  WORKSPACE_STORAGE_KEY,
  type WorkspaceMode
} from '@/access/workspaceUtils';

const state = reactive<{ mode: WorkspaceMode }>({
  mode: normalizeWorkspace(uni.getStorageSync(WORKSPACE_STORAGE_KEY))
});

export function useWorkspace() {
  return state;
}

export function setWorkspace(mode: WorkspaceMode) {
  state.mode = normalizeWorkspace(mode);
  uni.setStorageSync(WORKSPACE_STORAGE_KEY, state.mode);
  uni.setTabBarItem({
    index: 1,
    text: state.mode === 'enterprise' ? '记录' : '查单',
    fail: () => {}
  });
}

export function correctWorkspace(identity?: StoreIdentity) {
  const mode = workspaceForIdentity(identity);
  setWorkspace(mode);
  return mode;
}

export function switchWorkspace(mode: WorkspaceMode) {
  setWorkspace(mode);
  clearLogin();
  uni.reLaunch({ url: '/pages/login/index' });
}

export function defaultIdentity(): StoreIdentity {
  return defaultIdentityForWorkspace(state.mode);
}
