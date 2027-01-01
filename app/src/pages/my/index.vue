<template>
  <view class="my-page">
    <view class="user-card">
      <view class="avatar">{{ avatarText }}</view>
      <view class="user-info">
        <view class="user-name">{{ user?.displayName || '-' }}</view>
        <view class="user-sub">{{ identityLabel(user?.identity) }}<text v-if="user?.storeName"> · {{ user.storeName }}</text></view>
        <view v-if="user?.identity === 'employee' && user?.username" class="user-sub">账号 {{ user.username }}</view>
        <view v-if="user?.storeCode" class="user-sub">编码 {{ user.storeCode }}</view>
      </view>
    </view>

    <view class="cell-group">
      <view class="cell" @click="goNotify">
        <text class="cell-label">消息中心</text>
        <text class="cell-value link">{{ unreadCount > 0 ? `${unreadCount} 条未读 ›` : '查看 ›' }}</text>
      </view>
      <view class="cell" @click="goNotifySettings">
        <text class="cell-label">通知设置</text>
        <text class="cell-value link">场景与通道偏好 ›</text>
      </view>
      <view v-if="user?.identity === 'staff'" class="cell" @click="goCommission">
        <text class="cell-label">我的佣金</text>
        <text class="cell-value link">余额、明细与收款绑定 ›</text>
      </view>
      <view class="cell">
        <text class="cell-label">平台</text>
        <text class="cell-value">{{ brand.platformName || '-' }}</text>
      </view>
      <view v-if="brand.servicePhone" class="cell" @click="callService">
        <text class="cell-label">客服电话</text>
        <text class="cell-value link">{{ brand.servicePhone }}</text>
      </view>
      <view class="cell" @click="goPrivacy">
        <text class="cell-label">隐私政策</text>
        <text class="cell-value link">查看</text>
      </view>
      <view class="cell">
        <text class="cell-label">版本</text>
        <text class="cell-value">v1.0.0</text>
      </view>
    </view>

    <button class="logout-btn" @click="handleLogout">退出登录</button>
  </view>
</template>

<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app';
import { computed, ref } from 'vue';
import { logout } from '@/api/auth';
import { getNotifyUnreadCount } from '@/api/notify';
import { loadBrand } from '@/store/brand';
import type { BrandInfo, LoginResult } from '@/api/types';
import { clearLogin, getUser, identityLabel, isLoggedIn } from '@/store/user';

const user = ref<LoginResult | null>(null);
const unreadCount = ref(0);
const brand = ref<BrandInfo>({ platformName: '', logo: '', servicePhone: '' });

const avatarText = computed(() => (user.value?.displayName || '客').slice(0, 1));

function callService() {
  if (!brand.value.servicePhone) return;
  uni.makePhoneCall({ phoneNumber: brand.value.servicePhone });
}

function goPrivacy() {
  uni.navigateTo({ url: '/pages/my/privacy' });
}

function goCommission() {
  uni.navigateTo({ url: '/pages/commission/index' });
}

function goNotify() {
  uni.navigateTo({ url: '/pages/notify/index' });
}

function goNotifySettings() {
  uni.navigateTo({ url: '/pages/notify/settings' });
}

function handleLogout() {
  uni.showModal({
    title: '退出登录',
    content: '确认退出当前账号？',
    success: (res) => {
      if (!res.confirm) return;
      logout()
        .catch(() => {})
        .finally(() => {
          clearLogin();
          uni.reLaunch({ url: '/pages/login/index' });
        });
    }
  });
}

onShow(() => {
  if (!isLoggedIn()) {
    uni.reLaunch({ url: '/pages/login/index' });
    return;
  }
  user.value = getUser();
  loadBrand().then((data) => (brand.value = data));
  getNotifyUnreadCount().then((data) => {
    unreadCount.value = Number(data?.unreadCount || 0);
  }).catch(() => {});
});
</script>

<style scoped>
.my-page {
  min-height: 100vh;
  background: #f5f6fa;
  padding: 32rpx 24rpx;
  box-sizing: border-box;
}
.user-card {
  background: linear-gradient(135deg, #2b6cb0, #4a90d9);
  border-radius: 24rpx;
  padding: 40rpx 32rpx;
  display: flex;
  align-items: center;
}
.avatar {
  width: 112rpx;
  height: 112rpx;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.25);
  color: #ffffff;
  font-size: 44rpx;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-right: 28rpx;
}
.user-name {
  font-size: 36rpx;
  font-weight: 700;
  color: #ffffff;
}
.user-sub {
  margin-top: 10rpx;
  font-size: 24rpx;
  color: rgba(255, 255, 255, 0.85);
}
.cell-group {
  margin-top: 24rpx;
  background: #ffffff;
  border-radius: 20rpx;
  overflow: hidden;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.cell {
  display: flex;
  justify-content: space-between;
  padding: 32rpx 28rpx;
  border-bottom: 1rpx solid #f2f3f7;
}
.cell:last-child {
  border-bottom: none;
}
.cell-label {
  font-size: 28rpx;
  color: #606266;
}
.cell-value {
  font-size: 28rpx;
  color: #1f2329;
}
.cell-value.link {
  color: #2b6cb0;
}
.logout-btn {
  margin-top: 48rpx;
  height: 92rpx;
  line-height: 92rpx;
  background: #ffffff;
  color: #e65d57;
  font-size: 30rpx;
  border-radius: 46rpx;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
</style>
