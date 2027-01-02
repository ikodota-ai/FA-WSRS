<template>
  <view class="login-page" :style="rootStyle">
    <view class="barcode-mark" aria-hidden="true">
      <i v-for="width in [3, 2, 5, 2, 3, 6, 2, 4, 2, 5, 3, 2]" :key="width" :style="{ width: `${width}rpx` }"></i>
    </view>

    <view class="brand">
      <image v-if="brand.logo" class="brand-logo" :src="brand.logo" mode="aspectFit" />
      <view v-else class="brand-monogram">FX</view>
      <view class="brand-name">{{ brand.platformName || '零售快速报销售系统' }}</view>
      <view class="brand-kicker">RETAIL OPERATIONS WORKSPACE</view>
    </view>

    <view class="workspace-switch">
      <view :class="['workspace-option', { active: workspace.mode === 'merchant' }]" @click="switchMode('merchant')">商家版</view>
      <view :class="['workspace-option', { active: workspace.mode === 'enterprise' }]" @click="switchMode('enterprise')">企业版</view>
    </view>

    <view class="login-card">
      <view class="card-eyebrow">{{ workspace.mode === 'enterprise' ? 'ENTERPRISE TEAM' : 'STORE TEAM' }}</view>
      <view class="card-title">{{ workspace.mode === 'enterprise' ? '企业员工登录' : '门店作业登录' }}</view>
      <view class="card-sub">{{ workspace.mode === 'enterprise' ? '仓库、风控与企业协同入口' : '报销售、查单据、查看个人佣金' }}</view>

      <view v-if="workspace.mode === 'merchant'" class="identity-tabs">
        <view v-for="item in identities" :key="item.value"
          :class="['identity-tab', { active: form.identity === item.value }]"
          @click="switchIdentity(item.value)">{{ item.label }}</view>
      </view>

      <view class="f-field">
        <text class="f-field-label">{{ codeLabel }}</text>
        <input v-model="form.code" class="f-input" :placeholder="codePlaceholder" maxlength="128" />
      </view>
      <view v-if="form.identity === 'staff'" class="f-field">
        <text class="f-field-label">店员姓名</text>
        <input v-model="form.staffName" class="f-input" placeholder="请输入店员姓名" maxlength="32" />
      </view>
      <view class="f-field">
        <text class="f-field-label">登录密码</text>
        <input v-model="form.password" class="f-input" placeholder="请输入密码" password maxlength="64" />
      </view>

      <button class="login-submit" :disabled="submitting" :loading="submitting" @click="handleLogin">
        {{ submitting ? '正在验证…' : '进入工作台' }}
      </button>
      <view class="login-hint">{{ loginHint }}</view>
    </view>

    <view class="login-footer" @click="goPrivacy">登录即表示同意《隐私政策》 · {{ brand.platformName || 'FA-WSRS' }}</view>
  </view>
</template>

<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app';
import { computed, reactive, ref } from 'vue';
import { login } from '@/api/auth';
import { loadBrand } from '@/store/brand';
import type { BrandInfo, StoreIdentity } from '@/api/types';
import { isLoggedIn, saveLogin } from '@/store/user';
import { correctWorkspace, setWorkspace, useWorkspace } from '@/store/workspace';
import { defaultIdentityForWorkspace, identitiesForWorkspace, type WorkspaceMode } from '@/access/workspaceUtils';
import { useTheme } from '@/store/theme';

const workspace = useWorkspace();
const { rootStyle } = useTheme();
const brand = ref<BrandInfo>({ platformName: '', logo: '', servicePhone: '' });
const submitting = ref(false);
const form = reactive({
  identity: defaultIdentityForWorkspace(workspace.mode) as StoreIdentity,
  code: '',
  staffName: '',
  password: ''
});

const identities = computed(() => {
  const labels: Record<string, string> = { merchant: '商家', store: '门店', staff: '店员' };
  return identitiesForWorkspace(workspace.mode).map((value) => ({ value, label: labels[value] }));
});

const codeLabel = computed(() => {
  if (form.identity === 'merchant') return '商家账号';
  if (form.identity === 'employee') return '企业子账号';
  return '门店编码';
});

const codePlaceholder = computed(() => {
  if (form.identity === 'merchant') return '商家账号@商家编号';
  if (form.identity === 'employee') return '账号前缀@企业编号';
  return '请输入门店编码';
});

const loginHint = computed(() => form.identity === 'employee'
  ? '使用企业管理员分配的子账号登录；平台账号不能进入企业作业端。'
  : '账号或门店编码由管理员分配；店员登录还需填写店员姓名。');

function resetIdentity() {
  form.identity = defaultIdentityForWorkspace(workspace.mode);
  form.staffName = '';
}

function switchMode(mode: WorkspaceMode) {
  if (workspace.mode === mode) return;
  setWorkspace(mode);
  resetIdentity();
}

function switchIdentity(identity: StoreIdentity) {
  form.identity = identity;
  form.staffName = '';
}

async function handleLogin() {
  if (!form.code.trim()) {
    uni.showToast({ title: `请输入${codeLabel.value}`, icon: 'none' });
    return;
  }
  if (form.identity === 'staff' && !form.staffName.trim()) {
    uni.showToast({ title: '请输入店员姓名', icon: 'none' });
    return;
  }
  if (!form.password) {
    uni.showToast({ title: '请输入密码', icon: 'none' });
    return;
  }
  submitting.value = true;
  try {
    const result = await login(form.identity, form.code.trim(), form.password, form.staffName.trim() || undefined);
    correctWorkspace(result.identity);
    saveLogin(result);
    await loadBrand(true, result.tenantId).catch(() => {});
    uni.showToast({ title: '登录成功', icon: 'success' });
    setTimeout(() => uni.switchTab({ url: '/pages/index/index' }), 300);
  } catch {
    // request 层统一展示错误
  } finally {
    submitting.value = false;
  }
}

function goPrivacy() {
  uni.navigateTo({ url: '/pages/my/privacy' });
}

onShow(() => {
  if (isLoggedIn()) {
    uni.switchTab({ url: '/pages/index/index' });
    return;
  }
  form.identity = defaultIdentityForWorkspace(workspace.mode);
  loadBrand().then((data) => (brand.value = data));
});
</script>

<style scoped>
.login-page {
  position: relative;
  min-height: 100vh;
  overflow: hidden;
  padding: calc(84rpx + env(safe-area-inset-top)) 40rpx 40rpx;
  background: var(--f-bg);
  color: var(--f-text);
}
.barcode-mark { position: absolute; right: -28rpx; top: 80rpx; display: flex; gap: 7rpx; height: 150rpx; opacity: .08; transform: rotate(90deg); }
.barcode-mark i { display: block; height: 100%; background: var(--f-text); }
.brand { position: relative; display: flex; flex-direction: column; align-items: center; }
.brand-logo { width: 104rpx; height: 104rpx; border-radius: 24rpx; }
.brand-monogram {
  width: 104rpx; height: 104rpx; display: grid; place-items: center;
  border-radius: 24rpx; background: var(--f-hero); color: var(--f-hero-text);
  font: 700 34rpx/1 ui-monospace, SFMono-Regular, Menlo, monospace;
  letter-spacing: -2rpx;
}
.brand-name { margin-top: 22rpx; max-width: 620rpx; text-align: center; font-size: 34rpx; font-weight: 680; letter-spacing: -1rpx; }
.brand-kicker { margin-top: 10rpx; color: var(--f-muted); font: 600 18rpx/1.3 ui-monospace, SFMono-Regular, Menlo, monospace; letter-spacing: 3rpx; }
.workspace-switch {
  position: relative; display: grid; grid-template-columns: 1fr 1fr; gap: 6rpx;
  margin: 46rpx 0 20rpx; padding: 6rpx; border: 1rpx solid var(--f-line);
  border-radius: var(--f-radius); background: var(--f-surface-2);
}
.workspace-option { padding: 17rpx 0; text-align: center; color: var(--f-muted); font-size: 25rpx; border-radius: calc(var(--f-radius) - 4rpx); }
.workspace-option.active { background: var(--f-surface); color: var(--f-text); font-weight: 650; box-shadow: var(--f-shadow); }
.login-card {
  position: relative; padding: 38rpx 32rpx 32rpx; border: 1rpx solid var(--f-line);
  border-radius: var(--f-radius-lg); background: var(--f-surface); box-shadow: var(--f-shadow);
}
.card-eyebrow { color: var(--f-accent); font: 650 18rpx/1.3 ui-monospace, SFMono-Regular, Menlo, monospace; letter-spacing: 2rpx; }
.card-title { margin-top: 12rpx; font-size: 38rpx; font-weight: 680; letter-spacing: -1.5rpx; }
.card-sub { margin-top: 10rpx; color: var(--f-muted); font-size: 23rpx; }
.identity-tabs { display: grid; grid-template-columns: repeat(3, 1fr); gap: 6rpx; margin: 32rpx 0 30rpx; padding: 6rpx; background: var(--f-surface-2); border-radius: var(--f-radius); }
.identity-tab { padding: 14rpx 0; text-align: center; color: var(--f-muted); font-size: 25rpx; border-radius: calc(var(--f-radius) - 4rpx); }
.identity-tab.active { background: var(--f-surface); color: var(--f-primary); font-weight: 650; }
.login-submit {
  margin-top: 10rpx; height: 92rpx; line-height: 92rpx; border-radius: var(--f-radius);
  background: var(--f-primary); color: var(--f-primary-contrast); font-size: 30rpx; font-weight: 680;
  box-shadow: 0 12rpx 24rpx color-mix(in srgb, var(--f-primary) 20%, transparent);
}
.login-submit[disabled] { opacity: .55; }
.login-hint { margin-top: 24rpx; color: var(--f-muted); font-size: 21rpx; line-height: 1.65; text-align: center; }
.login-footer { margin-top: 38rpx; color: var(--f-muted); font-size: 20rpx; text-align: center; }
</style>
