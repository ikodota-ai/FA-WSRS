<template>
  <view class="scan-page">
    <view v-if="isMerchant" class="notice">商家账号为只读视图，不可提交报销售。</view>

    <view class="entry-card">
      <button class="scan-btn" :disabled="isMerchant" @click="startScan">📷 扫码录入</button>
      <view class="manual-row">
        <input
          v-model="manualCode"
          class="manual-input"
          placeholder="手动输入条码（H5 演示 / 扫码枪）"
          confirm-type="done"
          @confirm="addManual"
        />
        <button class="manual-btn" :disabled="isMerchant" @click="addManual">添加</button>
      </view>
    </view>

    <view v-if="items.length === 0" class="empty">扫码或输入条码开始报销售</view>

    <view v-if="salespersons.length" class="sp-card">
      <view class="sp-title">营业员（可多选）</view>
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

    <view v-for="(item, index) in items" :key="item.barcode" class="item-card">
      <view class="item-main">
        <view class="item-name">{{ item.productName }}</view>
        <view class="item-sku">{{ item.colorName }} / {{ item.sizeName }} · ¥{{ item.retailPrice }}</view>
        <view class="item-barcode">{{ item.barcode }}</view>
        <view v-if="item.uniqueValues.length" class="qrcode-badge">活码×{{ item.uniqueValues.length }}</view>
      </view>
      <view class="item-ops">
        <view v-if="!item.uniqueValues.length" class="stepper">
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
      <button class="submit-btn" :disabled="!items.length || submitting || isMerchant" :loading="submitting" @click="handleSubmit">
        {{ submitting ? '提交中…' : '提交报销售' }}
      </button>
    </view>
  </view>
</template>

<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app';
import { computed, ref } from 'vue';
import { listSalespersons } from '@/api/org';
import { scanContent, submitSale } from '@/api/sale';
import type { Salesperson } from '@/api/types';
import { getUser, isLoggedIn } from '@/store/user';
import { uuid } from '@/utils/uuid';

interface ScanItem {
  barcode: string;
  productName: string;
  colorName: string;
  sizeName: string;
  retailPrice: string;
  qty: number;
  /** 活码唯一值（一物一码；数量=qty） */
  uniqueValues: string[];
}

const items = ref<ScanItem[]>([]);
const manualCode = ref('');
const submitting = ref(false);
const isMerchant = ref(false);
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
    const plain = items.value.find((item) => item.barcode === content && item.uniqueValues.length === 0);
    if (plain) {
      plain.qty += 1;
      uni.showToast({ title: '同码已合并 +1', icon: 'none' });
      return;
    }
  }
  uni.showLoading({ title: '解析中…', mask: true });
  try {
    const info = await scanContent(content);
    const uniqueValue = info.qrcode?.uniqueValue;
    const exist = items.value.find((item) => item.barcode === info.barcode);
    if (uniqueValue) {
      // 活码命中：一物一码逐个入清单
      if (exist) {
        if (exist.uniqueValues.length === 0) {
          uni.showToast({ title: '该商品已按普通条码录入，请先删除再扫活码', icon: 'none', duration: 2500 });
          return;
        }
        if (exist.uniqueValues.includes(uniqueValue)) {
          uni.showToast({ title: '该活码已在清单中', icon: 'none' });
          return;
        }
        exist.qty += 1;
        exist.uniqueValues.push(uniqueValue);
        uni.showToast({ title: '活码已录入', icon: 'none' });
      } else {
        items.value.unshift({
          barcode: info.barcode,
          productName: info.productName,
          colorName: info.colorName,
          sizeName: info.sizeName,
          retailPrice: info.retailPrice,
          qty: 1,
          uniqueValues: [uniqueValue]
        });
      }
    } else {
      // 普通条码
      if (exist) {
        if (exist.uniqueValues.length > 0) {
          uni.showToast({ title: '该商品已绑定活码，请继续扫活码', icon: 'none', duration: 2500 });
          return;
        }
        exist.qty += 1;
        uni.showToast({ title: '同码已合并 +1', icon: 'none' });
      } else {
        items.value.unshift({
          barcode: info.barcode,
          productName: info.productName,
          colorName: info.colorName,
          sizeName: info.sizeName,
          retailPrice: info.retailPrice,
          qty: 1,
          uniqueValues: []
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
  uni.showToast({ title: 'H5 不支持调起摄像头，请手动输入条码', icon: 'none', duration: 2500 });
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
  submitting.value = true;
  const requestId = uuid();
  const salespersonIds = Object.keys(selectedSp.value)
    .filter((id) => selectedSp.value[Number(id)])
    .map((id) => Number(id));
  submitSale(
    requestId,
    'scan',
    items.value.map((item) => ({
      barcode: item.barcode,
      qty: item.qty,
      uniqueValues: item.uniqueValues.length ? item.uniqueValues : undefined
    })),
    salespersonIds.length ? salespersonIds : undefined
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

function loadSalespersons() {
  const user = getUser();
  listSalespersons()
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

onShow(() => {
  if (!isLoggedIn()) {
    uni.reLaunch({ url: '/pages/login/index' });
    return;
  }
  const user = getUser();
  isMerchant.value = user?.identity === 'merchant';
  if (!isMerchant.value) {
    loadSalespersons();
  }
});
</script>

<style scoped>
.scan-page {
  min-height: 100vh;
  background: #f5f6fa;
  padding: 24rpx 24rpx 180rpx;
  box-sizing: border-box;
}
.notice {
  background: #fdf3e7;
  color: #b96a1b;
  border-radius: 16rpx;
  padding: 20rpx 24rpx;
  font-size: 24rpx;
  margin-bottom: 20rpx;
}
.entry-card {
  background: #ffffff;
  border-radius: 20rpx;
  padding: 28rpx;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.scan-btn {
  height: 96rpx;
  line-height: 96rpx;
  background: #2b6cb0;
  color: #ffffff;
  font-size: 32rpx;
  font-weight: 600;
  border-radius: 16rpx;
}
.manual-row {
  display: flex;
  gap: 16rpx;
  margin-top: 20rpx;
}
.manual-input {
  flex: 1;
  height: 80rpx;
  background: #f7f8fa;
  border-radius: 12rpx;
  padding: 0 24rpx;
  font-size: 28rpx;
}
.manual-btn {
  width: 160rpx;
  height: 80rpx;
  line-height: 80rpx;
  background: #eef3fa;
  color: #2b6cb0;
  font-size: 28rpx;
  border-radius: 12rpx;
}
.empty {
  text-align: center;
  color: #a0a4ab;
  font-size: 26rpx;
  padding: 96rpx 0;
}
.sp-card {
  background: #ffffff;
  border-radius: 20rpx;
  padding: 24rpx 28rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.sp-title {
  font-size: 26rpx;
  color: #909399;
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
  background: #f2f3f7;
  color: #606266;
  font-size: 26rpx;
}
.sp-chip.active {
  background: #2b6cb0;
  color: #ffffff;
}
.sp-chip.locked {
  opacity: 0.85;
}
.item-card {
  margin-top: 20rpx;
  background: #ffffff;
  border-radius: 20rpx;
  padding: 28rpx;
  display: flex;
  justify-content: space-between;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.item-name {
  font-size: 30rpx;
  font-weight: 600;
  color: #1f2329;
}
.item-sku {
  margin-top: 8rpx;
  font-size: 26rpx;
  color: #606266;
}
.item-barcode {
  margin-top: 8rpx;
  font-size: 22rpx;
  color: #a0a4ab;
}
.qrcode-badge {
  display: inline-block;
  margin-top: 10rpx;
  padding: 4rpx 16rpx;
  border-radius: 999rpx;
  background: #e8f4ee;
  color: #1f8a4c;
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
  background: #f2f3f7;
  border-radius: 12rpx;
  font-size: 36rpx;
  color: #2b6cb0;
}
.step-num {
  min-width: 72rpx;
  text-align: center;
  font-size: 30rpx;
  font-weight: 600;
}
.del-btn {
  font-size: 24rpx;
  color: #e65d57;
}
.bottom-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  background: #ffffff;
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
  color: #909399;
}
.total-amount {
  font-size: 40rpx;
  font-weight: 700;
  color: #e65d57;
}
.submit-btn {
  width: 320rpx;
  height: 88rpx;
  line-height: 88rpx;
  background: #2b6cb0;
  color: #ffffff;
  font-size: 30rpx;
  font-weight: 600;
  border-radius: 44rpx;
  margin: 0;
}
.submit-btn[disabled] {
  background: #c0c4cc;
  color: #ffffff;
}
</style>
