<template>
  <view class="home-page">
    <view class="header">
      <view>
        <view class="hello">{{ greeting }}，{{ user?.displayName || '同事' }}</view>
        <view class="sub">
          <text v-if="user?.storeName">{{ user.storeName }} · </text>{{ identityLabel(user?.identity) }}账号
        </view>
      </view>
      <view class="notify-entry" @click="goNotify">
        消息<text v-if="unreadCount > 0" class="notify-badge">{{ unreadCount > 99 ? '99+' : unreadCount }}</text>
      </view>
    </view>

    <view v-if="isEmployee" class="actions">
      <view v-if="canShip" class="action-card primary" @click="goWarehouse('ship')">
        <view class="action-icon">📦</view>
        <view class="action-title">仓库发货扫码</view>
        <view class="action-desc">逐码暂存，确认后统一上报</view>
      </view>
      <view v-if="canShip && canViewMall" class="action-card" @click="goMallOrders">
        <view class="action-icon">🛒</view>
        <view class="action-title">商城订单拣货</view>
        <view class="action-desc">按履约单扫码，发货即上报</view>
      </view>
      <view v-if="canReturn" class="action-card" @click="goWarehouse('return')">
        <view class="action-icon">↩️</view>
        <view class="action-title">仓库退货收货</view>
        <view class="action-desc">扫溯源码定位原销售单</view>
      </view>
    </view>

    <view v-else class="actions">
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
      <text class="quick-text">📋 {{ isEmployee ? '查看仓库发货记录' : '查看销售单据' }}</text>
      <text class="quick-arrow">›</text>
    </view>

    <view v-if="isEmployee && !canShip && !canReturn" class="notice">当前账号没有仓库发货或退货权限，请联系企业管理员分配角色和仓库数据范围。</view>
    <view v-else-if="isEmployee" class="notice">仓库单属于企业直营，不记录门店营业员，也不产生店员佣金。只能操作已授权的仓库。</view>
    <view v-else-if="user?.identity === 'merchant'" class="notice">商家可选择名下门店代报销售、查询单据；提交前请确认本次领奖归属员工。</view>

    <view class="footer">{{ brand.platformName }}</view>
  </view>
</template>

<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app';
import { computed, ref } from 'vue';
import { loadBrand } from '@/store/brand';
import { getNotifyUnreadCount } from '@/api/notify';
import type { BrandInfo, LoginResult } from '@/api/types';
import { getUser, identityLabel, isLoggedIn } from '@/store/user';

const user = ref<LoginResult | null>(null);
const unreadCount = ref(0);
const brand = ref<BrandInfo>({ platformName: '', logo: '', servicePhone: '' });

const greeting = computed(() => {
  const hour = new Date().getHours();
  if (hour < 6) return '夜深了';
  if (hour < 12) return '早上好';
  if (hour < 18) return '下午好';
  return '晚上好';
});

const isEmployee = computed(() => user.value?.identity === 'employee');
const canShip = computed(() => hasPermission('fawrs:warehouse:ship'));
const canReturn = computed(() => hasPermission('fawrs:warehouse:return'));
const canViewMall = computed(() => hasPermission('fawrs:mallOrder:list'));

function hasPermission(permission: string): boolean {
  const permissions = user.value?.permissions || [];
  return permissions.includes(permission) || permissions.includes('*:*:*');
}

function goWarehouse(page: 'ship' | 'return') {
  uni.navigateTo({ url: `/pages/warehouse/${page}` });
}

function goMallOrders() {
  uni.navigateTo({ url: '/pages/warehouse/mall-orders' });
}

function goScan() {
  uni.navigateTo({ url: '/pages/sale/scan' });
}

function ocrTodo() {
  uni.navigateTo({ url: '/pages/sale/ocr' });
}

function goSalesperson() {
  uni.navigateTo({ url: '/pages/org/salesperson' });
}

function goList() {
  if (isEmployee.value) {
    uni.navigateTo({ url: '/pages/warehouse/orders' });
  } else {
    uni.switchTab({ url: '/pages/sale/list' });
  }
}

function goNotify() {
  uni.navigateTo({ url: '/pages/notify/index' });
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
.home-page {
  min-height: 100vh;
  background: #f5f6fa;
  padding: 32rpx;
  box-sizing: border-box;
}
.header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  padding: 24rpx 8rpx 32rpx;
}
.notify-entry { position: relative; color: #2b6cb0; font-size: 25rpx; padding: 12rpx 18rpx; background: #fff; border-radius: 28rpx; }
.notify-badge { margin-left: 8rpx; color: #fff; background: #e65d57; border-radius: 18rpx; padding: 2rpx 10rpx; font-size: 20rpx; }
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
  flex-wrap: wrap;
  gap: 24rpx;
}
.action-card {
  flex: 1 1 40%;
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
