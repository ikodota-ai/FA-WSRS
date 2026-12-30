<template>
  <view class="list-page">
    <view class="filter-bar">
      <view
        v-for="tab in statusTabs"
        :key="tab.value"
        class="filter-tab"
        :class="{ active: query.status === tab.value }"
        @click="switchStatus(tab.value)"
      >
        {{ tab.label }}
      </view>
    </view>
    <view class="date-bar">
      <view
        v-for="chip in dateChips"
        :key="chip.label"
        class="date-chip"
        :class="{ active: activeChip === chip.label }"
        @click="switchChip(chip)"
      >
        {{ chip.label }}
      </view>
    </view>

    <view v-if="!loading && orders.length === 0" class="empty">暂无单据</view>

    <view v-for="order in orders" :key="order.id" class="order-card" @click="goDetail(order.id)">
      <view class="order-head">
        <text class="order-no">{{ order.orderNo }}</text>
        <text class="order-status" :class="statusClass(order.status)">{{ statusLabel(order.status) }}</text>
      </view>
      <view class="order-body">
        <text>业务日期 {{ order.bizDate }}</text>
        <text>{{ order.source === 'ocr' ? 'OCR' : '扫码' }} · {{ order.totalQty }} 件</text>
      </view>
      <view class="order-foot">
        <text class="order-time">{{ order.createTime }}</text>
        <text class="order-amount">¥{{ order.totalAmount }}</text>
      </view>
    </view>

    <view v-if="orders.length > 0" class="load-more" @click="loadMore">
      {{ loadingMore ? '加载中…' : noMore ? '没有更多了' : '加载更多' }}
    </view>
  </view>
</template>

<script setup lang="ts">
import { onPullDownRefresh, onReachBottom, onShow } from '@dcloudio/uni-app';
import { reactive, ref } from 'vue';
import { pageSale } from '@/api/sale';
import type { SaleOrderVO } from '@/api/types';
import { getUser, isLoggedIn } from '@/store/user';

const statusTabs = [
  { label: '全部', value: '' },
  { label: '已提交', value: 'submitted' },
  { label: '部分退货', value: 'partial_returned' },
  { label: '已作废', value: 'voided' }
];

const dateChips = [
  { label: '今天', days: 0 },
  { label: '近7天', days: 6 },
  { label: '近30天', days: 29 },
  { label: '全部', days: -1 }
];

const orders = ref<SaleOrderVO[]>([]);
const loading = ref(false);
const loadingMore = ref(false);
const noMore = ref(false);
const activeChip = ref('今天');

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  startDate: '',
  endDate: '',
  status: ''
});

function fmt(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return date.getFullYear() + '-' + month + '-' + day;
}

function switchChip(chip: { label: string; days: number }) {
  activeChip.value = chip.label;
  if (chip.days < 0) {
    query.startDate = '';
    query.endDate = '';
  } else {
    const end = new Date();
    const start = new Date();
    start.setDate(start.getDate() - chip.days);
    query.startDate = fmt(start);
    query.endDate = fmt(end);
  }
  reload();
}

function switchStatus(status: string) {
  query.status = status;
  reload();
}

async function fetchList(append: boolean) {
  if (append) {
    loadingMore.value = true;
  } else {
    loading.value = true;
  }
  try {
    const res = await pageSale({ ...query });
    if (append) {
      orders.value = orders.value.concat(res.rows);
    } else {
      orders.value = res.rows;
    }
    noMore.value = orders.value.length >= res.total;
  } catch (e) {
    // request 层已提示
  } finally {
    loading.value = false;
    loadingMore.value = false;
    uni.stopPullDownRefresh();
  }
}

function reload() {
  query.pageNum = 1;
  noMore.value = false;
  fetchList(false);
}

function loadMore() {
  if (loadingMore.value || noMore.value) return;
  query.pageNum += 1;
  fetchList(true);
}

function goDetail(id: number) {
  uni.navigateTo({ url: '/pages/sale/detail?id=' + id });
}

function statusLabel(status: string): string {
  if (status === 'submitted') return '已提交';
  if (status === 'partial_returned') return '部分退货';
  if (status === 'voided') return '已作废';
  return status;
}

function statusClass(status: string): string {
  if (status === 'voided') return 'st-voided';
  if (status === 'partial_returned') return 'st-partial';
  return 'st-ok';
}

onShow(() => {
  if (!isLoggedIn()) {
    uni.reLaunch({ url: '/pages/login/index' });
    return;
  }
  if (getUser()?.identity === 'employee') {
    uni.reLaunch({ url: '/pages/warehouse/orders' });
    return;
  }
  reload();
});

onPullDownRefresh(() => reload());
onReachBottom(() => loadMore());
</script>

<style scoped>
.list-page {
  min-height: 100vh;
  background: #f5f6fa;
  padding: 0 24rpx 48rpx;
}
.filter-bar {
  display: flex;
  background: #ffffff;
  border-radius: 0 0 20rpx 20rpx;
  margin: 0 -24rpx;
  padding: 16rpx 24rpx;
}
.filter-tab {
  flex: 1;
  text-align: center;
  padding: 16rpx 0;
  font-size: 26rpx;
  color: #606266;
}
.filter-tab.active {
  color: #2b6cb0;
  font-weight: 600;
}
.date-bar {
  display: flex;
  gap: 16rpx;
  padding: 20rpx 0;
}
.date-chip {
  padding: 10rpx 28rpx;
  background: #ffffff;
  border-radius: 28rpx;
  font-size: 24rpx;
  color: #606266;
}
.date-chip.active {
  background: #2b6cb0;
  color: #ffffff;
}
.empty {
  text-align: center;
  color: #a0a4ab;
  font-size: 26rpx;
  padding: 96rpx 0;
}
.order-card {
  background: #ffffff;
  border-radius: 20rpx;
  padding: 28rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.order-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.order-no {
  font-size: 28rpx;
  font-weight: 600;
  color: #1f2329;
}
.order-status {
  font-size: 22rpx;
  padding: 4rpx 16rpx;
  border-radius: 8rpx;
}
.st-ok {
  background: #e8f5ec;
  color: #2a9d5c;
}
.st-partial {
  background: #fdf3e7;
  color: #b96a1b;
}
.st-voided {
  background: #fdecec;
  color: #e65d57;
}
.order-body {
  margin-top: 16rpx;
  display: flex;
  justify-content: space-between;
  font-size: 26rpx;
  color: #606266;
}
.order-foot {
  margin-top: 16rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.order-time {
  font-size: 22rpx;
  color: #a0a4ab;
}
.order-amount {
  font-size: 32rpx;
  font-weight: 700;
  color: #e65d57;
}
.load-more {
  text-align: center;
  font-size: 24rpx;
  color: #a0a4ab;
  padding: 24rpx 0;
}
</style>
