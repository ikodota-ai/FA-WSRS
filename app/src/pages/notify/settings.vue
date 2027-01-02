<template>
  <view class="settings-page" :style="rootStyle">
    <view class="context-card">
      <view class="context-title">{{ contextTitle }}</view>
      <view class="context-desc">{{ contextDescription }}</view>
      <picker v-if="isMerchant" :range="storePickerLabels" :value="storePickerIndex" @change="onStoreChange">
        <view class="store-picker">当前管理：{{ storePickerLabels[storePickerIndex] }} ›</view>
      </picker>
    </view>

    <view v-if="loading" class="loading-text">加载通知设置...</view>

    <view v-for="row in rows" :key="row.scene" class="scene-card" :class="{ planned: !row.editable }">
      <view class="scene-head">
        <view class="scene-main">
          <view class="scene-title">{{ row.name }}</view>
          <view class="scene-desc">{{ row.description }}</view>
        </view>
        <switch
          :checked="row.enabled"
          :disabled="!row.editable || savingScene === row.scene"
          color="var(--f-primary)"
          @change="onEnabledChange(row, $event)"
        />
      </view>

      <view v-if="!row.configurable" class="planned-tag">即将开放，当前仅展示规划场景</view>
      <template v-else>
        <view class="channel-list">
          <label v-for="channel in row.allowedChannels" :key="channel" class="channel-item">
            <checkbox
              :checked="row.channels.includes(channel)"
              :disabled="!row.enabled || savingScene === row.scene"
              color="var(--f-primary)"
              @change="onChannelChange(row, channel, $event)"
            />
            <text>{{ channelLabel(channel) }}</text>
          </label>
        </view>
        <view v-if="row.digestTime" class="digest-time">日报汇总时间：{{ row.digestTime }}（北京时间）</view>
        <view v-if="row.allowedChannels.includes('MP_SUBSCRIBE')" class="quota-hint">
          {{ row.mpAuthorized ? '已有可用的小程序订阅次数' : '开启小程序订阅前需完成一次微信授权' }}
        </view>
        <button class="save-btn" :loading="savingScene === row.scene" :disabled="savingScene === row.scene" @click="saveRow(row)">
          保存本场景
        </button>
      </template>
    </view>

    <view v-if="!loading && rows.length === 0" class="empty">当前身份暂无可配置的通知场景</view>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';
import { computed, ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import {
  bindNotifySubscribe,
  getNotifyPreferences,
  getSubscribeOptions,
  saveNotifyPreference,
  type NotifyPreferenceScene,
  type NotifyPreferenceView
} from '@/api/notify';
import { getUser } from '@/store/user';
import { ensurePageAccess } from '@/access/routeGuard';
import { nextChannels, storePickerOptions, visibleScenes } from './preferenceUtils';

type EditableScene = NotifyPreferenceScene & { editable: boolean };

const { rootStyle } = useTheme();

const user = getUser();
const loading = ref(false);
const savingScene = ref('');
const selectedStoreId = ref<number | undefined>(undefined);
const preference = ref<NotifyPreferenceView | null>(null);
const rows = ref<EditableScene[]>([]);

const isMerchant = computed(() => user?.identity === 'merchant');
const storeOptions = computed(() => storePickerOptions(preference.value?.stores || []));
const storePickerLabels = computed(() => ['商家本人', ...storeOptions.value.map((item) => item.label)]);
const storePickerIndex = computed(() => {
  if (!selectedStoreId.value) return 0;
  const index = storeOptions.value.findIndex((item) => item.value === selectedStoreId.value);
  return index >= 0 ? index + 1 : 0;
});
const contextTitle = computed(() => {
  if (isMerchant.value) return selectedStoreId.value ? '管理所选门店通知' : '管理商家通知';
  if (user?.identity === 'store') return user.storeName || '门店通知';
  if (user?.identity === 'employee') return '我的作业通知';
  return '我的通知';
});
const contextDescription = computed(() => {
  if (isMerchant.value) return '商家本人接收经营汇总；切换门店后单独管理该门店账号。';
  if (user?.identity === 'store') return '仅管理当前门店的通知偏好，不能切换其他门店。';
  if (user?.identity === 'employee') return '仅管理当前企业员工本人的通知，不代表企业公共订阅。';
  return '仅管理店员本人的销售、退货和佣金通知。';
});

function channelLabel(channel: string): string {
  const labels: Record<string, string> = {
    IN_APP: '站内消息',
    MP_SUBSCRIBE: '小程序订阅消息',
    WECHAT_MP: '公众号',
    SMS: '短信'
  };
  return labels[channel] || channel;
}

async function load() {
  loading.value = true;
  try {
    const data = await getNotifyPreferences(selectedStoreId.value);
    preference.value = data;
    selectedStoreId.value = data.selectedStoreId || undefined;
    rows.value = visibleScenes(data.scenes || []);
  } finally {
    loading.value = false;
  }
}

function onStoreChange(event: any) {
  const index = Number(event.detail.value);
  selectedStoreId.value = index > 0 ? storeOptions.value[index - 1]?.value : undefined;
  load();
}

function onEnabledChange(row: EditableScene, event: any) {
  row.enabled = Boolean(event.detail.value);
  if (row.enabled && row.channels.length === 0 && row.allowedChannels.includes('IN_APP')) {
    row.channels = ['IN_APP'];
  }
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

function requestSubscribe(templateId: string): Promise<Record<string, string>> {
  return new Promise((resolve, reject) => {
    uni.requestSubscribeMessage({
      tmplIds: [templateId],
      success: (result: any) => resolve(result as Record<string, string>),
      fail: reject
    } as any);
  });
}

async function authorizeMpSubscribe(row: EditableScene): Promise<boolean> {
  const options = await getSubscribeOptions();
  const option = options.find((item) => item.scene === row.scene);
  if (!option) {
    uni.showToast({ title: '管理员尚未配置该场景的订阅模板', icon: 'none' });
    return false;
  }
  const result = await requestSubscribe(option.templateId);
  if (result[option.templateId] !== 'accept') {
    uni.showToast({ title: '未获得订阅授权', icon: 'none' });
    return false;
  }
  const code = await loginCode();
  await bindNotifySubscribe(code, { [row.scene]: 'accept' });
  return true;
}

async function onChannelChange(row: EditableScene, channel: string, event: any) {
  const checked = Boolean(event.detail.value);
  if (checked && channel === 'MP_SUBSCRIBE') {
    savingScene.value = row.scene;
    try {
      const authorized = await authorizeMpSubscribe(row);
      if (!authorized) return;
    } catch {
      uni.showToast({ title: '订阅授权未完成，请稍后重试', icon: 'none' });
      return;
    } finally {
      savingScene.value = '';
    }
  }
  row.channels = nextChannels(row.channels, channel, checked);
  if (checked) row.enabled = true;
}

async function saveRow(row: EditableScene) {
  if (row.enabled && row.channels.length === 0) {
    uni.showToast({ title: '启用时至少选择一个通道', icon: 'none' });
    return;
  }
  savingScene.value = row.scene;
  try {
    await saveNotifyPreference({
      storeId: selectedStoreId.value,
      scene: row.scene,
      enabled: row.enabled,
      channels: row.enabled ? row.channels : []
    });
    uni.showToast({ title: '已保存', icon: 'success' });
    await load();
  } catch {
    await load();
  } finally {
    savingScene.value = '';
  }
}

onLoad(() => {
  if (!ensurePageAccess('pages/notify/settings')) return;
  load();
});
</script>

<style scoped>
.settings-page { min-height: 100vh; padding: 24rpx; background: var(--f-bg); box-sizing: border-box; }
.context-card { padding: 30rpx; border-radius: 20rpx; background: var(--f-hero); color: var(--f-hero-text); }
.context-title { font-size: 34rpx; font-weight: 700; }
.context-desc { margin-top: 10rpx; font-size: 24rpx; line-height: 1.55; opacity: .88; }
.store-picker { display: inline-block; margin-top: 20rpx; padding: 12rpx 22rpx; border-radius: 30rpx; background: color-mix(in srgb, var(--f-hero-text) 14%, transparent); font-size: 25rpx; }
.scene-card { margin-top: 20rpx; padding: 28rpx; border-radius: 18rpx; background: var(--f-surface); box-shadow: 0 4rpx 18rpx rgba(31,35,41,.05); }
.scene-card.planned { opacity: .72; }
.scene-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 20rpx; }
.scene-main { flex: 1; }
.scene-title { font-size: 30rpx; font-weight: 650; color: var(--f-text); }
.scene-desc { margin-top: 8rpx; color: #808695; font-size: 24rpx; line-height: 1.5; }
.planned-tag { margin-top: 18rpx; color: var(--f-muted); font-size: 23rpx; }
.channel-list { display: flex; flex-wrap: wrap; gap: 16rpx 28rpx; margin-top: 22rpx; }
.channel-item { display: flex; align-items: center; gap: 8rpx; color: var(--f-text-2); font-size: 25rpx; }
.digest-time, .quota-hint { margin-top: 16rpx; color: #86909c; font-size: 23rpx; }
.save-btn { margin-top: 24rpx; height: 72rpx; line-height: 72rpx; border-radius: 36rpx; background: var(--f-primary-soft); color: var(--f-primary); font-size: 26rpx; }
.loading-text, .empty { padding: 60rpx 0; text-align: center; color: var(--f-muted); font-size: 25rpx; }
</style>
