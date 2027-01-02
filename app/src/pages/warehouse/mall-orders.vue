<template>
  <view class="page" :style="rootStyle">
    <view class="card filters">
      <picker v-if="warehouses.length" :range="warehouses" range-key="name" @change="onWarehouseChange">
        <view class="picker-value">{{ selectedWarehouse?.name || '请选择仓库' }} ›</view>
      </picker>
      <view v-else class="empty-inline">当前账号没有已授权仓库</view>
      <view class="search-row">
        <input v-model="keyword" class="search-input" placeholder="外部订单号/归属店员" confirm-type="search" @confirm="loadOrders" />
        <view class="search-btn" @click="loadOrders">搜索</view>
      </view>
      <view class="status-row">
        <text :class="['status-chip', status === '' && 'active']" @click="changeStatus('')">待处理</text>
        <text :class="['status-chip', status === 'PENDING' && 'active']" @click="changeStatus('PENDING')">待发货</text>
        <text :class="['status-chip', status === 'PARTIAL_SHIPPED' && 'active']" @click="changeStatus('PARTIAL_SHIPPED')">部分发货</text>
        <text :class="['status-chip', status === 'SHIPPED' && 'active']" @click="changeStatus('SHIPPED')">已发完</text>
      </view>
    </view>

    <view v-if="loading" class="empty">加载中…</view>
    <view v-else-if="!orders.length" class="empty">没有符合条件的履约订单</view>
    <view v-for="row in orders" :key="row.order.id" class="order-card">
      <view class="order-head">
        <text class="order-no">{{ row.order.externalOrderNo }}</text>
        <text :class="['status-tag', row.order.status]">{{ statusLabel(row.order.status) }}</text>
      </view>
      <view class="order-meta">归属店员：{{ row.order.salespersonName || '—' }}</view>
      <view class="order-items">
        <view v-for="item in row.items.slice(0, 3)" :key="item.id" class="item-line">
          {{ item.productName }} · {{ item.colorName }}/{{ item.sizeName }}
          <text>{{ item.shippedQty }}/{{ item.orderedQty }}</text>
        </view>
        <view v-if="row.items.length > 3" class="more">等 {{ row.items.length }} 个 SKU</view>
      </view>
      <view class="order-footer">
        <text>订购 {{ row.orderedQty }} · 已发 {{ row.shippedQty }} · 剩余 {{ row.remainingQty }}</text>
        <button class="ship-btn" :disabled="!warehouseId || !['PENDING', 'PARTIAL_SHIPPED'].includes(row.order.status)" @click="goShip(row.order.id)">
          扫码拣货
        </button>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';
import { computed, ref } from 'vue';
import { onShow } from '@dcloudio/uni-app';
import { getWarehouseOptions } from '@/api/warehouse';
import { pageMallOrders, type MallOrderVO } from '@/api/mall';
import type { StoreOption } from '@/api/types';
import { ensurePageAccess } from '@/access/routeGuard';

const { rootStyle } = useTheme();

const warehouses = ref<StoreOption[]>([]);
const warehouseId = ref(0);
const keyword = ref('');
const status = ref('');
const orders = ref<MallOrderVO[]>([]);
const loading = ref(false);
const selectedWarehouse = computed(() => warehouses.value.find((item) => item.id === warehouseId.value));

const STATUS_LABELS: Record<string, string> = {
  PENDING: '待发货',
  PARTIAL_SHIPPED: '部分发货',
  SHIPPED: '溯源商品已发完',
  CLOSED: '余量已关闭',
  CANCELLED: '已取消'
};

function statusLabel(value: string) {
  return STATUS_LABELS[value] || value;
}

async function loadWarehouses() {
  warehouses.value = await getWarehouseOptions();
  if (!warehouses.value.length) return;
  const lastId = Number(uni.getStorageSync('warehouse-last-id') || 0);
  warehouseId.value = warehouses.value.find((item) => item.id === lastId)?.id || warehouses.value[0].id;
}

async function loadOrders() {
  if (!warehouseId.value) return;
  loading.value = true;
  try {
    const result = await pageMallOrders({
      warehouseId: warehouseId.value,
      keyword: keyword.value.trim(),
      status: status.value
    });
    orders.value = result.rows || [];
  } finally {
    loading.value = false;
  }
}

function onWarehouseChange(event: { detail: { value: string | number } }) {
  const selected = warehouses.value[Number(event.detail.value)];
  if (!selected) return;
  warehouseId.value = selected.id;
  uni.setStorageSync('warehouse-last-id', selected.id);
  void loadOrders();
}

function changeStatus(value: string) {
  status.value = value;
  void loadOrders();
}

function goShip(id: number) {
  uni.navigateTo({ url: `/pages/warehouse/ship?mallOrderId=${id}` });
}

onShow(() => {
  if (!ensurePageAccess('pages/warehouse/mall-orders')) return;
  void (async () => {
    await loadWarehouses();
    await loadOrders();
  })();
});
</script>

<style scoped>
.page { min-height: 100vh; background: var(--f-bg); padding: 24rpx; }
.card, .order-card { background: var(--f-surface); border-radius: 20rpx; padding: 26rpx; margin-bottom: 20rpx; box-shadow: 0 6rpx 24rpx rgba(31,35,41,.06); }
.picker-value { font-size: 30rpx; font-weight: 600; color: var(--f-text); padding-bottom: 20rpx; }
.search-row { display: flex; gap: 14rpx; }
.search-input { flex: 1; height: 72rpx; background: var(--f-bg); border-radius: 12rpx; padding: 0 20rpx; font-size: 26rpx; }
.search-btn { width: 112rpx; height: 72rpx; line-height: 72rpx; text-align: center; background: var(--f-primary); color: var(--f-primary-contrast); border-radius: 12rpx; font-size: 26rpx; }
.status-row { display: flex; gap: 12rpx; margin-top: 20rpx; flex-wrap: wrap; }
.status-chip { padding: 10rpx 22rpx; background: var(--f-surface-2); color: var(--f-text-2); border-radius: 28rpx; font-size: 24rpx; }
.status-chip.active { background: var(--f-primary-soft); color: var(--f-primary); font-weight: 600; }
.order-head { display: flex; justify-content: space-between; gap: 16rpx; align-items: center; }
.order-no { font-size: 29rpx; font-weight: 700; color: var(--f-text); word-break: break-all; }
.status-tag { font-size: 22rpx; color: var(--f-primary); background: var(--f-primary-soft); border-radius: 20rpx; padding: 8rpx 16rpx; white-space: nowrap; }
.status-tag.PARTIAL_SHIPPED { color: var(--f-warning); background: var(--f-warning-soft); }
.status-tag.SHIPPED { color: var(--f-success); background: var(--f-success-soft); }
.order-meta { margin-top: 12rpx; color: var(--f-muted); font-size: 23rpx; }
.order-items { margin-top: 18rpx; padding-top: 16rpx; border-top: 1rpx solid var(--f-line); }
.item-line { display: flex; justify-content: space-between; gap: 16rpx; font-size: 25rpx; color: var(--f-text-2); line-height: 1.8; }
.item-line text { color: var(--f-primary); white-space: nowrap; }
.more { color: var(--f-muted); font-size: 23rpx; margin-top: 6rpx; }
.order-footer { margin-top: 20rpx; display: flex; justify-content: space-between; align-items: center; gap: 16rpx; }
.order-footer > text { color: var(--f-text-2); font-size: 24rpx; }
.ship-btn { margin: 0; background: var(--f-primary); color: var(--f-primary-contrast); font-size: 25rpx; border-radius: 32rpx; padding: 0 30rpx; height: 66rpx; line-height: 66rpx; }
.ship-btn[disabled] { opacity: .45; }
.empty, .empty-inline { color: var(--f-muted); font-size: 26rpx; text-align: center; padding: 40rpx 0; }
</style>
