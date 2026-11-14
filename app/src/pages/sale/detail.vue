<template>
  <view class="detail-page">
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
            <view v-if="item.returnedQty > 0" class="goods-returned">已退 {{ item.returnedQty }} 件，可退 {{ item.qty - item.returnedQty }} 件</view>
          </view>
          <view class="goods-right">
            <view v-if="returnMode && returnType === 'partial' && selected[item.id]" class="stepper">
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
        <view v-if="returnType === 'void'" class="void-hint">作废后整单全部商品退回，单据不可再退。</view>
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
import { onLoad } from '@dcloudio/uni-app';
import { computed, ref } from 'vue';
import { getSaleDetail, submitReturn } from '@/api/sale';
import type { SaleDetail, SaleItemVO } from '@/api/types';
import { getUser } from '@/store/user';
import { uuid } from '@/utils/uuid';

const detail = ref<Partial<SaleDetail>>({});
const loadError = ref('');
const returnMode = ref(false);
const returnType = ref<'partial' | 'void'>('partial');
const reason = ref('');
const selected = ref<Record<number, boolean>>({});
const returnQty = ref<Record<number, number>>({});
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
  } else {
    selected.value[item.id] = true;
    returnQty.value[item.id] = 1;
  }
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
  const items =
    returnType.value === 'partial'
      ? Object.keys(selected.value).map((id) => ({ orderItemId: Number(id), qty: returnQty.value[Number(id)] }))
      : undefined;
  if (returnType.value === 'partial' && !items?.length) {
    uni.showToast({ title: '请勾选要退货的商品', icon: 'none' });
    return;
  }
  if (returnType.value === 'void') {
    uni.showModal({
      title: '整单作废',
      content: '作废后整单全部商品退回，确认作废？',
      success: (res) => {
        if (res.confirm) doSubmit(items);
      }
    });
    return;
  }
  doSubmit(items);
}

function doSubmit(items?: { orderItemId: number; qty: number }[]) {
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
  background: #f5f6fa;
  padding: 24rpx 24rpx 180rpx;
  box-sizing: border-box;
}
.card {
  background: #ffffff;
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
  color: #909399;
}
.value {
  font-size: 26rpx;
  color: #1f2329;
}
.status {
  padding: 2rpx 16rpx;
  border-radius: 8rpx;
  font-size: 22rpx;
}
.st-ok {
  background: #e8f5ec;
  color: #2a9d5c;
}
.st-partial {
  background: #fdf3e7;
  color: #b96a1b;
}
.st-voided {
  background: #fdecec;
  color: #e65d57;
}
.card-title {
  font-size: 28rpx;
  font-weight: 600;
  color: #1f2329;
  margin-bottom: 16rpx;
}
.goods {
  display: flex;
  justify-content: space-between;
  padding: 20rpx 0;
  border-top: 1rpx solid #f2f3f7;
}
.goods-name {
  font-size: 28rpx;
  font-weight: 600;
  color: #1f2329;
}
.goods-sku {
  margin-top: 8rpx;
  font-size: 24rpx;
  color: #606266;
}
.goods-barcode {
  margin-top: 6rpx;
  font-size: 22rpx;
  color: #a0a4ab;
}
.goods-returned {
  margin-top: 6rpx;
  font-size: 22rpx;
  color: #b96a1b;
}
.check {
  width: 40rpx;
  height: 40rpx;
  border-radius: 50%;
  border: 2rpx solid #c0c4cc;
  margin-right: 20rpx;
  align-self: center;
  text-align: center;
  line-height: 40rpx;
  font-size: 24rpx;
  color: #ffffff;
  flex-shrink: 0;
}
.check.checked {
  background: #2b6cb0;
  border-color: #2b6cb0;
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
  background: #eef3fa;
  color: #2b6cb0;
  border-radius: 10rpx;
  font-size: 32rpx;
}
.step-num {
  min-width: 64rpx;
  text-align: center;
  font-size: 28rpx;
  font-weight: 600;
  color: #1f2329;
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
  background: #f2f3f7;
  color: #606266;
  font-size: 28rpx;
}
.type-chip.active {
  background: #2b6cb0;
  color: #ffffff;
}
.reason-input {
  margin-top: 20rpx;
  height: 80rpx;
  background: #f7f8fa;
  border-radius: 12rpx;
  padding: 0 24rpx;
  font-size: 28rpx;
}
.void-hint {
  margin-top: 16rpx;
  font-size: 22rpx;
  color: #b96a1b;
}
.bottom-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  display: flex;
  gap: 20rpx;
  padding: 20rpx 24rpx calc(20rpx + env(safe-area-inset-bottom));
  background: #ffffff;
  box-shadow: 0 -4rpx 16rpx rgba(31, 35, 41, 0.06);
}
.bar-btn {
  flex: 1;
  height: 88rpx;
  line-height: 88rpx;
  background: #f2f3f7;
  color: #606266;
  font-size: 30rpx;
  border-radius: 14rpx;
}
.bar-btn.danger {
  background: #e65d57;
  color: #ffffff;
}
.goods-right {
  text-align: right;
}
.goods-qty {
  font-size: 26rpx;
  color: #606266;
}
.goods-amount {
  margin-top: 8rpx;
  font-size: 28rpx;
  font-weight: 600;
  color: #e65d57;
}
.total-card {
  background: #ffffff;
  border-radius: 20rpx;
  padding: 28rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 28rpx;
  color: #606266;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.total-amount {
  font-size: 36rpx;
  font-weight: 700;
  color: #e65d57;
}
.empty {
  text-align: center;
  color: #a0a4ab;
  font-size: 26rpx;
  padding: 96rpx 0;
}
</style>
