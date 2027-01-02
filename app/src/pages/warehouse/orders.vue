<template>
  <view class="page" :style="rootStyle">
    <view class="filter-card">
      <view class="filter-row">
        <picker v-if="warehouses.length" :range="warehouses" range-key="name" @change="onWarehouseChange">
          <view class="warehouse-picker">{{ selectedWarehouse?.name || '选择仓库' }} ›</view>
        </picker>
        <text class="home-link" @click="goHome">首页</text>
      </view>
      <view class="search-row">
        <input v-model="query.keyword" class="search-input" placeholder="销售单号/外部订单号" confirm-type="search" @confirm="reload" />
        <view class="search-btn" @click="reload">查询</view>
      </view>
      <view class="status-row">
        <text
          v-for="tab in statusTabs"
          :key="tab.value"
          class="status-chip"
          :class="{ active: query.status === tab.value }"
          @click="switchStatus(tab.value)"
        >{{ tab.label }}</text>
      </view>
    </view>

    <view v-if="!loading && !orders.length" class="empty">暂无仓库发货记录</view>

    <view v-for="order in orders" :key="order.id" class="order-card" @click="goDetail(order.id)">
      <view class="order-head">
        <text class="order-no">{{ order.orderNo }}</text>
        <text class="order-status" :class="statusClass(order.status)">{{ statusLabel(order.status) }}</text>
      </view>
      <view class="order-body">
        <text>{{ order.reportOperatorName || '企业员工' }} · {{ order.totalQty }} 件</text>
        <text>{{ order.bizDate }}</text>
      </view>
      <view class="order-foot">
        <text>{{ order.createTime }}</text>
        <text class="amount">¥{{ order.totalAmount }}</text>
      </view>
    </view>

    <view v-if="orders.length" class="load-more" @click="loadMore">
      {{ loadingMore ? '加载中…' : noMore ? '没有更多了' : '加载更多' }}
    </view>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';
import { computed, ref } from 'vue';
import { onPullDownRefresh, onReachBottom, onShow } from '@dcloudio/uni-app';
import { getWarehouseOptions, pageWarehouseOrders } from '@/api/warehouse';
import type { SaleOrderVO, StoreOption } from '@/api/types';
import { ensurePageAccess } from '@/access/routeGuard';

const { rootStyle } = useTheme();

const statusTabs = [
  { label: '全部', value: '' },
  { label: '已提交', value: 'submitted' },
  { label: '部分退货', value: 'partial_returned' },
  { label: '已作废', value: 'voided' }
];

const warehouses = ref<StoreOption[]>([]);
const warehouseId = ref(0);
const orders = ref<SaleOrderVO[]>([]);
const loading = ref(false);
const loadingMore = ref(false);
const noMore = ref(false);
const query = ref({ pageNum: 1, pageSize: 10, status: '', keyword: '' });

const selectedWarehouse = computed(() => warehouses.value.find((item) => item.id === warehouseId.value));

async function loadOptions() {
  warehouses.value = await getWarehouseOptions();
  if (!warehouses.value.length) return;
  const lastId = Number(uni.getStorageSync('warehouse-last-id') || 0);
  const selected = warehouses.value.find((item) => item.id === lastId) || warehouses.value[0];
  warehouseId.value = selected.id;
  await reload();
}

function onWarehouseChange(event: { detail: { value: string | number } }) {
  const selected = warehouses.value[Number(event.detail.value)];
  if (!selected) return;
  warehouseId.value = selected.id;
  uni.setStorageSync('warehouse-last-id', selected.id);
  void reload();
}

function switchStatus(status: string) {
  query.value.status = status;
  void reload();
}

async function fetchList(append: boolean) {
  if (!warehouseId.value) return;
  if (append) loadingMore.value = true;
  else loading.value = true;
  try {
    const res = await pageWarehouseOrders({ ...query.value, warehouseId: warehouseId.value });
    orders.value = append ? orders.value.concat(res.rows) : res.rows;
    noMore.value = orders.value.length >= res.total;
  } finally {
    loading.value = false;
    loadingMore.value = false;
    uni.stopPullDownRefresh();
  }
}

async function reload() {
  query.value.pageNum = 1;
  noMore.value = false;
  await fetchList(false);
}

function loadMore() {
  if (loadingMore.value || noMore.value) return;
  query.value.pageNum += 1;
  void fetchList(true);
}

function goDetail(id: number) {
  uni.navigateTo({ url: `/pages/sale/detail?id=${id}` });
}

function goHome() {
  uni.switchTab({ url: '/pages/index/index' });
}

function statusLabel(status: string) {
  return statusTabs.find((tab) => tab.value === status)?.label || status;
}

function statusClass(status: string) {
  if (status === 'voided') return 'st-voided';
  if (status === 'partial_returned') return 'st-partial';
  return 'st-ok';
}

onShow(() => {
  if (!ensurePageAccess('pages/warehouse/orders')) return;
  if (!warehouses.value.length) void loadOptions().catch(() => {});
});

onPullDownRefresh(() => void reload());
onReachBottom(loadMore);
</script>

<style scoped>
.page { min-height: 100vh; background: var(--f-bg); padding: 24rpx 24rpx 48rpx; box-sizing: border-box; }
.filter-card { background: var(--f-surface); border-radius: 20rpx; padding: 24rpx; margin-bottom: 20rpx; }
.filter-row { display: flex; justify-content: space-between; align-items: center; }
.warehouse-picker { font-size: 30rpx; font-weight: 600; color: var(--f-text); }
.home-link { color: var(--f-primary); font-size: 24rpx; }
.search-row { display: flex; gap: 16rpx; margin-top: 20rpx; }
.search-input { flex: 1; height: 72rpx; background: var(--f-bg); border-radius: 12rpx; padding: 0 20rpx; font-size: 24rpx; }
.search-btn { width: 104rpx; height: 72rpx; line-height: 72rpx; text-align: center; background: var(--f-primary); color: var(--f-primary-contrast); border-radius: 12rpx; font-size: 26rpx; }
.status-row { display: flex; gap: 14rpx; margin-top: 20rpx; }
.status-chip { padding: 8rpx 24rpx; background: var(--f-bg); color: var(--f-text-2); border-radius: 28rpx; font-size: 24rpx; }
.status-chip.active { background: var(--f-primary-soft); color: var(--f-primary); font-weight: 600; }
.empty { text-align: center; color: var(--f-muted); font-size: 26rpx; padding: 96rpx 0; }
.order-card { background: var(--f-surface); border-radius: 20rpx; padding: 28rpx; margin-bottom: 20rpx; box-shadow: 0 6rpx 24rpx rgba(31,35,41,.06); }
.order-head, .order-body, .order-foot { display: flex; justify-content: space-between; align-items: center; }
.order-no { font-size: 28rpx; font-weight: 600; color: var(--f-text); }
.order-status { font-size: 24rpx; }
.st-ok { color: var(--f-success); }
.st-partial { color: var(--f-warning); }
.st-voided { color: var(--f-danger); }
.order-body { margin-top: 18rpx; color: var(--f-text-2); font-size: 25rpx; }
.order-foot { margin-top: 14rpx; color: var(--f-muted); font-size: 22rpx; }
.amount { color: var(--f-text); font-size: 28rpx; }
.load-more { text-align: center; color: var(--f-muted); font-size: 24rpx; padding: 24rpx; }
</style>
