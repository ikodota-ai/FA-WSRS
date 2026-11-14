<template>
  <view class="home-page">
    <view class="header">
      <view class="hello">{{ greeting }}，{{ user?.displayName || '同事' }}</view>
      <view class="sub">
        <text v-if="user?.storeName">{{ user.storeName }} · </text>{{ identityLabel(user?.identity) }}账号
      </view>
    </view>

    <view class="actions">
      <view class="action-card primary" @click="goScan">
        <view class="action-icon">📷</view>
        <view class="action-title">扫码报销售</view>
        <view class="action-desc">即扫即报，同码自动合并</view>
      </view>
      <view class="action-card" @click="ocrTodo">
        <view class="action-icon">🧾</view>
        <view class="action-title">OCR 凭证识别</view>
        <view class="action-desc">拍吊牌自动识别报销售</view>
      </view>
    </view>

    <view v-if="user?.identity === 'store'" class="quick" @click="goSalesperson">
      <text class="quick-text">👥 营业员管理</text>
      <text class="quick-arrow">›</text>
    </view>

    <view class="quick" @click="goList">
      <text class="quick-text">📋 查看销售单据</text>
      <text class="quick-arrow">›</text>
    </view>

    <view v-if="user?.identity === 'merchant'" class="notice">商家账号为只读视图：可查看名下门店单据，报销售请使用门店或店员账号。</view>

    <view class="footer">{{ brand.platformName }}</view>
  </view>
</template>

<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app';
import { computed, ref } from 'vue';
import { loadBrand } from '@/store/brand';
import type { BrandInfo, LoginResult } from '@/api/types';
import { getUser, identityLabel, isLoggedIn } from '@/store/user';

const user = ref<LoginResult | null>(null);
const brand = ref<BrandInfo>({ platformName: '', logo: '', servicePhone: '' });

const greeting = computed(() => {
  const hour = new Date().getHours();
  if (hour < 6) return '夜深了';
  if (hour < 12) return '早上好';
  if (hour < 18) return '下午好';
  return '晚上好';
});

function goScan() {
  if (user.value?.identity === 'merchant') {
    uni.showToast({ title: '商家账号仅可查询，请用门店/店员账号报销售', icon: 'none', duration: 2500 });
    return;
  }
  uni.navigateTo({ url: '/pages/sale/scan' });
}

function ocrTodo() {
  if (user.value?.identity === 'merchant') {
    uni.showToast({ title: '商家账号仅可查询，请用门店/店员账号报销售', icon: 'none', duration: 2500 });
    return;
  }
  uni.navigateTo({ url: '/pages/sale/ocr' });
}

function goSalesperson() {
  uni.navigateTo({ url: '/pages/org/salesperson' });
}

function goList() {
  uni.switchTab({ url: '/pages/sale/list' });
}

onShow(() => {
  if (!isLoggedIn()) {
    uni.reLaunch({ url: '/pages/login/index' });
    return;
  }
  user.value = getUser();
  loadBrand().then((data) => (brand.value = data));
});
</script>

<style scoped>
.home-page {
  min-height: 100vh;
  background: #f5f6fa;
  padding: 32rpx;
  box-sizing: border-box;
}
.header {
  padding: 24rpx 8rpx 32rpx;
}
.hello {
  font-size: 40rpx;
  font-weight: 700;
  color: #1f2329;
}
.sub {
  margin-top: 12rpx;
  font-size: 26rpx;
  color: #909399;
}
.actions {
  display: flex;
  gap: 24rpx;
}
.action-card {
  flex: 1;
  border-radius: 24rpx;
  padding: 40rpx 28rpx;
  background: #ffffff;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.action-card.primary {
  background: linear-gradient(135deg, #2b6cb0, #4a90d9);
}
.action-card.primary .action-title,
.action-card.primary .action-desc {
  color: #ffffff;
}
.action-card.primary .action-desc {
  opacity: 0.85;
}
.action-card.disabled .action-title,
.action-card.disabled .action-desc {
  color: #a0a4ab;
}
.action-icon {
  font-size: 56rpx;
  margin-bottom: 20rpx;
}
.action-title {
  font-size: 32rpx;
  font-weight: 600;
  color: #1f2329;
}
.action-desc {
  margin-top: 10rpx;
  font-size: 22rpx;
  color: #909399;
}
.quick {
  margin-top: 24rpx;
  background: #ffffff;
  border-radius: 20rpx;
  padding: 32rpx 28rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.quick-text {
  font-size: 30rpx;
  color: #1f2329;
}
.quick-arrow {
  font-size: 36rpx;
  color: #c0c4cc;
}
.notice {
  margin-top: 24rpx;
  background: #fdf3e7;
  color: #b96a1b;
  border-radius: 16rpx;
  padding: 24rpx 28rpx;
  font-size: 24rpx;
  line-height: 1.6;
}
.footer {
  margin-top: 64rpx;
  text-align: center;
  font-size: 22rpx;
  color: #c0c4cc;
}
</style>
