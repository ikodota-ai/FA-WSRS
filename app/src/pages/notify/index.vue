<template>
  <view class="f-page notify-page" :style="rootStyle">
    <view class="summary-card">
      <view class="f-eyebrow summary-kicker">MESSAGE CENTER</view>
      <view class="summary-title">消息中心</view>
      <view class="summary-sub">{{ unreadCount > 0 ? `${unreadCount} 条未读，重要事项及时处理` : '所有消息都已读完' }}</view>
      <view class="summary-code"></view>
      <button class="read-all-btn" :disabled="unreadCount === 0" @click="readAll">全部已读</button>
    </view>

    <!-- #ifdef MP-WEIXIN -->
    <button class="subscribe-btn" :loading="subscribing" @click="enableSubscribe">开启微信订阅提醒</button>
    <!-- #endif -->

    <view v-if="rows.length === 0 && !loading" class="f-empty">暂无消息</view>
    <view v-for="item in rows" :key="item.id" :class="['message-card', { unread: !item.readTime }]" @click="openMessage(item)">
      <view class="message-head">
        <view class="message-title">
          <text v-if="!item.readTime" class="unread-dot"></text>
          {{ item.title || sceneText(item.scene) }}
        </view>
        <text class="message-time">{{ formatTime(item.createTime) }}</text>
      </view>
      <view class="message-content">{{ item.content || '点击查看详情' }}</view>
      <view class="message-foot">
        <text class="scene-tag">{{ sceneText(item.scene) }}</text>
        <text v-if="businessUrl(item)" class="detail-link">查看业务 ›</text>
      </view>
    </view>
    <view v-if="loading" class="f-loading">加载中…</view>
    <view v-else-if="rows.length > 0 && rows.length >= total" class="f-loading">没有更多了</view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { onPullDownRefresh, onReachBottom, onShow } from '@dcloudio/uni-app';
import { ensurePageAccess } from '@/access/routeGuard';
import {
  bindNotifySubscribe,
  getNotifyUnreadCount,
  getSubscribeOptions,
  pageNotifyMessages,
  readAllNotifyMessages,
  readNotifyMessage,
  type NotifyMessage,
  type SubscribeOption
} from '@/api/notify';
import { getUser } from '@/store/user';
import { useTheme } from '@/store/theme';
import { openPage, sceneText } from './notifyUtils';
import { messageBusinessUrl } from './messageNavigation';

const { rootStyle } = useTheme();
const rows = ref<NotifyMessage[]>([]);
const total = ref(0);
const unreadCount = ref(0);
const loading = ref(false);
const subscribing = ref(false);
const subscribeOptions = ref<SubscribeOption[]>([]);
const query = { pageNum: 1, pageSize: 15 };

function formatTime(value?: string) { return (value || '').replace('T', ' ').slice(0, 16); }
function businessUrl(item: NotifyMessage) {
  return messageBusinessUrl(item, getUser()?.identity);
}

async function load(reset = false) {
  if (loading.value) return;
  if (reset) query.pageNum = 1;
  loading.value = true;
  try {
    const [page, count] = await Promise.all([
      pageNotifyMessages(query),
      getNotifyUnreadCount().catch(() => ({ unreadCount: unreadCount.value }))
    ]);
    rows.value = reset ? page.rows || [] : rows.value.concat(page.rows || []);
    total.value = page.total || 0;
    unreadCount.value = Number(count.unreadCount || 0);
  } finally {
    loading.value = false;
  }
}

async function refreshOptions() {
  subscribeOptions.value = await getSubscribeOptions().catch(() => []);
}

async function readAll() {
  if (unreadCount.value === 0) return;
  const result = await readAllNotifyMessages();
  rows.value.forEach((item) => { item.readTime = item.readTime || new Date().toISOString(); });
  unreadCount.value = 0;
  uni.showToast({ title: `已读 ${result.updated || 0} 条`, icon: 'none' });
}

async function openMessage(item: NotifyMessage) {
  if (!item.readTime) {
    await readNotifyMessage(item.id).catch(() => {});
    item.readTime = new Date().toISOString();
    unreadCount.value = Math.max(0, unreadCount.value - 1);
  }
  const pageUrl = businessUrl(item);
  if (item.scene === 'risk_alert' && pageUrl) {
    openPage(pageUrl);
    return;
  }
  uni.showModal({
    title: item.title || sceneText(item.scene),
    content: item.content || item.title || '暂无正文',
    showCancel: Boolean(pageUrl),
    confirmText: pageUrl ? '查看业务' : '知道了',
    success: (result) => {
      if (result.confirm && pageUrl) openPage(pageUrl);
    }
  });
}

function loginCode(): Promise<string> {
  return new Promise((resolve, reject) => {
    uni.login({
      provider: 'weixin',
      success: (result) => resolve(result.code),
      fail: reject
    });
  });
}

function requestSubscribe(tmplIds: string[]): Promise<Record<string, string>> {
  return new Promise((resolve, reject) => {
    uni.requestSubscribeMessage({
      tmplIds,
      success: (result: any) => resolve(result as Record<string, string>),
      fail: reject
    } as any);
  });
}

async function enableSubscribe() {
  if (subscribeOptions.value.length === 0) {
    uni.showToast({ title: '管理员尚未配置订阅模板', icon: 'none' });
    return;
  }
  subscribing.value = true;
  try {
    const decisions: Record<string, string> = {};
    for (let index = 0; index < subscribeOptions.value.length; index += 3) {
      const batch = subscribeOptions.value.slice(index, index + 3);
      const result = await requestSubscribe(batch.map((item) => item.templateId));
      batch.forEach((item) => { decisions[item.scene] = result[item.templateId] || 'reject'; });
    }
    const code = await loginCode();
    const saved = await bindNotifySubscribe(code, decisions);
    uni.showToast({ title: `已保存 ${saved.accepted} 项订阅`, icon: 'none' });
  } finally {
    subscribing.value = false;
  }
}

onShow(() => {
  if (!ensurePageAccess('pages/notify/index')) return;
  load(true);
  refreshOptions();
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
.summary-card { position: relative; overflow: hidden; padding: 34rpx 32rpx; border-radius: var(--f-radius-lg); background: var(--f-hero); color: var(--f-hero-text); box-shadow: var(--f-shadow); }
.summary-kicker { color: var(--f-hero-muted); }
.summary-title { margin-top: 14rpx; font-size: 42rpx; font-weight: 680; letter-spacing: -1.5rpx; }
.summary-sub { margin-top: 10rpx; color: var(--f-hero-muted); font-size: 23rpx; }
.summary-code { position: absolute; right: 30rpx; top: 34rpx; width: 92rpx; height: 92rpx; border: 3rpx solid var(--f-hero-muted); opacity: .35; background: repeating-linear-gradient(90deg, var(--f-hero-muted) 0 3rpx, transparent 3rpx 9rpx); }
.read-all-btn { position: relative; z-index: 1; margin-top: 28rpx; padding: 0 24rpx; height: 58rpx; line-height: 58rpx; font-size: 22rpx; color: var(--f-hero); background: var(--f-hero-text); border-radius: var(--f-radius); }
.read-all-btn[disabled] { opacity: .45; }
.subscribe-btn { margin-top: 18rpx; height: 78rpx; line-height: 78rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); color: var(--f-text); font-size: 26rpx; }
.message-card { margin-top: 16rpx; padding: 26rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); box-shadow: var(--f-shadow); }
.message-card.unread { border-left: 5rpx solid var(--f-primary); }
.message-head { display: flex; justify-content: space-between; gap: 16rpx; }
.message-title { flex: 1; font-size: 29rpx; font-weight: 650; color: var(--f-text); line-height: 1.45; }
.unread-dot { display: inline-block; width: 13rpx; height: 13rpx; margin-right: 12rpx; border-radius: 50%; background: var(--f-primary); vertical-align: 3rpx; }
.message-time { flex-shrink: 0; color: var(--f-muted); font: 19rpx ui-monospace, monospace; }
.message-content { margin-top: 14rpx; color: var(--f-text-2); font-size: 25rpx; line-height: 1.6; display: -webkit-box; -webkit-line-clamp: 3; -webkit-box-orient: vertical; overflow: hidden; }
.message-foot { margin-top: 20rpx; display: flex; justify-content: space-between; align-items: center; }
.scene-tag { padding: 6rpx 12rpx; border-radius: 6rpx; background: var(--f-surface-2); color: var(--f-muted); font-size: 20rpx; }
.detail-link { color: var(--f-primary); font-size: 23rpx; }
</style>
