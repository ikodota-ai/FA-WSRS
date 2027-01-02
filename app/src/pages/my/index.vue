<template>
  <view class="f-page my-page" :style="rootStyle">
    <view class="user-card">
      <view class="avatar">{{ avatarText }}</view>
      <view class="user-info">
        <view class="f-eyebrow user-kicker">{{ isEmployee ? 'ENTERPRISE ACCOUNT' : 'STORE ACCOUNT' }}</view>
        <view class="user-name">{{ user?.displayName || '-' }}</view>
        <view class="user-sub">{{ identityLabel(user?.identity) }}<text v-if="user?.storeName"> · {{ user.storeName }}</text></view>
        <view v-if="user?.identity === 'employee' && user?.username" class="user-code">{{ user.username }}</view>
        <view v-else-if="user?.storeCode" class="user-code">门店编码 {{ user.storeCode }}</view>
      </view>
    </view>

    <view class="workspace-card">
      <view class="block-label">当前工作台</view>
      <view class="workspace-switch">
        <view :class="['workspace-option', { active: workspace.mode === 'merchant' }]" @click="changeWorkspace('merchant')">商家版</view>
        <view :class="['workspace-option', { active: workspace.mode === 'enterprise' }]" @click="changeWorkspace('enterprise')">企业版</view>
      </view>
      <view class="workspace-hint">切换版本需重新登录，系统会记住本次选择。</view>
    </view>

    <view class="f-section-head"><text class="f-section-title">作业与消息</text></view>
    <view class="cell-group">
      <view class="cell" @click="goNotify">
        <text class="cell-mark">讯</text><text class="cell-label">消息中心</text>
        <text class="cell-value link">{{ unreadCount > 0 ? `${unreadCount} 条未读` : '查看' }} ›</text>
      </view>
      <view v-if="isEmployee" class="cell" @click="goRisk">
        <text class="cell-mark">控</text><text class="cell-label">风险中心</text><text class="cell-value link">待复核与记录 ›</text>
      </view>
      <view class="cell" @click="goNotifySettings">
        <text class="cell-mark">设</text><text class="cell-label">通知设置</text><text class="cell-value link">场景与通道 ›</text>
      </view>
      <view v-if="user?.identity === 'staff'" class="cell" @click="goCommission">
        <text class="cell-mark">佣</text><text class="cell-label">我的佣金</text><text class="cell-value link">余额与明细 ›</text>
      </view>
      <view v-if="canEditAppearance" class="cell" @click="goAppearance">
        <text class="cell-mark">肤</text><text class="cell-label">移动外观</text><text class="cell-value link">企业模板 ›</text>
      </view>
    </view>

    <view class="f-section-head"><text class="f-section-title">企业与支持</text></view>
    <view class="cell-group">
      <view class="cell">
        <text class="cell-mark">牌</text><text class="cell-label">平台 / 企业</text>
        <text class="cell-value">{{ brand.platformName || '-' }}</text>
      </view>
      <view v-if="brand.servicePhone" class="cell" @click="callService">
        <text class="cell-mark">服</text><text class="cell-label">客服电话</text><text class="cell-value link">{{ brand.servicePhone }}</text>
      </view>
      <view class="cell" @click="goPrivacy">
        <text class="cell-mark">隐</text><text class="cell-label">隐私政策</text><text class="cell-value link">查看 ›</text>
      </view>
      <view class="cell">
        <text class="cell-mark">版</text><text class="cell-label">当前版本</text><text class="cell-value">v1.0.0</text>
      </view>
    </view>

    <button class="logout-btn" @click="handleLogout">退出登录</button>
    <view class="footer">{{ brand.platformName || 'FA-WSRS' }} · 零售快速报销售系统</view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { onShow } from '@dcloudio/uni-app';
import { logout } from '@/api/auth';
import { getNotifyUnreadCount } from '@/api/notify';
import { loadBrand } from '@/store/brand';
import type { BrandInfo, LoginResult } from '@/api/types';
import { clearLogin, getUser, identityLabel } from '@/store/user';
import { clearTheme, useTheme } from '@/store/theme';
import { correctWorkspace, switchWorkspace, useWorkspace } from '@/store/workspace';
import type { WorkspaceMode } from '@/access/workspaceUtils';
import { ensurePageAccess } from '@/access/routeGuard';

const { rootStyle } = useTheme();
const workspace = useWorkspace();
const user = ref<LoginResult | null>(null);
const unreadCount = ref(0);
const brand = ref<BrandInfo>({ platformName: '', logo: '', servicePhone: '' });

const avatarText = computed(() => (user.value?.displayName || '客').slice(0, 1));
const isEmployee = computed(() => user.value?.identity === 'employee');
const canEditAppearance = computed(() => {
  const permissions = user.value?.permissions || [];
  return permissions.includes('*:*:*') || permissions.includes('fawrs:appearance:edit');
});

function callService() { if (brand.value.servicePhone) uni.makePhoneCall({ phoneNumber: brand.value.servicePhone }); }
function goPrivacy() { uni.navigateTo({ url: '/pages/my/privacy' }); }
function goCommission() { uni.navigateTo({ url: '/pages/commission/index' }); }
function goNotify() { uni.navigateTo({ url: '/pages/notify/index' }); }
function goNotifySettings() { uni.navigateTo({ url: '/pages/notify/settings' }); }
function goRisk() { uni.navigateTo({ url: '/pages/risk/list' }); }
function goAppearance() { uni.navigateTo({ url: '/pages/appearance/index' }); }

function changeWorkspace(mode: WorkspaceMode) {
  if (workspace.mode === mode) return;
  uni.showModal({
    title: '切换工作台',
    content: '切换后将退出当前账号并返回登录页，是否继续？',
    success: (result) => { if (result.confirm) switchWorkspace(mode); }
  });
}

function handleLogout() {
  uni.showModal({
    title: '退出登录',
    content: '确认退出当前账号？',
    success: (res) => {
      if (!res.confirm) return;
      logout().catch(() => {}).finally(() => {
        clearLogin();
        clearTheme();
        uni.reLaunch({ url: '/pages/login/index' });
      });
    }
  });
}

onShow(() => {
  if (!ensurePageAccess('pages/my/index')) return;
  user.value = getUser();
  correctWorkspace(user.value?.identity);
  loadBrand(false, user.value?.tenantId).then((data) => (brand.value = data));
  getNotifyUnreadCount().then((data) => { unreadCount.value = Number(data?.unreadCount || 0); }).catch(() => {});
});
</script>

<style scoped>
.user-card { display: flex; align-items: center; gap: 24rpx; padding: 34rpx 30rpx; border-radius: var(--f-radius-lg); background: var(--f-hero); color: var(--f-hero-text); box-shadow: var(--f-shadow); }
.avatar { width: 108rpx; height: 108rpx; flex: 0 0 108rpx; display: grid; place-items: center; border: 1rpx solid color-mix(in srgb, var(--f-hero-text) 25%, transparent); border-radius: 24rpx; background: color-mix(in srgb, var(--f-hero-text) 10%, transparent); font-size: 42rpx; font-weight: 680; }
.user-info { min-width: 0; flex: 1; }
.user-kicker { color: var(--f-hero-muted); }
.user-name { margin-top: 8rpx; font-size: 36rpx; font-weight: 680; }
.user-sub { margin-top: 8rpx; color: var(--f-hero-muted); font-size: 23rpx; }
.user-code { margin-top: 8rpx; color: var(--f-hero-muted); font: 20rpx ui-monospace, monospace; }
.workspace-card { margin-top: 18rpx; padding: 26rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); }
.block-label { margin-bottom: 16rpx; font-size: 25rpx; font-weight: 650; }
.workspace-switch { display: grid; grid-template-columns: 1fr 1fr; gap: 6rpx; padding: 6rpx; background: var(--f-surface-2); border-radius: var(--f-radius); }
.workspace-option { padding: 15rpx 0; text-align: center; color: var(--f-muted); font-size: 24rpx; border-radius: calc(var(--f-radius) - 4rpx); }
.workspace-option.active { background: var(--f-surface); color: var(--f-primary); font-weight: 650; box-shadow: var(--f-shadow); }
.workspace-hint { margin-top: 14rpx; color: var(--f-muted); font-size: 20rpx; }
.cell-group { overflow: hidden; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); box-shadow: var(--f-shadow); }
.cell { display: flex; align-items: center; gap: 16rpx; min-height: 96rpx; padding: 20rpx 24rpx; }
.cell + .cell { border-top: 1rpx solid var(--f-line); }
.cell-mark { width: 44rpx; height: 44rpx; flex: 0 0 44rpx; display: grid; place-items: center; border-radius: 8rpx; background: var(--f-surface-2); color: var(--f-muted); font-size: 19rpx; font-weight: 650; }
.cell-label { flex: 1; color: var(--f-text); font-size: 26rpx; }
.cell-value { max-width: 310rpx; color: var(--f-text-2); font-size: 23rpx; text-align: right; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.cell-value.link { color: var(--f-muted); }
.logout-btn { margin-top: 38rpx; height: 88rpx; line-height: 88rpx; border: 1rpx solid color-mix(in srgb, var(--f-danger) 25%, var(--f-line)); border-radius: var(--f-radius); background: var(--f-surface); color: var(--f-danger); font-size: 28rpx; }
.footer { margin-top: 28rpx; color: var(--f-muted); font-size: 19rpx; text-align: center; }
</style>
