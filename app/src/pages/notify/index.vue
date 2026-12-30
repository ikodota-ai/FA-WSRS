<template>
  <view class="notify-page">
    <view class="summary-card">
      <view>
        <view class="summary-title">消息中心</view>
        <view class="summary-sub">{{ unreadCount > 0 ? `${unreadCount} 条未读消息` : '所有消息都已读完' }}</view>
      </view>
      <button class="read-all-btn" :disabled="unreadCount === 0" @click="readAll">全部已读</button>
    </view>

    <!-- #ifdef MP-WEIXIN -->
    <button class="subscribe-btn" :loading="subscribing" @click="enableSubscribe">开启微信订阅提醒</button>
    <!-- #endif -->

    <view v-if="rows.length === 0 && !loading" class="empty">暂无消息</view>
    <view v-for="item in rows" :key="item.id" class="message-card" @click="openMessage(item)">
      <view class="message-head">
        <view class="message-title">
          <text v-if="!item.readTime" class="unread-dot"></text>
          {{ item.title || sceneText(item.scene) }}
        </view>
        <text class="message-time">{{ item.createTime || '' }}</text>
      </view>
      <view class="message-content">{{ item.content || '点击查看详情' }}</view>
      <view class="message-foot">
        <text class="scene-tag">{{ sceneText(item.scene) }}</text>
        <text v-if="safePageUrl(item.link)" class="detail-link">查看业务 ›</text>
      </view>
    </view>
    <view v-if="loading" class="loading-text">加载中...</view>
    <view v-else-if="rows.length > 0 && rows.length >= total" class="loading-text">没有更多了</view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { onPullDownRefresh, onReachBottom, onShow } from '@dcloudio/uni-app';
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
import { openPage, safePageUrl, sceneText } from './notifyUtils';

const rows = ref<NotifyMessage[]>([]);
const total = ref(0);
const unreadCount = ref(0);
const loading = ref(false);
const subscribing = ref(false);
const subscribeOptions = ref<SubscribeOption[]>([]);
const query = { pageNum: 1, pageSize: 15 };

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
  rows.value.forEach((item) => {
    item.readTime = item.readTime || new Date().toISOString();
  });
  unreadCount.value = 0;
  uni.showToast({ title: `已读 ${result.updated || 0} 条`, icon: 'none' });
}

async function openMessage(item: NotifyMessage) {
  if (!item.readTime) {
    await readNotifyMessage(item.id);
    item.readTime = new Date().toISOString();
    unreadCount.value = Math.max(0, unreadCount.value - 1);
  }
  const pageUrl = safePageUrl(item.link);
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
      batch.forEach((item) => {
        decisions[item.scene] = result[item.templateId] || 'reject';
      });
    }
    const code = await loginCode();
    const saved = await bindNotifySubscribe(code, decisions);
    uni.showToast({ title: `已保存 ${saved.accepted} 项订阅`, icon: 'none' });
  } finally {
    subscribing.value = false;
  }
}

onShow(() => {
  load(true);
  refreshOptions();
});

onPullDownRefresh(async () => {
  await load(true);
  uni.stopPullDownRefresh();
});

onReachBottom(() => {
  if (!loading.value && rows.value.length < total.value) {
    query.pageNum += 1;
    load(false);
  }
});
</script>

<style scoped>
.notify-page { min-height: 100vh; background: #f5f6fa; padding: 24rpx; box-sizing: border-box; }
.summary-card { background: linear-gradient(135deg, #2b6cb0, #4a90d9); color: #fff; border-radius: 20rpx; padding: 32rpx; display: flex; align-items: center; justify-content: space-between; }
.summary-title { font-size: 36rpx; font-weight: 700; }
.summary-sub { margin-top: 10rpx; font-size: 24rpx; opacity: .86; }
.read-all-btn { margin: 0; padding: 0 24rpx; height: 60rpx; line-height: 60rpx; font-size: 24rpx; color: #2b6cb0; background: #fff; border-radius: 30rpx; }
.read-all-btn[disabled] { opacity: .55; }
.subscribe-btn { margin: 20rpx 0 0; height: 76rpx; line-height: 76rpx; border-radius: 38rpx; background: #fff; color: #2b6cb0; font-size: 27rpx; }
.message-card { margin-top: 20rpx; padding: 28rpx; background: #fff; border-radius: 18rpx; box-shadow: 0 4rpx 18rpx rgba(31,35,41,.05); }
.message-head { display: flex; justify-content: space-between; gap: 16rpx; }
.message-title { font-size: 30rpx; font-weight: 600; color: #1f2329; display: flex; align-items: center; }
.unread-dot { width: 14rpx; height: 14rpx; border-radius: 50%; background: #e65d57; margin-right: 12rpx; }
.message-time { font-size: 22rpx; color: #a0a4ab; flex-shrink: 0; }
.message-content { margin-top: 14rpx; color: #606266; font-size: 27rpx; line-height: 1.55; display: -webkit-box; -webkit-line-clamp: 3; -webkit-box-orient: vertical; overflow: hidden; }
.message-foot { margin-top: 18rpx; display: flex; justify-content: space-between; align-items: center; }
.scene-tag { font-size: 22rpx; color: #2b6cb0; background: #edf4fc; padding: 6rpx 14rpx; border-radius: 8rpx; }
.detail-link { font-size: 24rpx; color: #2b6cb0; }
.empty, .loading-text { text-align: center; color: #909399; font-size: 25rpx; padding: 60rpx 0 30rpx; }
</style>
