<template>
  <view class="f-page detail-page" :style="rootStyle">
    <view v-if="!detail" class="f-loading">加载风险详情…</view>
    <template v-else>
      <view class="summary-card">
        <view class="summary-top">
          <text class="f-eyebrow">RISK #{{ alert.id }}</text>
          <text :class="['status-pill', alert.status === 'OPEN' ? 'open' : 'released']">
            {{ alert.status === 'OPEN' ? '待复核' : '已解除' }}
          </text>
        </view>
        <view class="summary-title">{{ alert.targetName || '风险对象' }}</view>
        <view class="summary-sub">{{ typeText(alert.type) }} · 触发 {{ alert.triggerCount || 0 }} 次 / 阈值 {{ alert.thresholdCount || 0 }} 次</view>
        <view class="summary-time">首次发生：{{ formatTime(alert.createTime) }}</view>
      </view>

      <view v-if="alert.status === 'RELEASED'" class="released-card">
        <view class="released-title">该预警已解除</view>
        <view class="released-reason">{{ alert.releaseReason || '负责人已核实' }}</view>
        <view class="released-meta">{{ alert.releaseOperatorName || '系统' }} · {{ formatTime(alert.releaseTime) }}</view>
      </view>

      <view v-if="alert.status === 'OPEN' && detail.canHandle" class="handle-card">
        <view class="block-title">负责人复核</view>
        <textarea v-model="reason" class="reason-input" maxlength="500" placeholder="请填写核实结果与解除原因，例如：顾客退货后已重新销售，核验无误。" />
        <button class="release-btn" :disabled="submitting" :loading="submitting" @click="submitRelease">确认解除预警</button>
      </view>
      <view v-else-if="alert.status === 'OPEN'" class="no-permission">你可以查看该预警，但当前账号没有解除权限。</view>

      <view class="f-section-head"><text class="f-section-title">关联事件</text><text class="f-section-link">{{ events.length }} 条</text></view>
      <view v-if="events.length === 0" class="f-empty">暂无事件明细</view>
      <view v-for="event in events" :key="event.id" class="event-card">
        <view class="event-title">{{ event.storeName || '未知门店' }}<text v-if="event.staffName"> · {{ event.staffName }}</text></view>
        <view class="f-code event-code">{{ event.uniqueValue || event.returnNo || event.orderNo || '-' }}</view>
        <view class="event-meta">
          <text v-if="event.returnNo">退货单 {{ event.returnNo }}</text>
          <text>{{ formatTime(event.occurredTime) }}</text>
        </view>
      </view>

      <view v-if="actions.length > 0" class="f-section-head"><text class="f-section-title">处理记录</text></view>
      <view v-for="action in actions" :key="action.id" class="timeline-row">
        <view class="timeline-dot"></view>
        <view class="timeline-main">
          <view class="timeline-title">{{ action.detail || action.action || '系统操作' }}</view>
          <view class="timeline-meta">{{ action.operatorName || '系统' }} · {{ formatTime(action.createTime) }}</view>
        </view>
      </view>

      <view v-if="deliveries.length > 0" class="f-section-head"><text class="f-section-title">通知记录</text></view>
      <view class="delivery-card">
        <view v-for="delivery in deliveries" :key="delivery.id" class="delivery-row">
          <text>{{ channelText(delivery.channel) }} · {{ delivery.target || '-' }}</text>
          <text :class="delivery.status === '0' ? 'delivery-ok' : 'delivery-fail'">{{ delivery.status === '0' ? '已发送' : '失败' }}</text>
        </view>
      </view>
    </template>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import { getRiskDetail, releaseRiskAlert, type RiskDetail } from '@/api/risk';
import { ensurePageAccess } from '@/access/routeGuard';
import { useTheme } from '@/store/theme';

const { rootStyle } = useTheme();
const alertId = ref(0);
const detail = ref<RiskDetail | null>(null);
const reason = ref('');
const submitting = ref(false);
const alert = computed(() => detail.value?.alert || {} as RiskDetail['alert']);
const events = computed(() => detail.value?.events || []);
const actions = computed(() => detail.value?.actions || []);
const deliveries = computed(() => detail.value?.deliveries || []);

function formatTime(value?: string) { return (value || '').replace('T', ' ').slice(0, 16); }
function typeText(type?: string) {
  if (type === 'CODE') return '单码异常';
  if (type === 'STAFF') return '店员风险';
  if (type === 'STORE') return '门店风险';
  return '售后风险';
}
function channelText(channel?: string) {
  const labels: Record<string, string> = {
    IN_APP: '站内信', WECOM: '企业微信', WECHAT_MP: '公众号', SMS: '短信', MP_SUBSCRIBE: '小程序订阅消息'
  };
  return labels[channel || ''] || channel || '通知';
}

async function load() {
  if (!alertId.value) return;
  detail.value = await getRiskDetail(alertId.value);
}

async function submitRelease() {
  const value = reason.value.trim();
  if (!value) {
    uni.showToast({ title: '请填写核实结果', icon: 'none' });
    return;
  }
  submitting.value = true;
  try {
    await releaseRiskAlert(alertId.value, value);
    uni.showToast({ title: '预警已解除', icon: 'success' });
    await load();
  } finally {
    submitting.value = false;
  }
}

onLoad((options) => {
  if (!ensurePageAccess('pages/risk/detail')) return;
  alertId.value = Number(options?.id || 0);
  load();
});
</script>

<style scoped>
.summary-card { padding: 32rpx; border-radius: var(--f-radius-lg); background: var(--f-hero); color: var(--f-hero-text); box-shadow: var(--f-shadow); }
.summary-top { display: flex; justify-content: space-between; align-items: center; }
.summary-card .f-eyebrow { color: var(--f-hero-muted); }
.status-pill { padding: 6rpx 14rpx; border-radius: 6rpx; font-size: 20rpx; }
.status-pill.open { background: var(--f-warning); color: var(--f-primary-contrast); }
.status-pill.released { background: var(--f-success); color: var(--f-primary-contrast); }
.summary-title { margin-top: 24rpx; font-size: 42rpx; font-weight: 680; letter-spacing: -1.5rpx; }
.summary-sub { margin-top: 12rpx; color: var(--f-hero-muted); font-size: 24rpx; }
.summary-time { margin-top: 28rpx; padding-top: 20rpx; border-top: 1rpx solid color-mix(in srgb, var(--f-hero-muted) 25%, transparent); color: var(--f-hero-muted); font: 20rpx ui-monospace, monospace; }
.released-card { margin-top: 18rpx; padding: 26rpx; border: 1rpx solid color-mix(in srgb, var(--f-success) 30%, var(--f-line)); border-radius: var(--f-radius); background: color-mix(in srgb, var(--f-success) 8%, var(--f-surface)); }
.released-title { color: var(--f-success); font-size: 27rpx; font-weight: 650; }
.released-reason { margin-top: 10rpx; color: var(--f-text); font-size: 25rpx; line-height: 1.6; }
.released-meta { margin-top: 10rpx; color: var(--f-muted); font-size: 21rpx; }
.handle-card { margin-top: 18rpx; padding: 26rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); }
.block-title { margin-bottom: 16rpx; font-size: 28rpx; font-weight: 650; }
.reason-input { width: 100%; height: 170rpx; padding: 20rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface-2); font-size: 25rpx; line-height: 1.6; }
.release-btn { margin-top: 18rpx; height: 84rpx; line-height: 84rpx; border-radius: var(--f-radius); background: var(--f-primary); color: var(--f-primary-contrast); font-size: 28rpx; font-weight: 650; }
.release-btn[disabled] { opacity: .55; }
.no-permission { margin-top: 18rpx; padding: 22rpx; color: var(--f-muted); font-size: 23rpx; text-align: center; }
.event-card { margin-top: 14rpx; padding: 24rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); }
.event-title { font-size: 26rpx; font-weight: 650; }
.event-code { margin-top: 12rpx; color: var(--f-text-2); word-break: break-all; }
.event-meta { display: flex; justify-content: space-between; gap: 16rpx; margin-top: 14rpx; color: var(--f-muted); font-size: 20rpx; }
.timeline-row { display: flex; gap: 16rpx; padding: 16rpx 4rpx; }
.timeline-dot { width: 14rpx; height: 14rpx; margin-top: 12rpx; flex: 0 0 14rpx; border-radius: 50%; background: var(--f-primary); }
.timeline-main { flex: 1; }
.timeline-title { color: var(--f-text-2); font-size: 24rpx; line-height: 1.55; }
.timeline-meta { margin-top: 6rpx; color: var(--f-muted); font-size: 20rpx; }
.delivery-card { padding: 8rpx 24rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); }
.delivery-row { display: flex; justify-content: space-between; gap: 20rpx; padding: 20rpx 0; color: var(--f-muted); font-size: 21rpx; }
.delivery-row + .delivery-row { border-top: 1rpx solid var(--f-line); }
.delivery-ok { color: var(--f-success); }
.delivery-fail { color: var(--f-danger); }
</style>
