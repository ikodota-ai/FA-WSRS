<template>
  <view class="f-page risk-page" :style="rootStyle">
    <view class="page-head">
      <view class="f-eyebrow">AFTER-SALES RISK</view>
      <view class="page-title">风险中心</view>
      <view class="page-sub">重复退货、异常激活与负责人复核</view>
    </view>

    <view class="search-box">
      <input v-model="keyword" class="search-input" placeholder="搜索对象名称" confirm-type="search" @confirm="reload" />
      <view class="search-btn" @click="reload">查询</view>
    </view>

    <view class="status-tabs">
      <view v-for="tab in tabs" :key="tab.value || 'ALL'"
        :class="['status-tab', { active: status === tab.value }]"
        @click="changeStatus(tab.value)">{{ tab.label }}</view>
    </view>

    <view v-if="rows.length === 0 && !loading" class="f-empty">当前筛选下没有风险记录</view>
    <view v-for="item in rows" :key="item.id" class="risk-card" @click="openDetail(item.id)">
      <view class="risk-top">
        <view class="risk-type">{{ typeText(item.type) }}</view>
        <view :class="['risk-status', item.status === 'OPEN' ? 'open' : 'released']">
          {{ item.status === 'OPEN' ? '待复核' : '已解除' }}
        </view>
      </view>
      <view class="risk-target">{{ item.targetName || `预警 #${item.id}` }}</view>
      <view class="risk-metrics">
        <text>触发 <b>{{ item.triggerCount || 0 }}</b> 次</text>
        <text>阈值 {{ item.thresholdCount || 0 }} 次</text>
      </view>
      <view class="risk-foot">
        <text class="f-code">{{ formatTime(item.createTime) }}</text>
        <text class="risk-arrow">查看详情 ›</text>
      </view>
    </view>

    <view v-if="loading" class="f-loading">加载中…</view>
    <view v-else-if="rows.length > 0 && rows.length >= total" class="f-loading">没有更多了</view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { onPullDownRefresh, onReachBottom, onShow } from '@dcloudio/uni-app';
import { pageRiskAlerts, type RiskAlert } from '@/api/risk';
import { ensurePageAccess } from '@/access/routeGuard';
import { useTheme } from '@/store/theme';

const { rootStyle } = useTheme();
const tabs = [
  { value: 'OPEN', label: '待复核' },
  { value: 'RELEASED', label: '已解除' },
  { value: '', label: '全部' }
];
const status = ref('OPEN');
const keyword = ref('');
const rows = ref<RiskAlert[]>([]);
const total = ref(0);
const loading = ref(false);
const query = { pageNum: 1, pageSize: 15 };

function typeText(type?: string) {
  if (type === 'CODE') return '单码异常';
  if (type === 'STAFF') return '店员风险';
  if (type === 'STORE') return '门店风险';
  return '售后风险';
}

function formatTime(value?: string) {
  return (value || '').replace('T', ' ').slice(0, 16);
}

async function load(reset = false) {
  if (loading.value) return;
  if (reset) query.pageNum = 1;
  loading.value = true;
  try {
    const page = await pageRiskAlerts({ ...query, status: status.value, keyword: keyword.value.trim() });
    rows.value = reset ? page.rows || [] : rows.value.concat(page.rows || []);
    total.value = Number(page.total || 0);
  } finally {
    loading.value = false;
  }
}

function reload() { load(true); }

function changeStatus(value: string) {
  if (status.value === value) return;
  status.value = value;
  reload();
}

function openDetail(id: number) {
  uni.navigateTo({ url: `/pages/risk/detail?id=${id}` });
}

onShow(() => {
  if (!ensurePageAccess('pages/risk/list')) return;
  reload();
});
onPullDownRefresh(async () => { await load(true); uni.stopPullDownRefresh(); });
onReachBottom(() => {
  if (!loading.value && rows.value.length < total.value) {
    query.pageNum += 1;
    load(false);
  }
});
</script>

<style scoped>
.page-head { padding: 16rpx 4rpx 28rpx; }
.page-title { margin-top: 10rpx; font-size: 44rpx; font-weight: 680; letter-spacing: -2rpx; }
.page-sub { margin-top: 10rpx; color: var(--f-muted); font-size: 23rpx; }
.search-box { display: flex; gap: 12rpx; }
.search-input { flex: 1; height: 80rpx; padding: 0 24rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); font-size: 26rpx; }
.search-btn { width: 116rpx; height: 80rpx; line-height: 80rpx; text-align: center; border-radius: var(--f-radius); background: var(--f-text); color: var(--f-bg); font-size: 25rpx; }
.status-tabs { display: grid; grid-template-columns: repeat(3, 1fr); gap: 6rpx; margin: 22rpx 0 8rpx; padding: 6rpx; background: var(--f-surface-2); border-radius: var(--f-radius); }
.status-tab { padding: 14rpx 0; text-align: center; color: var(--f-muted); font-size: 24rpx; border-radius: calc(var(--f-radius) - 4rpx); }
.status-tab.active { background: var(--f-surface); color: var(--f-text); font-weight: 650; box-shadow: var(--f-shadow); }
.risk-card { margin-top: 18rpx; padding: 26rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); box-shadow: var(--f-shadow); }
.risk-top { display: flex; justify-content: space-between; align-items: center; }
.risk-type { color: var(--f-muted); font: 600 20rpx/1.2 ui-monospace, SFMono-Regular, Menlo, monospace; letter-spacing: 1rpx; }
.risk-status { padding: 6rpx 12rpx; border-radius: 6rpx; font-size: 20rpx; }
.risk-status.open { color: var(--f-warning); background: color-mix(in srgb, var(--f-warning) 11%, transparent); }
.risk-status.released { color: var(--f-success); background: color-mix(in srgb, var(--f-success) 11%, transparent); }
.risk-target { margin-top: 16rpx; font-size: 31rpx; font-weight: 650; }
.risk-metrics { display: flex; gap: 30rpx; margin-top: 14rpx; color: var(--f-muted); font-size: 23rpx; }
.risk-metrics b { color: var(--f-text); font-family: ui-monospace, monospace; }
.risk-foot { display: flex; justify-content: space-between; gap: 16rpx; margin-top: 22rpx; padding-top: 18rpx; border-top: 1rpx solid var(--f-line); color: var(--f-muted); font-size: 20rpx; }
.risk-arrow { color: var(--f-primary); white-space: nowrap; }
</style>
