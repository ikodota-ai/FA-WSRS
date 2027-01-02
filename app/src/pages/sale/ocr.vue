<template>
  <view class="ocr-page" :style="rootStyle">
    <view class="entry-card">
      <view class="entry-title">拍吊牌自动识别</view>
      <view class="entry-desc">对准鞋服吊牌拍照，识别条码、货号、颜色尺码与吊牌价；识别后请人工核对再提交。</view>
      <view class="entry-btns">
        <button class="entry-btn primary" :disabled="recognizing" @click="chooseImage('camera')">📷 拍照识别</button>
        <button class="entry-btn" :disabled="recognizing" @click="chooseImage('album')">🖼 相册选择</button>
      </view>
    </view>

    <ClaimOwnerPicker
      :identity="identity"
      :stores="stores"
      :staff="staff"
      :store-id="storeId"
      :claim-salesperson-id="claimSalespersonId"
      @update:store-id="handleStoreChange"
      @update:claim-salesperson-id="claimSalespersonId = $event"
    />

    <view v-if="draft" class="draft">
      <view class="card">
        <view class="card-title">吊牌原图</view>
        <image class="tag-image" :src="draft.imageUrl" mode="widthFix" @click="previewImage" />
        <view v-if="draft.mock" class="mock-hint">当前为模拟识别数据（未配置 OCR 凭证），请人工核对修改。</view>
        <view class="raw-toggle" @click="showRaw = !showRaw">{{ showRaw ? '收起识别原文 ▲' : '查看识别原文 ▼' }}</view>
        <view v-if="showRaw" class="raw-text">{{ draft.rawText || '（无）' }}</view>
      </view>

      <view class="card">
        <view class="card-title">核对商品信息</view>
        <view class="field">
          <text class="field-label">条码 *</text>
          <input v-model="form.barcode" class="field-input" placeholder="必填，未识别到请手动输入" />
        </view>
        <view class="field">
          <text class="field-label">货号</text>
          <input v-model="form.productCode" class="field-input" placeholder="留空则使用条码" />
        </view>
        <view class="field">
          <text class="field-label">品名 *</text>
          <input v-model="form.productName" class="field-input" placeholder="必填" />
        </view>
        <view class="field">
          <text class="field-label">颜色 *</text>
          <input v-model="form.colorName" class="field-input" placeholder="必填" />
        </view>
        <view class="field">
          <text class="field-label">尺码 *</text>
          <input v-model="form.sizeName" class="field-input" placeholder="必填，可点下方快选" />
        </view>
        <view v-if="sizeOptions.length" class="size-chips">
          <view
            v-for="size in sizeOptions"
            :key="size"
            class="size-chip"
            :class="{ active: form.sizeName === size }"
            @click="form.sizeName = size"
          >
            {{ size }}
          </view>
        </view>
        <view class="field">
          <text class="field-label">吊牌价 *</text>
          <input v-model="form.retailPrice" class="field-input" type="digit" placeholder="必填，如 199.00" />
        </view>
        <view class="field">
          <text class="field-label">数量</text>
          <view class="stepper">
            <view class="step-btn" @click="changeQty(-1)">−</view>
            <view class="step-num">{{ form.qty }}</view>
            <view class="step-btn" @click="changeQty(1)">＋</view>
          </view>
        </view>
      </view>

      <view class="bottom-bar">
        <button class="reset-btn" :disabled="submitting" @click="resetDraft">重新识别</button>
        <button class="submit-btn" :disabled="submitting" :loading="submitting" @click="handleSubmit">
          {{ submitting ? '提交中…' : '确认并提交报销售' }}
        </button>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';
import { onShow } from '@dcloudio/uni-app';
import { ref } from 'vue';
import { recognizeTag } from '@/api/ocr';
import { listSalespersons } from '@/api/org';
import { submitSale } from '@/api/sale';
import { listMyStores } from '@/api/store';
import type { OcrDraft, Salesperson, StoreIdentity, StoreOption } from '@/api/types';
import ClaimOwnerPicker from '@/components/ClaimOwnerPicker.vue';
import { getUser } from '@/store/user';
import { ensurePageAccess } from '@/access/routeGuard';
import { uuid } from '@/utils/uuid';

interface DraftForm {
  barcode: string;
  productCode: string;
  productName: string;
  colorName: string;
  sizeName: string;
  retailPrice: string;
  qty: number;
}

const { rootStyle } = useTheme();

const draft = ref<OcrDraft | null>(null);
const form = ref<DraftForm>({ barcode: '', productCode: '', productName: '', colorName: '', sizeName: '', retailPrice: '', qty: 1 });
const sizeOptions = ref<string[]>([]);
const showRaw = ref(false);
const recognizing = ref(false);
const submitting = ref(false);
const identity = ref<StoreIdentity>();
const isMerchant = ref(false);
const stores = ref<StoreOption[]>([]);
const storeId = ref<number>();
const claimSalespersonId = ref<number>();
const staff = ref<Salesperson[]>([]);

function chooseImage(source: 'camera' | 'album') {
  uni.chooseImage({
    count: 1,
    sourceType: [source],
    success: (res) => {
      const path = res.tempFilePaths[0];
      if (path) doRecognize(path);
    }
  });
}

function doRecognize(filePath: string) {
  recognizing.value = true;
  uni.showLoading({ title: '识别中…', mask: true });
  recognizeTag(filePath)
    .then((data) => {
      draft.value = data;
      const sizes = Array.isArray(data.sizeNames) ? data.sizeNames.filter((s) => !!s) : [];
      sizeOptions.value = sizes;
      form.value = {
        barcode: data.barcode || '',
        productCode: data.productCode || '',
        productName: data.productName || '',
        colorName: data.colorName || '',
        sizeName: sizes.length === 1 ? sizes[0] : '',
        retailPrice: data.retailPrice ? String(data.retailPrice) : '',
        qty: 1
      };
      showRaw.value = false;
    })
    .catch(() => {})
    .finally(() => {
      recognizing.value = false;
      uni.hideLoading();
    });
}

function previewImage() {
  if (draft.value?.imageUrl) {
    uni.previewImage({ urls: [draft.value.imageUrl] });
  }
}

function changeQty(delta: number) {
  const next = form.value.qty + delta;
  form.value.qty = next < 1 ? 1 : next;
}

function resetDraft() {
  draft.value = null;
  sizeOptions.value = [];
}

function handleSubmit() {
  const current = form.value;
  if (!current.barcode.trim()) {
    uni.showToast({ title: '请填写条码', icon: 'none' });
    return;
  }
  if (!current.productName.trim() || !current.colorName.trim() || !current.sizeName.trim() || !current.retailPrice.trim()) {
    uni.showToast({ title: '品名/颜色/尺码/吊牌价均为必填', icon: 'none', duration: 2500 });
    return;
  }
  if (isMerchant.value && !storeId.value) {
    uni.showToast({ title: '请先选择报销售门店', icon: 'none' });
    return;
  }
  if (submitting.value) return;
  submitting.value = true;
  submitSale(
    uuid(),
    'ocr',
    [
      {
        barcode: current.barcode.trim(),
        qty: current.qty,
        productCode: current.productCode.trim(),
        productName: current.productName.trim(),
        colorName: current.colorName.trim(),
        sizeName: current.sizeName.trim(),
        retailPrice: current.retailPrice.trim(),
        ocrImage: draft.value?.image || ''
      }
    ],
    {
      storeId: isMerchant.value ? storeId.value : undefined,
      claimSalespersonId: claimSalespersonId.value
    }
  )
    .then((result) => {
      uni.showToast({ title: '报销售成功', icon: 'success' });
      resetDraft();
      setTimeout(() => {
        uni.redirectTo({ url: '/pages/sale/detail?id=' + result.orderId });
      }, 500);
    })
    .catch(() => {})
    .finally(() => (submitting.value = false));
}

onShow(() => {
  if (!ensurePageAccess('pages/sale/ocr')) return;
  const user = getUser();
  identity.value = user?.identity;
  isMerchant.value = user?.identity === 'merchant';
  storeId.value = user?.storeId;
  if (isMerchant.value) {
    listMyStores().then((list) => (stores.value = list || [])).catch(() => {});
  } else {
    loadStaff();
  }
});

function loadStaff(id?: number) {
  const effectiveStoreId = id || storeId.value;
  if (isMerchant.value && !effectiveStoreId) return;
  listSalespersons(effectiveStoreId)
    .then((list) => (staff.value = list || []))
    .catch(() => {});
}

function handleStoreChange(id: number | undefined) {
  storeId.value = id;
  claimSalespersonId.value = undefined;
  staff.value = [];
  if (id) loadStaff(id);
}
</script>

<style scoped>
.ocr-page {
  min-height: 100vh;
  background: var(--f-bg);
  padding: 24rpx 24rpx 180rpx;
  box-sizing: border-box;
}
.entry-card {
  background: var(--f-surface);
  border-radius: 20rpx;
  padding: 32rpx 28rpx;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.entry-title {
  font-size: 32rpx;
  font-weight: 600;
  color: var(--f-text);
}
.entry-desc {
  margin-top: 12rpx;
  font-size: 24rpx;
  color: var(--f-muted);
  line-height: 1.6;
}
.entry-btns {
  display: flex;
  gap: 20rpx;
  margin-top: 24rpx;
}
.entry-btn {
  flex: 1;
  height: 88rpx;
  line-height: 88rpx;
  background: var(--f-primary-soft);
  color: var(--f-primary);
  font-size: 28rpx;
  border-radius: 14rpx;
}
.entry-btn.primary {
  background: var(--f-primary);
  color: var(--f-primary-contrast);
}
.draft {
  margin-top: 24rpx;
}
.card {
  background: var(--f-surface);
  border-radius: 20rpx;
  padding: 28rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.card-title {
  font-size: 28rpx;
  font-weight: 600;
  color: var(--f-text);
  margin-bottom: 16rpx;
}
.tag-image {
  width: 100%;
  border-radius: 12rpx;
  background: var(--f-bg);
}
.mock-hint {
  margin-top: 16rpx;
  background: var(--f-warning-soft);
  color: var(--f-warning);
  border-radius: 12rpx;
  padding: 16rpx 20rpx;
  font-size: 22rpx;
}
.raw-toggle {
  margin-top: 16rpx;
  font-size: 24rpx;
  color: var(--f-primary);
}
.raw-text {
  margin-top: 12rpx;
  background: var(--f-bg);
  border-radius: 12rpx;
  padding: 20rpx;
  font-size: 22rpx;
  color: var(--f-text-2);
  white-space: pre-wrap;
  word-break: break-all;
}
.field {
  display: flex;
  align-items: center;
  padding: 16rpx 0;
  border-top: 1rpx solid var(--f-line);
}
.field-label {
  width: 150rpx;
  font-size: 26rpx;
  color: var(--f-text-2);
}
.field-input {
  flex: 1;
  height: 72rpx;
  background: var(--f-bg);
  border-radius: 12rpx;
  padding: 0 20rpx;
  font-size: 28rpx;
}
.size-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
  padding: 12rpx 0 16rpx 150rpx;
}
.size-chip {
  padding: 10rpx 28rpx;
  border-radius: 999rpx;
  background: var(--f-line);
  color: var(--f-text-2);
  font-size: 24rpx;
}
.size-chip.active {
  background: var(--f-primary);
  color: var(--f-primary-contrast);
}
.stepper {
  display: flex;
  align-items: center;
}
.step-btn {
  width: 64rpx;
  height: 64rpx;
  line-height: 64rpx;
  text-align: center;
  background: var(--f-primary-soft);
  color: var(--f-primary);
  border-radius: 12rpx;
  font-size: 36rpx;
}
.step-num {
  min-width: 80rpx;
  text-align: center;
  font-size: 30rpx;
  font-weight: 600;
  color: var(--f-text);
}
.bottom-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  display: flex;
  gap: 20rpx;
  padding: 20rpx 24rpx calc(20rpx + env(safe-area-inset-bottom));
  background: var(--f-surface);
  box-shadow: 0 -4rpx 16rpx rgba(31, 35, 41, 0.06);
}
.reset-btn {
  width: 220rpx;
  height: 88rpx;
  line-height: 88rpx;
  background: var(--f-line);
  color: var(--f-text-2);
  font-size: 28rpx;
  border-radius: 14rpx;
}
.submit-btn {
  flex: 1;
  height: 88rpx;
  line-height: 88rpx;
  background: var(--f-primary);
  color: var(--f-primary-contrast);
  font-size: 30rpx;
  font-weight: 600;
  border-radius: 14rpx;
}
</style>
