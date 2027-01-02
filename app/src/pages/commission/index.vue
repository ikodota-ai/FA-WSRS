<template>
  <view class="commission-page" :style="rootStyle">
    <view v-if="!isStaff" class="empty-state">
      <view class="empty-title">仅店员账号可查看佣金</view>
      <view class="empty-sub">商家或门店账号请在管理后台查看企业佣金台账。</view>
    </view>

    <template v-else>
      <view class="hero">
        <view class="hero-label">本次可付款余额（元）</view>
        <view class="hero-amount">{{ money(summary.withdrawableFen) }}</view>
        <view class="hero-foot">
          <text>可付款 ¥{{ money(summary.availableFen) }}</text>
          <text>待追回 ¥{{ money(summary.recoveryOutstandingFen) }}</text>
        </view>
        <view class="bind-row">
          <view class="bind-state">
            <text class="bind-dot" :class="{ bound: binding.bound }"></text>
            {{ binding.bound ? '微信收款身份已绑定' : '未绑定微信收款身份' }}
          </view>
          <button class="bind-btn" :disabled="binding.configRequired" @click="bindWx">
            {{ binding.configRequired ? '待企业配置' : binding.bound ? '重新绑定' : '去绑定' }}
          </button>
        </view>
      </view>

      <view class="balance-grid">
        <view class="balance-item">
          <text class="balance-value">¥{{ money(summary.pendingFen) }}</text>
          <text class="balance-label">待结算</text>
        </view>
        <view class="balance-item">
          <text class="balance-value">¥{{ money(summary.frozenFen) }}</text>
          <text class="balance-label">风控冻结</text>
        </view>
        <view class="balance-item">
          <text class="balance-value">¥{{ money(summary.payingFen) }}</text>
          <text class="balance-label">付款处理中</text>
        </view>
        <view class="balance-item">
          <text class="balance-value">¥{{ money(summary.paidFen) }}</text>
          <text class="balance-label">累计已付</text>
        </view>
      </view>

      <view v-if="summary.recoveryOutstandingFen > 0" class="notice">
        退货产生的待追回佣金会优先抵扣后续可付款佣金；如有疑问请联系企业管理员。
      </view>

      <view class="main-tabs">
        <view v-for="tab in mainTabs" :key="tab.value" class="main-tab" :class="{ active: activeTab === tab.value }" @click="switchTab(tab.value)">
          {{ tab.label }}
        </view>
      </view>

      <scroll-view scroll-x class="status-scroll" :show-scrollbar="false">
        <view class="status-bar">
          <view v-for="tab in statusTabs" :key="tab.value" class="status-chip" :class="{ active: query.status === tab.value }" @click="switchStatus(tab.value)">
            {{ tab.label }}
          </view>
        </view>
      </scroll-view>

      <view v-if="!loading && rows.length === 0" class="empty-state compact">
        <view class="empty-title">暂无记录</view>
      </view>

      <view v-for="row in rows" :key="row.id" class="record-card">
        <template v-if="activeTab === 'records'">
          <view class="record-head">
            <text class="record-title">{{ row.productName || row.productCode || '销售佣金' }}</text>
            <text class="status-text" :class="statusClass(row.status)">{{ statusLabel(row.status) }}</text>
          </view>
          <view class="record-line">{{ [row.productCode, row.colorName, row.sizeName].filter(Boolean).join(' / ') || '商品信息未快照' }}</view>
          <view class="record-line">{{ row.orderNo || '销售单' }}<text v-if="row.uniqueValue"> · {{ row.uniqueValue }}</text></view>
          <view v-if="row.statusReason" class="reason">{{ row.statusReason }}</view>
          <view class="record-foot">
            <text class="muted">{{ row.status === 'PAID' && row.paidTime ? '付款于 ' + row.paidTime : '预计结算 ' + (row.expectedSettleTime || '—') }}</text>
            <text class="commission">+¥{{ money(row.amountFen) }}</text>
          </view>
          <view v-if="row.deductedFen > 0" class="deducted">已用于追回抵扣 ¥{{ money(row.deductedFen) }}</view>
        </template>

        <template v-else-if="activeTab === 'recoveries'">
          <view class="record-head">
            <text class="record-title">售后佣金追回 #{{ row.id }}</text>
            <text class="status-text" :class="statusClass(row.status)">{{ statusLabel(row.status) }}</text>
          </view>
          <view class="amount-row">
            <text>应追回 ¥{{ money(row.amountFen) }}</text>
            <text>已追回 ¥{{ money(row.recoveredFen) }}</text>
          </view>
          <view class="record-foot">
            <text class="muted">{{ row.createTime }}</text>
            <text class="recovery-amount">待追回 ¥{{ money(row.outstandingFen) }}</text>
          </view>
        </template>

        <template v-else>
          <view class="record-head">
            <text class="record-title">{{ channelLabel(row.channel) }}</text>
            <text class="status-text" :class="statusClass(row.status)">{{ statusLabel(row.status) }}</text>
          </view>
          <view class="record-line">{{ row.payoutNo }}</view>
          <view v-if="row.failReason" class="reason">{{ row.failReason }}</view>
          <view class="record-foot">
            <text class="muted">{{ row.successTime || row.requestTime }}</text>
            <text class="commission">¥{{ money(row.amountFen) }}</text>
          </view>
        </template>
      </view>

      <view v-if="rows.length > 0" class="load-more" @click="loadMore">
        {{ loadingMore ? '加载中…' : noMore ? '没有更多了' : '加载更多' }}
      </view>
      <view class="bottom-tip">佣金由企业管理员统一核对并发起付款，到账结果以微信支付为准。</view>
    </template>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';
import { onPullDownRefresh, onReachBottom, onShow } from '@dcloudio/uni-app';
import { computed, reactive, ref } from 'vue';
import {
  bindCommissionWx,
  getCommissionBinding,
  getCommissionSummary,
  pageCommissionPayouts,
  pageCommissionRecords,
  pageCommissionRecoveries,
  type CommissionBinding,
  type CommissionSummary
} from '@/api/commission';
import { getUser } from '@/store/user';
import { ensurePageAccess } from '@/access/routeGuard';

const { rootStyle } = useTheme();

const user = getUser();
const isStaff = computed(() => user?.identity === 'staff' && !!user.salespersonId);
const summary = ref<CommissionSummary>({
  pendingFen: 0,
  availableFen: 0,
  frozenFen: 0,
  payingFen: 0,
  paidFen: 0,
  recoveryOutstandingFen: 0,
  withdrawableFen: 0
});
const binding = ref<CommissionBinding>({ bound: false });
const activeTab = ref('records');
const rows = ref<any[]>([]);
const loading = ref(false);
const loadingMore = ref(false);
const noMore = ref(false);
const query = reactive({ pageNum: 1, pageSize: 10, status: '' });

const mainTabs = [
  { label: '佣金明细', value: 'records' },
  { label: '追回记录', value: 'recoveries' },
  { label: '付款记录', value: 'payouts' }
];

const recordStatuses = [
  { label: '全部', value: '' },
  { label: '待结算', value: 'PENDING' },
  { label: '可付款', value: 'AVAILABLE' },
  { label: '冻结', value: 'FROZEN' },
  { label: '处理中', value: 'PAYING' },
  { label: '已付款', value: 'PAID' },
  { label: '已取消', value: 'CANCELLED' }
];
const recoveryStatuses = [
  { label: '全部', value: '' },
  { label: '待追回', value: 'OPEN' },
  { label: '部分追回', value: 'PARTIAL' },
  { label: '已结清', value: 'SETTLED' }
];
const payoutStatuses = [
  { label: '全部', value: '' },
  { label: '处理中', value: 'PROCESSING' },
  { label: '结果未知', value: 'UNKNOWN' },
  { label: '成功', value: 'SUCCESS' },
  { label: '失败', value: 'FAILED' }
];
const statusTabs = computed(() => {
  if (activeTab.value === 'recoveries') return recoveryStatuses;
  if (activeTab.value === 'payouts') return payoutStatuses;
  return recordStatuses;
});

function money(fen?: number): string {
  return ((fen || 0) / 100).toFixed(2);
}

function statusLabel(status: string): string {
  const labels: Record<string, string> = {
    PENDING: '待结算',
    AVAILABLE: '可付款',
    FROZEN: '风控冻结',
    PAYING: '处理中',
    PAID: '已付款',
    CANCELLED: '已取消',
    OPEN: '待追回',
    PARTIAL: '部分追回',
    SETTLED: '已结清',
    CREATED: '待发送',
    PROCESSING: '处理中',
    UNKNOWN: '结果未知',
    SUCCESS: '成功',
    FAILED: '失败'
  };
  return labels[status] || status;
}

function statusClass(status: string): string {
  if (status === 'PAID' || status === 'SUCCESS' || status === 'AVAILABLE' || status === 'SETTLED') return 'ok';
  if (status === 'FROZEN' || status === 'FAILED' || status === 'OPEN' || status === 'CANCELLED') return 'danger';
  if (status === 'UNKNOWN' || status === 'PAYING' || status === 'PROCESSING' || status === 'PARTIAL') return 'warning';
  return 'muted';
}

function channelLabel(channel: string): string {
  if (channel === 'WX_TRANSFER') return '微信商家转账';
  if (channel === 'OFFLINE_WECHAT') return '线下微信付款';
  if (channel === 'OFFLINE_ALIPAY') return '线下支付宝付款';
  if (channel === 'OFFLINE_BANK') return '线下银行付款';
  if (channel === 'OFFLINE_CASH') return '线下现金付款';
  return '佣金付款';
}

async function loadSummary() {
  const [balance, bindStatus] = await Promise.all([getCommissionSummary(), getCommissionBinding()]);
  summary.value = balance;
  binding.value = bindStatus;
}

async function fetchList(append: boolean) {
  if (append) loadingMore.value = true;
  else loading.value = true;
  try {
    const params = { pageNum: query.pageNum, pageSize: query.pageSize, status: query.status };
    const res = activeTab.value === 'recoveries'
      ? await pageCommissionRecoveries(params)
      : activeTab.value === 'payouts'
        ? await pageCommissionPayouts(params)
        : await pageCommissionRecords(params);
    rows.value = append ? rows.value.concat(res.rows) : res.rows;
    noMore.value = rows.value.length >= res.total;
  } catch (e) {
    // request 层统一提示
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

function switchTab(tab: string) {
  if (activeTab.value === tab) return;
  activeTab.value = tab;
  query.status = '';
  reload();
}

function switchStatus(status: string) {
  query.status = status;
  reload();
}

function loadMore() {
  if (loadingMore.value || noMore.value) return;
  query.pageNum += 1;
  fetchList(true);
}

function bindWx() {
  // #ifdef MP-WEIXIN
  uni.login({
    provider: 'weixin',
    success: async (result) => {
      if (!result.code) {
        uni.showToast({ title: '未获取到微信登录凭证', icon: 'none' });
        return;
      }
      try {
        await bindCommissionWx(result.code);
        uni.showToast({ title: '收款身份已绑定', icon: 'success' });
        binding.value = await getCommissionBinding();
      } catch (e) {
        // request 层统一提示
      }
    },
    fail: () => uni.showToast({ title: '微信登录取消或失败', icon: 'none' })
  });
  // #endif
  // #ifndef MP-WEIXIN
  uni.showModal({
    title: '请在企业小程序中绑定',
    content: '微信收款身份需要通过企业上报小程序的微信登录完成绑定，H5 暂不支持。',
    showCancel: false
  });
  // #endif
}

onShow(() => {
  if (!ensurePageAccess('pages/commission/index')) return;
  loadSummary().catch(() => {});
  reload();
});

onPullDownRefresh(() => {
  if (!ensurePageAccess('pages/commission/index')) {
    uni.stopPullDownRefresh();
    return;
  }
  loadSummary().catch(() => {});
  reload();
});

onReachBottom(() => loadMore());
</script>

<style scoped>
.commission-page { min-height: 100vh; background: var(--f-bg); padding: 24rpx 24rpx 48rpx; box-sizing: border-box; }
.hero { background: linear-gradient(135deg, #c88732, #e8ae58); border-radius: 24rpx; padding: 36rpx 32rpx 28rpx; color: #fff; box-shadow: 0 12rpx 30rpx rgba(200, 135, 50, 0.22); }
.hero-label { font-size: 24rpx; opacity: 0.9; }
.hero-amount { margin-top: 8rpx; font-size: 64rpx; line-height: 1.2; font-weight: 700; }
.hero-foot { display: flex; gap: 36rpx; margin-top: 12rpx; font-size: 24rpx; opacity: 0.92; }
.bind-row { display: flex; align-items: center; justify-content: space-between; margin-top: 30rpx; padding-top: 24rpx; border-top: 1rpx solid rgba(255,255,255,0.25); }
.bind-state { display: flex; align-items: center; font-size: 24rpx; }
.bind-dot { width: 14rpx; height: 14rpx; border-radius: 50%; background: rgba(255,255,255,0.55); margin-right: 12rpx; }
.bind-dot.bound { background: #d8ffe5; }
.bind-btn { margin: 0; padding: 0 28rpx; height: 56rpx; line-height: 56rpx; border-radius: 28rpx; background: var(--f-surface); color: #a3661d; font-size: 24rpx; }
.bind-btn::after { border: none; }
.balance-grid { display: grid; grid-template-columns: repeat(4, 1fr); background: var(--f-surface); border-radius: 20rpx; margin-top: 20rpx; padding: 26rpx 8rpx; }
.balance-item { display: flex; flex-direction: column; align-items: center; }
.balance-value { font-size: 25rpx; font-weight: 600; color: var(--f-text); }
.balance-label { margin-top: 10rpx; font-size: 21rpx; color: var(--f-muted); }
.notice { margin-top: 18rpx; padding: 20rpx 24rpx; border-radius: 14rpx; background: var(--f-warning-soft); color: var(--f-warning); font-size: 23rpx; line-height: 1.6; }
.main-tabs { display: flex; margin-top: 28rpx; background: var(--f-surface); border-radius: 18rpx; padding: 8rpx; }
.main-tab { flex: 1; text-align: center; padding: 18rpx 0; font-size: 27rpx; color: var(--f-text-2); border-radius: 14rpx; }
.main-tab.active { background: var(--f-primary); color: var(--f-primary-contrast); font-weight: 600; }
.status-scroll { white-space: nowrap; margin: 20rpx -24rpx 0; width: auto; }
.status-bar { display: inline-flex; gap: 14rpx; padding: 0 24rpx 8rpx; }
.status-chip { display: inline-block; padding: 10rpx 24rpx; background: var(--f-surface); color: var(--f-text-2); border-radius: 28rpx; font-size: 23rpx; }
.status-chip.active { background: var(--f-primary-soft); color: var(--f-primary); font-weight: 600; }
.record-card { background: var(--f-surface); border-radius: 20rpx; padding: 28rpx; margin-top: 18rpx; box-shadow: 0 6rpx 24rpx rgba(31,35,41,0.05); }
.record-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 20rpx; }
.record-title { flex: 1; font-size: 29rpx; font-weight: 600; color: var(--f-text); }
.status-text { font-size: 23rpx; white-space: nowrap; }
.status-text.ok { color: #38a169; }
.status-text.danger { color: var(--f-danger); }
.status-text.warning { color: var(--f-warning); }
.status-text.muted { color: var(--f-muted); }
.record-line { margin-top: 12rpx; font-size: 24rpx; color: var(--f-muted); line-height: 1.5; word-break: break-all; }
.reason { margin-top: 14rpx; padding: 14rpx 18rpx; background: var(--f-danger-soft); color: var(--f-danger); border-radius: 10rpx; font-size: 23rpx; line-height: 1.5; }
.record-foot { display: flex; justify-content: space-between; align-items: flex-end; gap: 20rpx; margin-top: 22rpx; }
.muted { color: var(--f-muted); font-size: 22rpx; }
.commission { color: #c88732; font-size: 34rpx; font-weight: 700; white-space: nowrap; }
.recovery-amount { color: #e53e3e; font-size: 27rpx; font-weight: 600; }
.deducted { margin-top: 12rpx; text-align: right; color: #e53e3e; font-size: 22rpx; }
.amount-row { display: flex; gap: 32rpx; margin-top: 20rpx; color: var(--f-text-2); font-size: 25rpx; }
.empty-state { padding: 140rpx 40rpx; text-align: center; }
.empty-state.compact { padding: 90rpx 0 30rpx; }
.empty-title { color: var(--f-text-2); font-size: 29rpx; }
.empty-sub { margin-top: 16rpx; color: var(--f-muted); font-size: 24rpx; line-height: 1.6; }
.load-more { text-align: center; padding: 32rpx 0 12rpx; color: var(--f-primary); font-size: 25rpx; }
.bottom-tip { text-align: center; color: #b0b4bb; font-size: 22rpx; line-height: 1.6; margin-top: 24rpx; }
</style>
