<template>
  <view class="page" :style="rootStyle">
    <view class="card">
      <view class="field-label">退货仓库</view>
      <picker v-if="warehouses.length" :range="warehouses" range-key="name" @change="onWarehouseChange">
        <view class="picker-value">{{ selectedWarehouse?.name || '请选择仓库' }} ›</view>
      </picker>
      <view v-else class="empty-inline">当前账号没有已授权仓库</view>
    </view>

    <view class="card">
      <view class="field-label">扫描退回商品的溯源码</view>
      <view class="scan-row">
        <input
          v-model="content"
          class="code-input"
          placeholder="只能退本仓发出的溯源码"
          confirm-type="done"
          @confirm="handleContent()"
        />
        <view class="add-btn" :class="{ disabled: scanning }" @click="handleContent()">添加</view>
      </view>
      <!-- #ifndef H5 -->
      <button class="camera-btn" :disabled="scanning" @click="scanByCamera">相机扫码</button>
      <!-- #endif -->
      <view class="tip">扫码只定位原销售单，不改变状态。确认退货后才提交；已领奖记录和售后审计会保留。</view>
    </view>

    <view v-for="group in groups" :key="group.orderId" class="card">
      <view class="order-head">
        <text class="order-no">{{ group.orderNo }}</text>
        <text class="order-count">{{ group.codes.length }} 枚</text>
      </view>
      <view v-for="code in group.codes" :key="code.uniqueValue" class="code-row">
        <view class="code-main">
          <view class="goods">{{ code.productName || '商品' }} · {{ code.colorName || '-' }} / {{ code.sizeName || '-' }}</view>
          <view class="code-value">{{ code.uniqueValue }}</view>
          <view v-if="code.rewardOutcome === 'SUCCESS'" class="reward-warning">该码已领奖，退货将触发风险与佣金处理</view>
        </view>
        <text class="remove" @click="removeCode(group.orderId, code.uniqueValue)">移除</text>
      </view>
    </view>

    <view v-if="groups.length" class="card">
      <view class="field-label">退货原因</view>
      <input v-model="reason" class="reason-input" maxlength="200" placeholder="请输入退货原因" />
    </view>

    <view v-if="!groups.length" class="empty">尚未扫描退货溯源码</view>

    <view class="bottom-bar">
      <view class="total">{{ groups.length }} 张原单 / {{ totalCodes }} 件</view>
      <button class="submit-btn" :disabled="!groups.length || submitting || !warehouseId" :loading="submitting" @click="confirmSubmit">
        确认退货收货
      </button>
    </view>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';
import { computed, ref } from 'vue';
import { onShow } from '@dcloudio/uni-app';
import { getWarehouseOptions, scanWarehouseReturn, submitWarehouseReturn } from '@/api/warehouse';
import type { StoreOption, WarehouseReturnScanResult } from '@/api/types';
import { ensurePageAccess } from '@/access/routeGuard';
import { uuid } from '@/utils/uuid';

interface ReturnGroup {
  orderId: number;
  orderNo: string;
  codes: WarehouseReturnScanResult[];
}

const { rootStyle } = useTheme();

const warehouses = ref<StoreOption[]>([]);
const warehouseId = ref(0);
const content = ref('');
const scanning = ref(false);
const submitting = ref(false);
const reason = ref('仓库收到退货');
const groups = ref<ReturnGroup[]>([]);
const requestIds = ref<Record<number, string>>({});

const selectedWarehouse = computed(() => warehouses.value.find((item) => item.id === warehouseId.value));
const totalCodes = computed(() => groups.value.reduce((sum, group) => sum + group.codes.length, 0));

async function loadOptions() {
  warehouses.value = await getWarehouseOptions();
  if (!warehouses.value.length) {
    warehouseId.value = 0;
    return;
  }
  const lastId = Number(uni.getStorageSync('warehouse-last-return-id') || 0);
  const selected = warehouses.value.find((item) => item.id === lastId) || warehouses.value[0];
  if (!warehouseId.value) warehouseId.value = selected.id;
}

function onWarehouseChange(event: { detail: { value: string | number } }) {
  const selected = warehouses.value[Number(event.detail.value)];
  if (!selected) return;
  if (groups.value.length && selected.id !== warehouseId.value) {
    uni.showToast({ title: '请先处理当前仓库的退货清单', icon: 'none' });
    return;
  }
  warehouseId.value = selected.id;
  uni.setStorageSync('warehouse-last-return-id', selected.id);
}

function allCodes(): WarehouseReturnScanResult[] {
  return groups.value.flatMap((group) => group.codes);
}

async function handleContent(raw?: string) {
  const value = (raw ?? content.value).trim();
  if (!value || scanning.value || !warehouseId.value) return;
  scanning.value = true;
  try {
    const hit = await scanWarehouseReturn(warehouseId.value, value);
    if (allCodes().some((code) => code.uniqueValue === hit.uniqueValue)) {
      uni.showToast({ title: '该溯源码已在退货清单', icon: 'none' });
      return;
    }
    let group = groups.value.find((item) => item.orderId === hit.orderId);
    if (!group) {
      group = { orderId: hit.orderId, orderNo: hit.orderNo, codes: [] };
      groups.value.push(group);
      requestIds.value[hit.orderId] = uuid();
    }
    group.codes.push(hit);
    content.value = '';
  } finally {
    scanning.value = false;
  }
}

function scanByCamera() {
  uni.scanCode({
    success: (result) => handleContent(result.result),
    fail: () => uni.showToast({ title: '扫码取消或失败，可手动输入', icon: 'none' })
  });
}

function removeCode(orderId: number, uniqueValue: string) {
  const group = groups.value.find((item) => item.orderId === orderId);
  if (!group) return;
  group.codes = group.codes.filter((code) => code.uniqueValue !== uniqueValue);
  if (!group.codes.length) {
    groups.value = groups.value.filter((item) => item.orderId !== orderId);
    delete requestIds.value[orderId];
  }
}

function confirmSubmit() {
  if (!groups.value.length || submitting.value) return;
  if (!reason.value.trim()) {
    uni.showToast({ title: '请填写退货原因', icon: 'none' });
    return;
  }
  uni.showModal({
    title: '确认退货',
    content: `将按 ${groups.value.length} 张原销售单提交 ${totalCodes.value} 枚溯源码，确认？`,
    success: (res) => {
      if (res.confirm) void doSubmit();
    }
  });
}

async function doSubmit() {
  submitting.value = true;
  let successOrders = 0;
  const failedOrders: string[] = [];
  try {
    for (const group of [...groups.value]) {
      if (!requestIds.value[group.orderId]) requestIds.value[group.orderId] = uuid();
      try {
        await submitWarehouseReturn({
          requestId: requestIds.value[group.orderId],
          warehouseId: warehouseId.value,
          orderId: group.orderId,
          reason: reason.value.trim(),
          type: 'partial',
          items: group.codes.map((code) => ({
            orderItemId: code.orderItemId,
            qty: 1,
            traceCodes: [code.uniqueValue]
          }))
        });
        successOrders += 1;
        groups.value = groups.value.filter((item) => item.orderId !== group.orderId);
        delete requestIds.value[group.orderId];
      } catch {
        failedOrders.push(group.orderNo);
      }
    }
    if (!failedOrders.length) {
      uni.showModal({ title: '退货成功', content: `已处理 ${successOrders} 张原销售单`, showCancel: false });
    } else {
      uni.showModal({
        title: '部分完成',
        content: `成功 ${successOrders} 单；失败 ${failedOrders.length} 单，失败清单已保留，可重试。${failedOrders.join('、')}`,
        showCancel: false
      });
    }
  } finally {
    submitting.value = false;
  }
}

onShow(() => {
  if (!ensurePageAccess('pages/warehouse/return')) return;
  void loadOptions().catch(() => {});
});
</script>

<style scoped>
.page { min-height: 100vh; background: var(--f-bg); padding: 24rpx 24rpx 180rpx; box-sizing: border-box; }
.card { background: var(--f-surface); border-radius: 20rpx; padding: 28rpx; margin-bottom: 20rpx; box-shadow: 0 6rpx 24rpx rgba(31,35,41,.06); }
.field-label { font-size: 26rpx; color: var(--f-text-2); margin-bottom: 16rpx; }
.picker-value { font-size: 30rpx; color: var(--f-text); padding: 12rpx 0; }
.scan-row { display: flex; gap: 16rpx; align-items: center; }
.code-input, .reason-input { flex: 1; height: 80rpx; background: var(--f-bg); border-radius: 12rpx; padding: 0 20rpx; font-size: 26rpx; }
.add-btn { width: 112rpx; height: 80rpx; line-height: 80rpx; text-align: center; background: var(--f-primary); color: var(--f-primary-contrast); border-radius: 12rpx; font-size: 28rpx; }
.add-btn.disabled { opacity: .6; }
.camera-btn { margin-top: 20rpx; height: 76rpx; line-height: 76rpx; background: var(--f-primary-soft); color: var(--f-primary); font-size: 28rpx; border-radius: 12rpx; }
.tip { margin-top: 18rpx; color: var(--f-muted); font-size: 22rpx; line-height: 1.6; }
.empty, .empty-inline { color: var(--f-muted); font-size: 26rpx; text-align: center; padding: 36rpx 0; }
.order-head { display: flex; justify-content: space-between; padding-bottom: 12rpx; border-bottom: 1rpx solid var(--f-line); }
.order-no { font-size: 28rpx; font-weight: 600; color: var(--f-text); }
.order-count { font-size: 24rpx; color: var(--f-primary); }
.code-row { display: flex; align-items: center; padding: 20rpx 0; border-bottom: 1rpx solid var(--f-line); }
.code-row:last-child { border-bottom: none; }
.code-main { flex: 1; min-width: 0; }
.goods { font-size: 26rpx; color: var(--f-text); }
.code-value { margin-top: 8rpx; font-size: 22rpx; color: var(--f-muted); word-break: break-all; }
.reward-warning { margin-top: 8rpx; color: var(--f-warning); font-size: 22rpx; }
.remove { color: var(--f-danger); font-size: 24rpx; margin-left: 16rpx; }
.bottom-bar { position: fixed; left: 0; right: 0; bottom: 0; background: var(--f-surface); padding: 18rpx 24rpx calc(18rpx + env(safe-area-inset-bottom)); display: flex; align-items: center; gap: 24rpx; box-shadow: 0 -4rpx 20rpx rgba(31,35,41,.06); }
.total { font-size: 24rpx; color: var(--f-text-2); white-space: nowrap; }
.submit-btn { flex: 1; height: 88rpx; line-height: 88rpx; background: var(--f-primary); color: var(--f-primary-contrast); border-radius: 44rpx; font-size: 30rpx; }
.submit-btn[disabled] { opacity: .5; }
</style>
