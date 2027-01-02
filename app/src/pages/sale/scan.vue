<template>
  <view class="scan-page" :style="rootStyle">
    <view v-if="isMerchant" class="notice">商家可选择名下门店代报销售；请确认本次领奖归属员工。</view>

    <view class="entry-card">
      <button class="scan-btn" @click="startScan">📷 扫溯源码报销售</button>
      <view class="manual-toggle" @click="showManual = !showManual">
        {{ showManual ? '收起无码补报' : '无码补报（手动输入厂家条码）' }}
      </view>
      <view v-if="showManual" class="manual-row">
        <input
          v-model="manualCode"
          class="manual-input"
          placeholder="手动输入条码（H5 演示 / 扫码枪）"
          confirm-type="done"
          @confirm="addManual"
        />
        <button class="manual-btn" @click="addManual">添加</button>
      </view>
    </view>

    <ClaimOwnerPicker
      :identity="identity"
      :stores="stores"
      :staff="salespersons"
      :store-id="ownerStoreId"
      :claim-salesperson-id="claimSalespersonId"
      @update:store-id="handleStoreChange"
      @update:claim-salesperson-id="claimSalespersonId = $event"
    />

    <view v-if="items.length === 0" class="empty">扫描商品溯源码开始报销售</view>

    <view v-if="salespersons.length" class="sp-card">
      <view class="sp-title">业绩营业员（可多选，与领奖归属独立）</view>
      <view class="sp-chips">
        <view
          v-for="sp in salespersons"
          :key="sp.id"
          class="sp-chip"
          :class="{ active: selectedSp[sp.id], locked: lockedSpId === sp.id }"
          @click="toggleSalesperson(sp.id)"
        >
          {{ sp.name }}{{ lockedSpId === sp.id ? '（本人）' : '' }}
        </view>
      </view>
    </view>

    <view v-for="(item, index) in items" :key="item.skuId || item.barcode" class="item-card">
      <view class="item-main">
        <view class="item-name">{{ item.productName }}</view>
        <view class="item-sku">{{ item.colorName }} / {{ item.sizeName }} · ¥{{ item.retailPrice }}</view>
        <view class="item-barcode">{{ item.barcode }}</view>
        <view v-if="item.traceCodes.length" class="qrcode-badge">溯源码×{{ item.traceCodes.length }}</view>
      </view>
      <view class="item-ops">
        <view v-if="!item.traceCodes.length" class="stepper">
          <view class="step-btn" @click="changeQty(index, -1)">−</view>
          <view class="step-num">{{ item.qty }}</view>
          <view class="step-btn" @click="changeQty(index, 1)">＋</view>
        </view>
        <view v-else class="step-num">{{ item.qty }} 件</view>
        <view class="del-btn" @click="removeItem(index)">删除</view>
      </view>
    </view>

    <view class="bottom-bar">
      <view class="total">
        <text class="total-qty">共 {{ totalQty }} 件</text>
        <text class="total-amount">¥{{ totalAmount }}</text>
      </view>
      <button class="submit-btn" :disabled="!items.length || submitting" :loading="submitting" @click="handleSubmit">
        {{ submitting ? '提交中…' : '提交报销售' }}
      </button>
    </view>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';
import { onShow } from '@dcloudio/uni-app';
import { computed, ref } from 'vue';
import { listSalespersons } from '@/api/org';
import { scanContent, submitSale } from '@/api/sale';
import { listMyStores } from '@/api/store';
import type { Salesperson, StoreIdentity, StoreOption } from '@/api/types';
import ClaimOwnerPicker from '@/components/ClaimOwnerPicker.vue';
import { getUser } from '@/store/user';
import { ensurePageAccess } from '@/access/routeGuard';
import { uuid } from '@/utils/uuid';

interface ScanItem {
  skuId?: number;
  barcode: string;
  productName: string;
  colorName: string;
  sizeName: string;
  retailPrice: string;
  qty: number;
  /** 溯源码（一物一码；数量=qty） */
  traceCodes: string[];
}

const { rootStyle } = useTheme();

const items = ref<ScanItem[]>([]);
const manualCode = ref('');
const showManual = ref(false);
const submitting = ref(false);
const isMerchant = ref(false);
const identity = ref<StoreIdentity>();
const stores = ref<StoreOption[]>([]);
const ownerStoreId = ref<number>();
const claimSalespersonId = ref<number>();
const salespersons = ref<Salesperson[]>([]);
const selectedSp = ref<Record<number, boolean>>({});
const lockedSpId = ref(0);

const totalQty = computed(() => items.value.reduce((sum, item) => sum + item.qty, 0));
const totalAmount = computed(() =>
  items.value
    .reduce((sum, item) => sum + Number(item.retailPrice || 0) * item.qty, 0)
    .toFixed(2)
);

/** 活码 URL 粗判（含 c/s 参数；精确校验在服务端） */
function looksLikeQrcodeUrl(raw: string): boolean {
  return raw.includes('?c=') || (raw.includes('c=') && raw.includes('&s='));
}

async function addBarcode(rawContent: string) {
  const content = (rawContent || '').trim();
  if (!content) return;
  // 普通条码快速路径：同码本地合并免请求
  if (!looksLikeQrcodeUrl(content)) {
    const plain = items.value.find((item) => item.barcode === content && item.traceCodes.length === 0);
    if (plain) {
      plain.qty += 1;
      uni.showToast({ title: '同码已合并 +1', icon: 'none' });
      return;
    }
  }
  uni.showLoading({ title: '解析中…', mask: true });
  try {
    const info = await scanContent(content);
    const traceCode = info.qrcode?.traceCode || info.qrcode?.uniqueValue;
    const exist = items.value.find((item) =>
      info.skuId ? item.skuId === info.skuId : item.barcode === info.barcode
    );
    if (traceCode) {
      // 溯源码命中：一物一码逐个入清单
      if (exist) {
        if (exist.traceCodes.length === 0) {
          uni.showToast({ title: '该商品已按无码数量录入，请先删除再扫溯源码', icon: 'none', duration: 2500 });
          return;
        }
        if (exist.traceCodes.includes(traceCode)) {
          uni.showToast({ title: '该溯源码已在清单中', icon: 'none' });
          return;
        }
        exist.qty += 1;
        exist.traceCodes.push(traceCode);
        uni.showToast({ title: '溯源码已录入', icon: 'none' });
      } else {
        items.value.unshift({
          skuId: info.skuId,
          barcode: info.barcode,
          productName: info.productName,
          colorName: info.colorName,
          sizeName: info.sizeName,
          retailPrice: info.retailPrice,
          qty: 1,
          traceCodes: [traceCode]
        });
      }
    } else {
      // 无码补报：按厂家条码录入数量
      if (exist) {
        if (exist.traceCodes.length > 0) {
          uni.showToast({ title: '该商品已绑定溯源码，请继续扫溯源码', icon: 'none', duration: 2500 });
          return;
        }
        exist.qty += 1;
        uni.showToast({ title: '同码已合并 +1', icon: 'none' });
      } else {
        items.value.unshift({
          skuId: info.skuId,
          barcode: info.barcode,
          productName: info.productName,
          colorName: info.colorName,
          sizeName: info.sizeName,
          retailPrice: info.retailPrice,
          qty: 1,
          traceCodes: []
        });
      }
    }
  } catch (e) {
    // request 层已提示（如：条码未建档 / 谨防假冒 / 已上报）
  } finally {
    uni.hideLoading();
  }
}

function startScan() {
  // #ifdef H5
  uni.showToast({ title: 'H5 请使用无码补报粘贴溯源链接或厂家条码', icon: 'none', duration: 2500 });
  return;
  // #endif
  // #ifndef H5
  uni.scanCode({
    success: (res) => addBarcode(res.result),
    fail: () => uni.showToast({ title: '扫码取消或失败', icon: 'none' })
  });
  // #endif
}

function addManual() {
  const code = manualCode.value;
  manualCode.value = '';
  addBarcode(code);
}

function changeQty(index: number, delta: number) {
  const item = items.value[index];
  item.qty += delta;
  if (item.qty <= 0) {
    items.value.splice(index, 1);
  }
}

function removeItem(index: number) {
  items.value.splice(index, 1);
}

function handleSubmit() {
  if (!items.value.length || submitting.value) return;
  if (isMerchant.value && !ownerStoreId.value) {
    uni.showToast({ title: '请先选择报销售门店', icon: 'none' });
    return;
  }
  submitting.value = true;
  const requestId = uuid();
  const salespersonIds = Object.keys(selectedSp.value)
    .filter((id) => selectedSp.value[Number(id)])
    .map((id) => Number(id));
  submitSale(
    requestId,
    'scan',
    items.value.map((item) => ({
      skuId: item.skuId,
      barcode: item.barcode,
      qty: item.qty,
      traceCodes: item.traceCodes.length ? item.traceCodes : undefined,
      uniqueValues: item.traceCodes.length ? item.traceCodes : undefined
    })),
    {
      salespersonIds: salespersonIds.length ? salespersonIds : undefined,
      storeId: isMerchant.value ? ownerStoreId.value : undefined,
      claimSalespersonId: claimSalespersonId.value
    }
  )
    .then((result) => {
      uni.showToast({ title: '报销售成功', icon: 'success' });
      items.value = [];
      setTimeout(() => {
        uni.redirectTo({ url: '/pages/sale/detail?id=' + result.orderId });
      }, 500);
    })
    .catch(() => {})
    .finally(() => (submitting.value = false));
}

function toggleSalesperson(id: number) {
  if (lockedSpId.value === id) return;
  if (selectedSp.value[id]) {
    delete selectedSp.value[id];
  } else {
    selectedSp.value[id] = true;
  }
}

function loadSalespersons(storeId?: number) {
  const user = getUser();
  const effectiveStoreId = storeId || ownerStoreId.value;
  if (isMerchant.value && !effectiveStoreId) return;
  listSalespersons(effectiveStoreId)
    .then((list) => {
      salespersons.value = list || [];
      const next: Record<number, boolean> = {};
      if (user?.identity === 'staff') {
        const self = salespersons.value.find((sp) => sp.id === user.salespersonId);
        if (self) {
          next[self.id] = true;
          lockedSpId.value = self.id;
        }
      } else {
        const def = salespersons.value.find((sp) => sp.isDefault === '1');
        if (def) {
          next[def.id] = true;
        }
      }
      selectedSp.value = next;
    })
    .catch(() => {});
}

function handleStoreChange(storeId: number | undefined) {
  ownerStoreId.value = storeId;
  claimSalespersonId.value = undefined;
  selectedSp.value = {};
  lockedSpId.value = 0;
  salespersons.value = [];
  if (storeId) loadSalespersons(storeId);
}

onShow(() => {
  if (!ensurePageAccess('pages/sale/scan')) return;
  const user = getUser();
  identity.value = user?.identity;
  isMerchant.value = user?.identity === 'merchant';
  ownerStoreId.value = user?.storeId;
  if (isMerchant.value) {
    listMyStores().then((list) => (stores.value = list || [])).catch(() => {});
  } else {
    loadSalespersons();
  }
});
</script>

<style scoped>
.scan-page {
  min-height: 100vh;
  background: var(--f-bg);
  padding: 24rpx 24rpx 180rpx;
  box-sizing: border-box;
}
.notice {
  background: var(--f-warning-soft);
  color: var(--f-warning);
  border-radius: 16rpx;
  padding: 20rpx 24rpx;
  font-size: 24rpx;
  margin-bottom: 20rpx;
}
.entry-card {
  background: var(--f-surface);
  border-radius: 20rpx;
  padding: 28rpx;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.scan-btn {
  height: 96rpx;
  line-height: 96rpx;
  background: var(--f-primary);
  color: var(--f-primary-contrast);
  font-size: 32rpx;
  font-weight: 600;
  border-radius: 16rpx;
}
.manual-row {
  display: flex;
  gap: 16rpx;
  margin-top: 20rpx;
}
.manual-toggle {
  margin-top: 20rpx;
  color: var(--f-text-2);
  font-size: 24rpx;
  text-align: center;
}
.manual-input {
  flex: 1;
  height: 80rpx;
  background: var(--f-bg);
  border-radius: 12rpx;
  padding: 0 24rpx;
  font-size: 28rpx;
}
.manual-btn {
  width: 160rpx;
  height: 80rpx;
  line-height: 80rpx;
  background: var(--f-primary-soft);
  color: var(--f-primary);
  font-size: 28rpx;
  border-radius: 12rpx;
}
.empty {
  text-align: center;
  color: var(--f-muted);
  font-size: 26rpx;
  padding: 96rpx 0;
}
.sp-card {
  background: var(--f-surface);
  border-radius: 20rpx;
  padding: 24rpx 28rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.sp-title {
  font-size: 26rpx;
  color: var(--f-muted);
  margin-bottom: 16rpx;
}
.sp-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
}
.sp-chip {
  padding: 12rpx 28rpx;
  border-radius: 999rpx;
  background: var(--f-line);
  color: var(--f-text-2);
  font-size: 26rpx;
}
.sp-chip.active {
  background: var(--f-primary);
  color: var(--f-primary-contrast);
}
.sp-chip.locked {
  opacity: 0.85;
}
.item-card {
  margin-top: 20rpx;
  background: var(--f-surface);
  border-radius: 20rpx;
  padding: 28rpx;
  display: flex;
  justify-content: space-between;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.item-name {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--f-text);
}
.item-sku {
  margin-top: 8rpx;
  font-size: 26rpx;
  color: var(--f-text-2);
}
.item-barcode {
  margin-top: 8rpx;
  font-size: 22rpx;
  color: var(--f-muted);
}
.qrcode-badge {
  display: inline-block;
  margin-top: 10rpx;
  padding: 4rpx 16rpx;
  border-radius: 999rpx;
  background: var(--f-success-soft);
  color: var(--f-success);
  font-size: 20rpx;
}
.item-ops {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  justify-content: space-between;
}
.stepper {
  display: flex;
  align-items: center;
}
.step-btn {
  width: 56rpx;
  height: 56rpx;
  line-height: 52rpx;
  text-align: center;
  background: var(--f-line);
  border-radius: 12rpx;
  font-size: 36rpx;
  color: var(--f-primary);
}
.step-num {
  min-width: 72rpx;
  text-align: center;
  font-size: 30rpx;
  font-weight: 600;
}
.del-btn {
  font-size: 24rpx;
  color: var(--f-danger);
}
.bottom-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  background: var(--f-surface);
  padding: 20rpx 24rpx calc(20rpx + env(safe-area-inset-bottom));
  display: flex;
  align-items: center;
  justify-content: space-between;
  box-shadow: 0 -4rpx 16rpx rgba(31, 35, 41, 0.08);
}
.total {
  display: flex;
  flex-direction: column;
}
.total-qty {
  font-size: 24rpx;
  color: var(--f-muted);
}
.total-amount {
  font-size: 40rpx;
  font-weight: 700;
  color: var(--f-danger);
}
.submit-btn {
  width: 320rpx;
  height: 88rpx;
  line-height: 88rpx;
  background: var(--f-primary);
  color: var(--f-primary-contrast);
  font-size: 30rpx;
  font-weight: 600;
  border-radius: 44rpx;
  margin: 0;
}
.submit-btn[disabled] {
  background: var(--f-muted);
  color: var(--f-primary-contrast);
}
</style>
