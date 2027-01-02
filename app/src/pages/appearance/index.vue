<template>
  <view class="f-page appearance-page" :style="rootStyle">
    <view class="page-head">
      <view class="f-eyebrow">MOBILE APPEARANCE</view>
      <view class="page-title">移动外观</view>
      <view class="page-sub">选择企业所有门店、店员与仓库员工共同使用的工作台风格。</view>
    </view>

    <view v-if="loading" class="f-loading">加载模板…</view>
    <view v-else class="template-list">
      <view v-for="option in options" :key="option.value"
        :class="['template-card', { selected: selected === option.value }]"
        @click="selected = normalizeTemplate(option.value)">
        <view :class="['theme-preview', `preview-${option.value.toLowerCase().replaceAll('_', '-')}`]">
          <view class="preview-status"><i></i><i></i></view>
          <view class="preview-title"></view>
          <view class="preview-hero"><view></view><span></span></view>
          <view class="preview-lines"><i></i><i></i></view>
          <view class="preview-tab"><i></i><i></i><i></i></view>
        </view>
        <view class="template-info">
          <view class="template-name-row">
            <text class="template-name">{{ option.label }}</text>
            <view class="check-mark">{{ selected === option.value ? '✓' : '' }}</view>
          </view>
          <view class="template-desc">{{ option.description }}</view>
        </view>
      </view>
    </view>

    <button class="save-btn" :disabled="saving || loading" :loading="saving" @click="save">保存并应用</button>
    <view class="save-hint">模板随企业品牌配置下发，切换后无需重新提交微信小程序审核。</view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { onShow } from '@dcloudio/uni-app';
import { getAppearance, saveAppearanceTemplate } from '@/api/appearance';
import { getUser } from '@/store/user';
import { loadBrand } from '@/store/brand';
import { applyTheme, useTheme } from '@/store/theme';
import { TEMPLATE_OPTIONS, normalizeTemplate, type MobileTemplate } from '@/store/themeUtils';
import { ensurePageAccess } from '@/access/routeGuard';

const { rootStyle } = useTheme();
const options = ref(TEMPLATE_OPTIONS.map((item) => ({
  value: item.value as string,
  label: item.label,
  description: item.description
})));
const selected = ref<MobileTemplate>('TAG_WORKSHOP');
const loading = ref(true);
const saving = ref(false);

async function load() {
  loading.value = true;
  try {
    const data = await getAppearance();
    selected.value = normalizeTemplate(data.mobileTemplate);
    if (data.templates?.length) {
      options.value = data.templates.map((item) => ({
        value: item.value,
        label: item.label,
        description: item.description
      }));
    }
  } finally {
    loading.value = false;
  }
}

async function save() {
  saving.value = true;
  try {
    await saveAppearanceTemplate(selected.value);
    const user = getUser();
    applyTheme(selected.value, undefined, user?.tenantId);
    await loadBrand(true, user?.tenantId).catch(() => {});
    uni.showToast({ title: '外观已保存', icon: 'success' });
  } finally {
    saving.value = false;
  }
}

onShow(() => {
  if (!ensurePageAccess('pages/appearance/index')) return;
  load();
});
</script>

<style scoped>
.page-head { padding: 16rpx 4rpx 28rpx; }
.page-title { margin-top: 10rpx; font-size: 44rpx; font-weight: 680; letter-spacing: -2rpx; }
.page-sub { margin-top: 12rpx; color: var(--f-muted); font-size: 23rpx; line-height: 1.65; }
.template-list { display: grid; gap: 18rpx; }
.template-card { display: flex; gap: 22rpx; padding: 20rpx; border: 2rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); }
.template-card.selected { border-color: var(--f-primary); box-shadow: 0 0 0 3rpx color-mix(in srgb, var(--f-primary) 10%, transparent); }
.theme-preview { position: relative; width: 174rpx; height: 238rpx; flex: 0 0 174rpx; overflow: hidden; padding: 16rpx 14rpx; border-radius: 14rpx; }
.preview-tag-workshop { background: #f3f5f3; color: #111b20; }
.preview-night-fulfillment { background: #08110e; color: #edf7ef; }
.preview-soft-retail { background: #f5f7ff; color: #1b2340; }
.preview-status { display: flex; justify-content: space-between; }
.preview-status i { width: 24rpx; height: 4rpx; border-radius: 2rpx; background: currentColor; opacity: .65; }
.preview-title { width: 82rpx; height: 12rpx; margin-top: 20rpx; border-radius: 3rpx; background: currentColor; }
.preview-hero { height: 66rpx; margin-top: 16rpx; padding: 12rpx; border-radius: 7rpx; background: #12232b; }
.preview-night-fulfillment .preview-hero { background: #b9f36a; }
.preview-soft-retail .preview-hero { background: linear-gradient(135deg,#5d63e8,#b18af4); }
.preview-hero view { width: 54rpx; height: 7rpx; border-radius: 2rpx; background: #f7f8f4; }
.preview-night-fulfillment .preview-hero view { background: #0b1710; }
.preview-hero span { display: block; width: 36rpx; height: 12rpx; margin-top: 12rpx; border-radius: 3rpx; background: #ef5a2a; }
.preview-night-fulfillment .preview-hero span { background: #0b1710; }
.preview-soft-retail .preview-hero span { background: #fff; }
.preview-lines { display: flex; gap: 8rpx; margin-top: 12rpx; }
.preview-lines i { flex: 1; height: 34rpx; border: 1rpx solid rgba(128,128,128,.25); border-radius: 5rpx; background: rgba(255,255,255,.35); }
.preview-tab { position: absolute; left: 0; right: 0; bottom: 0; height: 30rpx; display: flex; justify-content: space-around; align-items: center; background: rgba(255,255,255,.8); }
.preview-night-fulfillment .preview-tab { background: #101b16; }
.preview-tab i { width: 10rpx; height: 10rpx; border-radius: 50%; background: #9aa3a0; }
.template-info { flex: 1; min-width: 0; padding: 8rpx 4rpx 4rpx 0; }
.template-name-row { display: flex; align-items: center; justify-content: space-between; gap: 12rpx; }
.template-name { font-size: 29rpx; font-weight: 650; }
.check-mark { width: 38rpx; height: 38rpx; display: grid; place-items: center; border: 1rpx solid var(--f-line); border-radius: 50%; color: var(--f-muted); font-size: 22rpx; }
.selected .check-mark { background: var(--f-primary); border-color: var(--f-primary); color: var(--f-primary-contrast); }
.template-desc { margin-top: 14rpx; color: var(--f-muted); font-size: 22rpx; line-height: 1.65; }
.save-btn { margin-top: 30rpx; height: 90rpx; line-height: 90rpx; border-radius: var(--f-radius); background: var(--f-primary); color: var(--f-primary-contrast); font-size: 29rpx; font-weight: 650; }
.save-btn[disabled] { opacity: .5; }
.save-hint { margin-top: 18rpx; color: var(--f-muted); font-size: 20rpx; line-height: 1.6; text-align: center; }
</style>
