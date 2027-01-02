<template>
  <view class="detail-page" :style="rootStyle">
    <view v-if="detail.order" class="content">
      <view class="card">
        <view class="row">
          <text class="label">单号</text>
          <text class="value">{{ detail.order.orderNo }}</text>
        </view>
        <view class="row">
          <text class="label">门店</text>
          <text class="value">{{ detail.storeName || '-' }}</text>
        </view>
        <view class="row">
          <text class="label">业务日期</text>
          <text class="value">{{ detail.order.bizDate }}</text>
        </view>
        <view class="row">
          <text class="label">状态</text>
          <text class="value status" :class="statusClass(detail.order.status)">{{ statusLabel(detail.order.status) }}</text>
        </view>
        <view class="row">
          <text class="label">来源</text>
          <text class="value">{{ detail.order.source === 'ocr' ? 'OCR 识别' : '扫码' }}</text>
        </view>
        <view class="row">
          <text class="label">营业员</text>
          <text class="value">{{ salespersonText }}</text>
        </view>
      </view>

      <view class="card">
        <view class="card-title">商品明细</view>
        <view v-for="item in detail.items" :key="item.id" class="goods">
          <view v-if="returnMode && returnType === 'partial'" class="check" :class="{ checked: selected[item.id] }" @click="toggleItem(item)">
            {{ selected[item.id] ? '✓' : '' }}
          </view>
          <view class="goods-main">
            <view class="goods-name">{{ item.productName }}</view>
            <view class="goods-sku">{{ item.productCode }} · {{ item.colorName }} / {{ item.sizeName }}</view>
            <view class="goods-barcode">{{ item.barcode }}</view>
            <view v-if="item.returnedQty > 0" class="goods-returned">已退 {{ item.returnedQty }} 件，可退 {{ available(item) }} 件</view>
            <view
              v-if="returnMode && returnType === 'partial' && selected[item.id] && isCodeManaged(item)"
              class="return-code-panel"
            >
              <view class="return-code-tip">逐枚扫描溯源码，扫几枚退几件（最多 {{ available(item) }} 枚）</view>
              <view v-for="code in returnCodes[item.id] || []" :key="code" class="return-code-row">
                <text class="return-code-value">{{ code }}</text>
                <text class="return-code-remove" @click="removeReturnCode(item, code)">移除</text>
              </view>
              <view class="code-input-row">
                <input
                  v-model="returnCodeInputs[item.id]"
                  class="code-input"
                  placeholder="粘贴溯源链接或码值"
                  @confirm="addReturnCode(item)"
                />
                <view class="code-add-btn" @click="addReturnCode(item)">添加</view>
              </view>
              <!-- #ifndef H5 -->
              <button class="scan-code-btn" :disabled="scanningItemId === item.id" @click="scanForReturn(item)">
                {{ scanningItemId === item.id ? '校验中…' : '扫码添加退货码' }}
              </button>
              <!-- #endif -->
            </view>
          </view>
          <view class="goods-right">
            <view
              v-if="returnMode && returnType === 'partial' && selected[item.id] && isCodeManaged(item)"
              class="scanned-count"
            >
              已扫 {{ (returnCodes[item.id] || []).length }} 枚
            </view>
            <view
              v-else-if="returnMode && returnType === 'partial' && selected[item.id]"
              class="stepper"
            >
              <view class="step-btn" @click="changeReturnQty(item, -1)">−</view>
              <view class="step-num">{{ returnQty[item.id] }}</view>
              <view class="step-btn" @click="changeReturnQty(item, 1)">＋</view>
            </view>
            <view v-else class="goods-qty">×{{ item.qty }}</view>
            <view class="goods-amount">¥{{ item.amount }}</view>
          </view>
        </view>
      </view>

      <view v-if="returnMode" class="card">
        <view class="card-title">退货方式</view>
        <view class="type-row">
          <view class="type-chip" :class="{ active: returnType === 'partial' }" @click="returnType = 'partial'">部分退货</view>
          <view class="type-chip" :class="{ active: returnType === 'void' }" @click="returnType = 'void'">整单作废</view>
        </view>
        <input v-model="reason" class="reason-input" placeholder="退货原因（选填）" />
        <view v-if="returnType === 'void'" class="void-hint">
          作废后整单全部商品退回，单据不可再退。系统将处理本单全部可退溯源码，无需逐枚扫描。
        </view>
      </view>

      <view class="total-card">
        <text>合计 {{ detail.order.totalQty }} 件</text>
        <text class="total-amount">¥{{ detail.order.totalAmount }}</text>
      </view>
    </view>
    <view v-else class="empty">{{ loadError || '加载中…' }}</view>

    <view v-if="canReturn" class="bottom-bar">
      <block v-if="!returnMode">
        <button class="bar-btn danger" @click="enterReturn">申请退货</button>
      </block>
      <block v-else>
        <button class="bar-btn" :disabled="submitting" @click="cancelReturn">取消</button>
        <button class="bar-btn danger" :disabled="submitting" :loading="submitting" @click="handleSubmitReturn">
          {{ submitting ? '提交中…' : '确认退货' }}
        </button>
      </block>
    </view>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';
import { onLoad } from '@dcloudio/uni-app';
import { ensurePageAccess } from '@/access/routeGuard';
import { computed, ref } from 'vue';
import { getSaleDetail, scanReturnCode, submitReturn } from '@/api/sale';
import type { ReturnItemInput } from '@/api/sale';
import type { SaleDetail, SaleItemVO } from '@/api/types';
import { getUser } from '@/store/user';
import { uuid } from '@/utils/uuid';

const { rootStyle } = useTheme();

const detail = ref<Partial<SaleDetail>>({});
const loadError = ref('');
const returnMode = ref(false);
const returnType = ref<'partial' | 'void'>('partial');
const reason = ref('');
const selected = ref<Record<number, boolean>>({});
const returnQty = ref<Record<number, number>>({});
const returnCodes = ref<Record<number, string[]>>({});
const returnCodeInputs = ref<Record<number, string>>({});
const scanningItemId = ref<number | null>(null);
const submitting = ref(false);
const orderId = ref(0);

const salespersonText = computed(() => {
  const list = detail.value.salespersons || [];
  if (!list.length) return '-';
  return list.map((item) => item.salespersonName).join('、');
});

function statusLabel(status?: string): string {
  if (status === 'submitted') return '已提交';
  if (status === 'partial_returned') return '部分退货';
  if (status === 'voided') return '已作废';
  return status || '-';
}

function statusClass(status?: string): string {
  if (status === 'voided') return 'st-voided';
  if (status === 'partial_returned') return 'st-partial';
  return 'st-ok';
}

const canReturn = computed(() => {
  const order = detail.value.order;
  if (!order || order.status === 'voided') return false;
  const identity = getUser()?.identity;
  if (identity !== 'store' && identity !== 'staff') return false;
  return (detail.value.items || []).some((item) => item.qty - item.returnedQty > 0);
});

function available(item: SaleItemVO): number {
  return item.qty - item.returnedQty;
}

function enterReturn() {
  returnMode.value = true;
  returnType.value = 'partial';
  selected.value = {};
  returnQty.value = {};
  returnCodes.value = {};
  returnCodeInputs.value = {};
  reason.value = '';
}

function cancelReturn() {
  returnMode.value = false;
}

function toggleItem(item: SaleItemVO) {
  if (available(item) <= 0) {
    uni.showToast({ title: '该商品已无可退数量', icon: 'none' });
    return;
  }
  if (selected.value[item.id]) {
    delete selected.value[item.id];
    delete returnQty.value[item.id];
    delete returnCodes.value[item.id];
    delete returnCodeInputs.value[item.id];
  } else {
    selected.value[item.id] = true;
    returnQty.value[item.id] = 1;
    if (isCodeManaged(item)) {
      returnCodes.value[item.id] = [];
      returnCodeInputs.value[item.id] = '';
    }
  }
}

function isCodeManaged(item: SaleItemVO): boolean {
  return (detail.value.qrcodes || []).some((code) => code.orderItemId === item.id);
}

function hasReturnCode(value: string): boolean {
  return Object.values(returnCodes.value).some((codes) => codes.includes(value));
}

function removeReturnCode(item: SaleItemVO, value: string) {
  const codes = returnCodes.value[item.id] || [];
  returnCodes.value[item.id] = codes.filter((code) => code !== value);
}

async function addReturnCode(item: SaleItemVO, rawContent?: string) {
  const content = (rawContent ?? returnCodeInputs.value[item.id] ?? '').trim();
  if (!content || scanningItemId.value !== null) return;
  const codes = returnCodes.value[item.id] || [];
  if (codes.length >= available(item)) {
    uni.showToast({ title: `最多可退 ${available(item)} 枚`, icon: 'none' });
    return;
  }
  scanningItemId.value = item.id;
  try {
    const resolved = await scanReturnCode(orderId.value, content);
    if (resolved.orderItemId !== item.id) {
      uni.showToast({ title: '该溯源码不属于当前选中的商品明细', icon: 'none', duration: 2500 });
      return;
    }
    if (hasReturnCode(resolved.uniqueValue)) {
      uni.showToast({ title: '该溯源码已添加，请勿重复扫描', icon: 'none' });
      return;
    }
    returnCodes.value[item.id] = [...codes, resolved.uniqueValue];
    returnCodeInputs.value[item.id] = '';
  } catch {
    // request 层展示后端原文，保留输入便于重试。
  } finally {
    scanningItemId.value = null;
  }
}

function scanForReturn(item: SaleItemVO) {
  // #ifdef H5
  uni.showToast({ title: '请在输入框粘贴溯源链接或码值', icon: 'none' });
  // #endif
  // #ifndef H5
  uni.scanCode({
    success: (res) => addReturnCode(item, res.result),
    fail: () => uni.showToast({ title: '扫码取消或失败', icon: 'none' })
  });
  // #endif
}

function changeReturnQty(item: SaleItemVO, delta: number) {
  const max = available(item);
  const next = (returnQty.value[item.id] || 1) + delta;
  if (next < 1) return;
  if (next > max) {
    uni.showToast({ title: `最多可退 ${max} 件`, icon: 'none' });
    return;
  }
  returnQty.value[item.id] = next;
}

function handleSubmitReturn() {
  if (submitting.value) return;
  if (returnType.value === 'void') {
    uni.showModal({
      title: '整单作废',
      content: '作废后整单全部商品退回，系统将处理全部可退溯源码。确认作废？',
      success: (res) => {
        if (res.confirm) doSubmit(undefined);
      }
    });
    return;
  }
  const items: ReturnItemInput[] = [];
  for (const idText of Object.keys(selected.value)) {
    const itemId = Number(idText);
    const item = (detail.value.items || []).find((candidate) => candidate.id === itemId);
    if (!item) continue;
    if (isCodeManaged(item)) {
      const traceCodes = returnCodes.value[itemId] || [];
      if (!traceCodes.length) {
        uni.showToast({ title: `请扫描商品“${item.productName}”的退货溯源码`, icon: 'none', duration: 2500 });
        return;
      }
      if (traceCodes.length > available(item)) {
        uni.showToast({ title: `商品“${item.productName}”超出可退数量`, icon: 'none' });
        return;
      }
      items.push({ orderItemId: itemId, qty: traceCodes.length, traceCodes });
    } else {
      items.push({ orderItemId: itemId, qty: returnQty.value[itemId] || 1 });
    }
  }
  if (!items.length) {
    uni.showToast({ title: '请勾选要退货的商品', icon: 'none' });
    return;
  }
  doSubmit(items);
}

function doSubmit(items?: ReturnItemInput[]) {
  submitting.value = true;
  submitReturn(uuid(), orderId.value, returnType.value, reason.value.trim(), items)
    .then((result) => {
      uni.showToast({ title: returnType.value === 'void' ? '已作废' : '退货成功', icon: 'success' });
      returnMode.value = false;
      getSaleDetail(orderId.value)
        .then((data) => (detail.value = data))
        .catch(() => {});
    })
    .catch(() => {})
    .finally(() => (submitting.value = false));
}

onLoad((options) => {
  if (!ensurePageAccess('pages/sale/detail')) return;
  const id = Number(options?.id);
  if (!id) {
    loadError.value = '缺少单据 ID';
    return;
  }
  orderId.value = id;
  getSaleDetail(id)
    .then((data) => (detail.value = data))
    .catch(() => (loadError.value = '单据加载失败'));
});
</script>

<style scoped>
.detail-page {
  min-height: 100vh;
  background: var(--f-bg);
  padding: 24rpx 24rpx 180rpx;
  box-sizing: border-box;
}
.card {
  background: var(--f-surface);
  border-radius: 20rpx;
  padding: 28rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.row {
  display: flex;
  justify-content: space-between;
  padding: 12rpx 0;
}
.label {
  font-size: 26rpx;
  color: var(--f-muted);
}
.value {
  font-size: 26rpx;
  color: var(--f-text);
}
.status {
  padding: 2rpx 16rpx;
  border-radius: 8rpx;
  font-size: 22rpx;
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
.card-title {
  font-size: 28rpx;
  font-weight: 600;
  color: var(--f-text);
  margin-bottom: 16rpx;
}
.goods {
  display: flex;
  justify-content: space-between;
  padding: 20rpx 0;
  border-top: 1rpx solid var(--f-line);
}
.goods-name {
  font-size: 28rpx;
  font-weight: 600;
  color: var(--f-text);
}
.goods-sku {
  margin-top: 8rpx;
  font-size: 24rpx;
  color: var(--f-text-2);
}
.goods-barcode {
  margin-top: 6rpx;
  font-size: 22rpx;
  color: var(--f-muted);
}
.goods-returned {
  margin-top: 6rpx;
  font-size: 22rpx;
  color: var(--f-warning);
}
.return-code-panel {
  margin-top: 16rpx;
  padding: 16rpx;
  background: var(--f-surface-2);
  border-radius: 12rpx;
}
.return-code-tip {
  font-size: 22rpx;
  color: var(--f-text-2);
  margin-bottom: 12rpx;
}
.return-code-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 8rpx 0;
  border-top: 1rpx solid var(--f-line);
}
.return-code-value {
  flex: 1;
  font-size: 22rpx;
  color: var(--f-text);
  word-break: break-all;
}
.return-code-remove {
  margin-left: 16rpx;
  font-size: 22rpx;
  color: var(--f-danger);
}
.code-input-row {
  display: flex;
  gap: 12rpx;
  margin-top: 12rpx;
}
.code-input {
  flex: 1;
  height: 64rpx;
  padding: 0 16rpx;
  background: var(--f-surface);
  border: 1rpx solid var(--f-line);
  border-radius: 10rpx;
  font-size: 24rpx;
}
.code-add-btn {
  min-width: 96rpx;
  height: 64rpx;
  line-height: 64rpx;
  text-align: center;
  background: var(--f-primary);
  color: var(--f-primary-contrast);
  border-radius: 10rpx;
  font-size: 24rpx;
}
.scan-code-btn {
  margin: 14rpx 0 0;
  height: 64rpx;
  line-height: 64rpx;
  background: var(--f-primary-soft);
  color: var(--f-primary);
  font-size: 24rpx;
  border-radius: 10rpx;
}
.scanned-count {
  font-size: 24rpx;
  color: var(--f-primary);
  white-space: nowrap;
}
.check {
  width: 40rpx;
  height: 40rpx;
  border-radius: 50%;
  border: 2rpx solid var(--f-muted);
  margin-right: 20rpx;
  align-self: center;
  text-align: center;
  line-height: 40rpx;
  font-size: 24rpx;
  color: transparent;
  flex-shrink: 0;
}
.check.checked {
  background: var(--f-primary);
  border-color: var(--f-primary);
  color: var(--f-primary-contrast);
}
.stepper {
  display: flex;
  align-items: center;
}
.step-btn {
  width: 56rpx;
  height: 56rpx;
  line-height: 56rpx;
  text-align: center;
  background: var(--f-primary-soft);
  color: var(--f-primary);
  border-radius: 10rpx;
  font-size: 32rpx;
}
.step-num {
  min-width: 64rpx;
  text-align: center;
  font-size: 28rpx;
  font-weight: 600;
  color: var(--f-text);
}
.type-row {
  display: flex;
  gap: 20rpx;
}
.type-chip {
  flex: 1;
  height: 72rpx;
  line-height: 72rpx;
  text-align: center;
  border-radius: 12rpx;
  background: var(--f-line);
  color: var(--f-text-2);
  font-size: 28rpx;
}
.type-chip.active {
  background: var(--f-primary);
  color: var(--f-primary-contrast);
}
.reason-input {
  margin-top: 20rpx;
  height: 80rpx;
  background: var(--f-bg);
  border-radius: 12rpx;
  padding: 0 24rpx;
  font-size: 28rpx;
}
.void-hint {
  margin-top: 16rpx;
  font-size: 22rpx;
  color: var(--f-warning);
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
.bar-btn {
  flex: 1;
  height: 88rpx;
  line-height: 88rpx;
  background: var(--f-line);
  color: var(--f-text-2);
  font-size: 30rpx;
  border-radius: 14rpx;
}
.bar-btn.danger {
  background: var(--f-danger);
  color: var(--f-primary-contrast);
}
.goods-right {
  text-align: right;
}
.goods-qty {
  font-size: 26rpx;
  color: var(--f-text-2);
}
.goods-amount {
  margin-top: 8rpx;
  font-size: 28rpx;
  font-weight: 600;
  color: var(--f-danger);
}
.total-card {
  background: var(--f-surface);
  border-radius: 20rpx;
  padding: 28rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 28rpx;
  color: var(--f-text-2);
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.total-amount {
  font-size: 36rpx;
  font-weight: 700;
  color: var(--f-danger);
}
.empty {
  text-align: center;
  color: var(--f-muted);
  font-size: 26rpx;
  padding: 96rpx 0;
}
</style>
