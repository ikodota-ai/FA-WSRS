<template>
  <view class="list-page" :style="rootStyle">
    <template v-if="isEmployee">
      <view class="enterprise-head">
        <view class="f-eyebrow">ENTERPRISE RECORDS</view>
        <view class="enterprise-title">记录与待办</view>
        <view class="enterprise-sub">只显示当前账号有权处理的企业记录。</view>
      </view>
      <view class="record-list">
        <view v-for="link in recordLinks" :key="link.key" class="record-card" @click="openRecord(link.url)">
          <view class="record-mark">{{ recordMark(link.key) }}</view>
          <view class="record-main">
            <view class="record-title">{{ link.title }}</view>
            <view class="record-desc">{{ link.description }}</view>
          </view>
          <text class="record-arrow">›</text>
        </view>
      </view>
      <view class="record-note">没有仓库或商城权限时，仍可查看明确分配给自己的风险预警和站内消息。</view>
    </template>

    <template v-else>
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
    </template>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';
import { onPullDownRefresh, onReachBottom, onShow } from '@dcloudio/uni-app';
import { reactive, ref } from 'vue';
import { pageSale } from '@/api/sale';
import type { SaleOrderVO } from '@/api/types';
import { getUser } from '@/store/user';
import { loadBrand } from '@/store/brand';
import { correctWorkspace } from '@/store/workspace';
import { ensurePageAccess } from '@/access/routeGuard';
import { enterpriseRecordLinks, recordPageTitle, type EnterpriseRecordLink } from '@/access/workspaceUtils';

const { rootStyle } = useTheme();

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
const isEmployee = ref(false);
const recordLinks = ref<EnterpriseRecordLink[]>([]);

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
  if (!ensurePageAccess('pages/sale/list')) return;
  const user = getUser();
  isEmployee.value = user?.identity === 'employee';
  correctWorkspace(user?.identity);
  uni.setNavigationBarTitle({ title: recordPageTitle(user?.identity) });
  void loadBrand(false, user?.tenantId);
  if (isEmployee.value) {
    recordLinks.value = enterpriseRecordLinks(user?.permissions || []);
    return;
  }
  reload();
});

onPullDownRefresh(() => {
  if (isEmployee.value) {
    uni.stopPullDownRefresh();
    return;
  }
  reload();
});
onReachBottom(() => {
  if (!isEmployee.value) loadMore();
});

function openRecord(url: string) {
  uni.navigateTo({ url });
}

function recordMark(key: EnterpriseRecordLink['key']): string {
  return { risk: '控', 'warehouse-orders': '仓', 'mall-orders': '单', appearance: '肤', messages: '讯' }[key];
}
</script>

<style scoped>
.enterprise-head { padding: 18rpx 6rpx 30rpx; }
.enterprise-title { margin-top: 10rpx; font-size: 44rpx; font-weight: 680; letter-spacing: -1rpx; }
.enterprise-sub { margin-top: 12rpx; color: var(--f-muted); font-size: 23rpx; }
.record-list { display: grid; gap: 16rpx; }
.record-card { display: flex; align-items: center; gap: 20rpx; padding: 26rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); box-shadow: var(--f-shadow); }
.record-mark { width: 62rpx; height: 62rpx; flex: 0 0 62rpx; display: grid; place-items: center; border-radius: 14rpx; background: var(--f-surface-2); color: var(--f-primary); font-size: 23rpx; font-weight: 680; }
.record-main { flex: 1; min-width: 0; }
.record-title { color: var(--f-text); font-size: 28rpx; font-weight: 650; }
.record-desc { margin-top: 8rpx; color: var(--f-muted); font-size: 21rpx; line-height: 1.5; }
.record-arrow { color: var(--f-muted); font-size: 40rpx; }
.record-note { margin-top: 24rpx; padding: 22rpx 24rpx; border-left: 5rpx solid var(--f-primary); background: color-mix(in srgb, var(--f-primary) 7%, transparent); color: var(--f-text-2); font-size: 22rpx; line-height: 1.65; }
.list-page {
  min-height: 100vh;
  background: var(--f-bg);
  padding: 0 24rpx 48rpx;
}
.filter-bar {
  display: flex;
  background: var(--f-surface);
  border-radius: 0 0 20rpx 20rpx;
  margin: 0 -24rpx;
  padding: 16rpx 24rpx;
}
.filter-tab {
  flex: 1;
  text-align: center;
  padding: 16rpx 0;
  font-size: 26rpx;
  color: var(--f-text-2);
}
.filter-tab.active {
  color: var(--f-primary);
  font-weight: 600;
}
.date-bar {
  display: flex;
  gap: 16rpx;
  padding: 20rpx 0;
}
.date-chip {
  padding: 10rpx 28rpx;
  background: var(--f-surface);
  border-radius: 28rpx;
  font-size: 24rpx;
  color: var(--f-text-2);
}
.date-chip.active {
  background: var(--f-primary);
  color: var(--f-primary-contrast);
}
.empty {
  text-align: center;
  color: var(--f-muted);
  font-size: 26rpx;
  padding: 96rpx 0;
}
.order-card {
  background: var(--f-surface);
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
  color: var(--f-text);
}
.order-status {
  font-size: 22rpx;
  padding: 4rpx 16rpx;
  border-radius: 8rpx;
}
.st-ok {
  background: var(--f-success-soft);
  color: var(--f-success);
}
.st-partial {
  background: var(--f-warning-soft);
  color: var(--f-warning);
}
.st-voided {
  background: var(--f-danger-soft);
  color: var(--f-danger);
}
.order-body {
  margin-top: 16rpx;
  display: flex;
  justify-content: space-between;
  font-size: 26rpx;
  color: var(--f-text-2);
}
.order-foot {
  margin-top: 16rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.order-time {
  font-size: 22rpx;
  color: var(--f-muted);
}
.order-amount {
  font-size: 32rpx;
  font-weight: 700;
  color: var(--f-danger);
}
.load-more {
  text-align: center;
  font-size: 24rpx;
  color: var(--f-muted);
  padding: 24rpx 0;
}
</style>
