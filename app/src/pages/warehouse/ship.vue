<template>
  <view class="page" :style="rootStyle">
    <view class="card">
      <view class="field-label">发货仓库</view>
      <picker v-if="warehouses.length" :range="warehouses" range-key="name" @change="onWarehouseChange">
        <view class="picker-value">{{ selectedWarehouse?.name || '请选择仓库' }} ›</view>
      </picker>
      <view v-else class="empty-inline">当前账号没有已授权仓库</view>
    </view>

    <view v-if="mallOrder" class="card mall-order">
      <view class="list-head">
        <text>{{ mallOrder.order.externalOrderNo }}</text>
        <text class="mall-status">{{ mallOrder.order.status }}</text>
      </view>
      <view class="mall-totals">订购 {{ mallOrder.orderedQty }} · 已发 {{ mallOrder.shippedQty }} · 剩余 {{ mallOrder.remainingQty }}</view>
      <view v-for="item in mallOrder.items" :key="item.id" class="mall-item">
        <text>{{ item.productName }} · {{ item.colorName }}/{{ item.sizeName }}</text>
        <text>{{ item.shippedQty }}/{{ item.orderedQty }}</text>
      </view>
    </view>

    <view class="card">
      <view class="field-label">扫描或粘贴溯源码</view>
      <view class="scan-row">
        <input
          v-model="content"
          class="code-input"
          placeholder="溯源链接、码值，支持扫码枪回车"
          confirm-type="done"
          @confirm="handleContent()"
        />
        <view class="add-btn" :class="{ disabled: scanning }" @click="handleContent()">添加</view>
      </view>
      <!-- #ifndef H5 -->
      <button class="camera-btn" :disabled="scanning" @click="scanByCamera">相机扫码</button>
      <!-- #endif -->
      <view class="tip">每枚溯源码只能添加一次；移除后可重新扫描。确认发货时才统一上报。</view>
    </view>

    <view v-if="mallOrderId && canOverride" class="card override-card">
      <view class="override-head">
        <text>错 SKU / 超量时申请异常发货</text>
        <switch :checked="override" color="var(--f-warning)" @change="onOverrideChange" />
      </view>
      <input v-if="override" v-model="overrideReason" class="reason-input" placeholder="必填：异常发货原因，将写入审计" maxlength="500" />
    </view>

    <view class="card">
      <view class="list-head">
        <text>本批清单（{{ cart.length }} 枚）</text>
        <text v-if="cart.length" class="clear" @click="clearCart">清空</text>
      </view>
      <view v-if="!cart.length" class="empty">尚未扫描溯源码</view>
      <view v-for="(item, index) in cart" :key="item.uniqueValue" class="code-row">
        <view class="code-index">{{ index + 1 }}</view>
        <view class="code-main">
          <view class="goods">{{ item.productName || '商品' }} · {{ item.colorName || '-' }} / {{ item.sizeName || '-' }}</view>
          <view class="code-value">{{ item.uniqueValue }}</view>
        </view>
        <text class="remove" @click="removeItem(item.uniqueValue)">移除</text>
      </view>
    </view>

    <view class="bottom-bar">
      <view class="total">本批 <text>{{ cart.length }}</text> 件</view>
      <button class="submit-btn" :disabled="!cart.length || submitting || !warehouseId" :loading="submitting" @click="confirmSubmit">
        确认发货并上报
      </button>
    </view>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';
import { computed, ref } from 'vue';
import { onLoad, onShow } from '@dcloudio/uni-app';
import { getWarehouseOptions, scanWarehouseCode, shipWarehouse } from '@/api/warehouse';
import { getMallOrder, shipMallOrder, type MallOrderVO } from '@/api/mall';
import type { StoreOption } from '@/api/types';
import { getUser, isLoggedIn } from '@/store/user';
import { ensurePageAccess } from '@/access/routeGuard';
import { uuid } from '@/utils/uuid';
import {
  addWarehouseCode,
  cartStorageKey,
  clearWarehouseCart,
  loadWarehouseCart,
  removeWarehouseCode,
  saveWarehouseCart,
  type WarehouseCartItem,
  type WarehouseCartStorage
} from '@/utils/warehouseCart';

const { rootStyle } = useTheme();

const user = getUser();
const storage = uni as unknown as WarehouseCartStorage;
const warehouses = ref<StoreOption[]>([]);
const warehouseId = ref(0);
const cart = ref<WarehouseCartItem[]>([]);
const content = ref('');
const scanning = ref(false);
const submitting = ref(false);
const requestId = ref('');
const mallOrderId = ref(0);
const mallOrder = ref<(MallOrderVO & { storeName?: string }) | null>(null);
const override = ref(false);
const overrideReason = ref('');

const selectedWarehouse = computed(() => warehouses.value.find((item) => item.id === warehouseId.value));
const canOverride = computed(() => {
  const permissions = user?.permissions || [];
  return permissions.includes('fawrs:warehouse:shipOverride') || permissions.includes('*:*:*');
});
const storageKey = computed(() => {
  const base = cartStorageKey(user?.tenantId, user?.username || user?.displayName, warehouseId.value);
  return mallOrderId.value ? `${base}:mall:${mallOrderId.value}` : base;
});

function loadCart() {
  if (!warehouseId.value) {
    cart.value = [];
    return;
  }
  cart.value = loadWarehouseCart(storage, storageKey.value);
  requestId.value = '';
}

function persist() {
  saveWarehouseCart(storage, storageKey.value, cart.value);
}

async function loadOptions() {
  warehouses.value = await getWarehouseOptions();
  if (!warehouses.value.length) {
    warehouseId.value = 0;
    cart.value = [];
    return;
  }
  const lastId = Number(uni.getStorageSync('warehouse-last-id') || 0);
  const selected = warehouses.value.find((item) => item.id === lastId) || warehouses.value[0];
  warehouseId.value = selected.id;
  uni.setStorageSync('warehouse-last-id', selected.id);
  loadCart();
}

function onWarehouseChange(event: { detail: { value: string | number } }) {
  const index = Number(event.detail.value);
  const selected = warehouses.value[index];
  if (!selected) return;
  warehouseId.value = selected.id;
  uni.setStorageSync('warehouse-last-id', selected.id);
  content.value = '';
  loadCart();
}

async function loadMallOrder() {
  if (!mallOrderId.value) {
    mallOrder.value = null;
    return;
  }
  mallOrder.value = await getMallOrder(mallOrderId.value);
}

function onOverrideChange(event: any) {
  override.value = event.detail.value;
  if (!override.value) overrideReason.value = '';
}

async function handleContent(raw?: string) {
  const value = (raw ?? content.value).trim();
  if (!value || scanning.value || !warehouseId.value) return;
  scanning.value = true;
  try {
    const hit = await scanWarehouseCode(warehouseId.value, value);
    const uniqueValue = hit.qrcode?.uniqueValue;
    if (!uniqueValue) throw new Error('扫码结果缺少溯源码');
    const result = addWarehouseCode(cart.value, {
      uniqueValue,
      rawContent: value,
      skuId: hit.skuId,
      productName: hit.productName,
      colorName: hit.colorName,
      sizeName: hit.sizeName,
      scannedAt: new Date().toISOString()
    });
    if (result.status === 'duplicate') {
      uni.showToast({ title: '本批已扫描', icon: 'none' });
    } else {
      cart.value = result.items;
      persist();
    }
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

function removeItem(uniqueValue: string) {
  cart.value = removeWarehouseCode(cart.value, uniqueValue);
  persist();
}

function clearCart() {
  uni.showModal({
    title: '清空本批',
    content: '确认移除本批全部已扫溯源码？',
    success: (res) => {
      if (!res.confirm) return;
      cart.value = [];
      requestId.value = '';
      clearWarehouseCart(storage, storageKey.value);
    }
  });
}

function confirmSubmit() {
  if (!cart.value.length || submitting.value) return;
  if (mallOrderId.value && override.value && !overrideReason.value.trim()) {
    uni.showToast({ title: '请填写异常发货原因', icon: 'none' });
    return;
  }
  uni.showModal({
    title: '确认发货',
    content: `本次共 ${cart.value.length} 枚溯源码，确认发货并上报销售？`,
    success: (res) => {
      if (res.confirm) void doSubmit();
    }
  });
}

async function doSubmit() {
  submitting.value = true;
  if (!requestId.value) requestId.value = uuid();
  try {
    const contents = cart.value.map((item) => item.rawContent);
    if (mallOrderId.value) {
      const result = await shipMallOrder(mallOrderId.value, {
        requestId: requestId.value,
        warehouseId: warehouseId.value,
        contents,
        override: override.value,
        overrideReason: override.value ? overrideReason.value.trim() : undefined
      });
      cart.value = [];
      clearWarehouseCart(storage, storageKey.value);
      requestId.value = '';
      await loadMallOrder();
      uni.showModal({
        title: '发货成功',
        content: `${result.shipmentNo}，销售单 ${result.saleOrderId}${result.exceptionCount ? `，异常 ${result.exceptionCount} 件已审计` : ''}`,
        showCancel: false
      });
      return;
    }
    const result = await shipWarehouse({
      requestId: requestId.value,
      warehouseId: warehouseId.value,
      contents
    });
    cart.value = [];
    clearWarehouseCart(storage, storageKey.value);
    requestId.value = '';
    uni.showModal({
      title: '发货成功',
      content: `${result.orderNo}，共 ${result.totalQty ?? 0} 件`,
      showCancel: false
    });
  } catch {
    uni.showToast({ title: '提交失败，可沿用原幂等键重试', icon: 'none', duration: 2500 });
  } finally {
    submitting.value = false;
  }
}

onShow(() => {
  if (!ensurePageAccess('pages/warehouse/ship')) return;
  void loadOptions().catch(() => {});
  if (mallOrderId.value) void loadMallOrder().catch(() => {});
});

onLoad((query) => {
  mallOrderId.value = Number(query?.mallOrderId || 0);
});
</script>

<style scoped>
.page { min-height: 100vh; background: var(--f-bg); padding: 24rpx 24rpx 180rpx; box-sizing: border-box; }
.card { background: var(--f-surface); border-radius: 20rpx; padding: 28rpx; margin-bottom: 20rpx; box-shadow: 0 6rpx 24rpx rgba(31,35,41,.06); }
.field-label { font-size: 26rpx; color: var(--f-text-2); margin-bottom: 16rpx; }
.picker-value { font-size: 30rpx; color: var(--f-text); padding: 12rpx 0; }
.scan-row { display: flex; gap: 16rpx; align-items: center; }
.code-input { flex: 1; height: 80rpx; background: var(--f-bg); border-radius: 12rpx; padding: 0 20rpx; font-size: 26rpx; }
.add-btn { width: 112rpx; height: 80rpx; line-height: 80rpx; text-align: center; background: var(--f-primary); color: var(--f-primary-contrast); border-radius: 12rpx; font-size: 28rpx; }
.add-btn.disabled { opacity: .6; }
.camera-btn { margin-top: 20rpx; height: 76rpx; line-height: 76rpx; background: var(--f-primary-soft); color: var(--f-primary); font-size: 28rpx; border-radius: 12rpx; }
.tip { margin-top: 18rpx; color: var(--f-muted); font-size: 22rpx; line-height: 1.6; }
.mall-order .list-head { margin-bottom: 8rpx; }
.mall-status { color: var(--f-primary); font-size: 23rpx; font-weight: 400; }
.mall-totals { color: var(--f-text-2); font-size: 24rpx; margin-bottom: 12rpx; }
.mall-item { display: flex; justify-content: space-between; gap: 16rpx; padding: 10rpx 0; color: var(--f-text-2); font-size: 24rpx; }
.mall-item text:last-child { color: var(--f-primary); white-space: nowrap; }
.override-head { display: flex; justify-content: space-between; align-items: center; color: var(--f-warning); font-size: 26rpx; }
.reason-input { margin-top: 16rpx; height: 76rpx; background: var(--f-warning-soft); border-radius: 12rpx; padding: 0 20rpx; font-size: 25rpx; }
.list-head { display: flex; justify-content: space-between; font-size: 28rpx; font-weight: 600; margin-bottom: 12rpx; }
.clear { color: var(--f-danger); font-size: 24rpx; font-weight: 400; }
.empty, .empty-inline { color: var(--f-muted); font-size: 26rpx; text-align: center; padding: 36rpx 0; }
.code-row { display: flex; align-items: center; padding: 22rpx 0; border-bottom: 1rpx solid var(--f-line); }
.code-row:last-child { border-bottom: none; }
.code-index { width: 44rpx; color: var(--f-muted); font-size: 24rpx; }
.code-main { flex: 1; min-width: 0; }
.goods { font-size: 26rpx; color: var(--f-text); }
.code-value { margin-top: 8rpx; font-size: 22rpx; color: var(--f-muted); word-break: break-all; }
.remove { color: var(--f-danger); font-size: 24rpx; margin-left: 16rpx; }
.bottom-bar { position: fixed; left: 0; right: 0; bottom: 0; background: var(--f-surface); padding: 18rpx 24rpx calc(18rpx + env(safe-area-inset-bottom)); display: flex; align-items: center; gap: 24rpx; box-shadow: 0 -4rpx 20rpx rgba(31,35,41,.06); }
.total { font-size: 26rpx; color: var(--f-text-2); white-space: nowrap; }
.total text { color: var(--f-primary); font-size: 36rpx; font-weight: 700; }
.submit-btn { flex: 1; height: 88rpx; line-height: 88rpx; background: var(--f-primary); color: var(--f-primary-contrast); border-radius: 44rpx; font-size: 30rpx; }
.submit-btn[disabled] { opacity: .5; }
</style>
