<template>
  <div class="h5-page">
    <div class="h5-header">
      <div class="h5-title">续费充值</div>
      <div class="h5-sub">按件计费 · 即充即到</div>
    </div>

    <div class="balance-card">
      <div class="b-label">件数余额</div>
      <div class="b-value" :class="{ low: overview.balance <= overview.alertThreshold }">{{ overview.balance }}</div>
      <div v-if="overview.balance <= overview.alertThreshold" class="b-warn">余额不足，请及时充值</div>
    </div>

    <template>
      <div class="section-title">选择档位</div>
      <div class="pkg-list">
        <div v-for="pkg in packages" :key="pkg.id" class="pkg-item" @click="openRecharge(pkg)">
          <div class="pkg-main">
            <div class="pkg-name">{{ pkg.name }}</div>
            <div class="pkg-qty">
              {{ pkg.buyQty }} 件<span v-if="pkg.giftQty" class="pkg-gift">送 {{ pkg.giftQty }} 件</span>
            </div>
          </div>
          <div class="pkg-right">
            <div class="pkg-price">¥{{ pkg.price }}</div>
            <div class="pkg-btn">充值</div>
          </div>
        </div>
      </div>
    </template>

    <div class="section-title">充值记录</div>
    <div class="record-list">
      <div v-for="order in payRows" :key="order.orderNo" class="record-item">
        <div class="r-main">
          <div class="r-name">
            {{ order.packageName }}（{{ order.buyQty }}<span v-if="order.giftQty">+{{ order.giftQty }}</span> 件）
          </div>
          <div class="r-time">{{ order.createTime }}</div>
        </div>
        <div class="r-right">
          <div class="r-amount">¥{{ (order.amount / 100).toFixed(2) }}</div>
          <div class="r-status" :class="order.status">
            {{ order.status === 'paid' ? '已支付' : order.status === 'pending' ? '待支付' : '已关闭' }}
          </div>
        </div>
      </div>
      <div v-if="!payRows.length" class="empty">暂无充值记录</div>
    </div>

    <div v-if="payDialog" class="mask" @click="closePay">
      <div class="pay-sheet" @click.stop>
        <div class="sheet-title">扫码支付</div>
        <div class="sheet-summary" v-if="currentOrder">
          {{ currentOrder.packageName }}：{{ currentOrder.buyQty }} 件<span v-if="currentOrder.giftQty"> + 送 {{ currentOrder.giftQty }} 件</span>
        </div>
        <div class="sheet-amount" v-if="currentOrder">¥{{ (currentOrder.amount / 100).toFixed(2) }}</div>
        <div class="sheet-qr" v-if="currentOrder">
          <img v-if="currentOrder.qrDataUrl" :src="currentOrder.qrDataUrl" class="pay-qr-image" alt="微信支付二维码" />
          <div v-else class="qr-mock">{{ currentOrder.codeUrl }}</div>
          <div class="qr-tip">
            {{
              payProvider === 'wechat'
                ? '请使用微信扫一扫完成支付，支付成功后自动到账'
                : mockPayEnabled
                  ? '开发期 Mock 支付凭证，仅用于本地或专项联调'
                  : '在线支付通道未启用，请联系平台管理员'
            }}
          </div>
        </div>
        <div v-if="payStatus === 'paid'" class="sheet-paid">✅ 支付成功，件数已到账</div>
        <button v-if="payStatus !== 'paid' && mockPayEnabled" class="sheet-mock-btn" :disabled="mockPaying" @click="simulatePay">
          {{ mockPaying ? '支付中…' : '模拟支付成功' }}
        </button>
        <button v-if="payStatus !== 'paid'" class="sheet-refresh-btn" :disabled="checkingPay" @click="refreshPayStatus()">
          {{ checkingPay ? '查询中…' : '我已支付，刷新状态' }}
        </button>
        <button class="sheet-close" @click="closePay">关闭</button>
      </div>
    </div>
  </div>
</template>

<script setup name="FawrsRechargeH5" lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { createRechargeOrder, getBillingOverview, getBillingPackages, getPayOrder, getPayOrders, mockPayNotify } from '@/api/fawrs/billing';

const overview = ref<any>({ balance: 0, alertThreshold: 100 });
const packages = ref<any[]>([]);
const payRows = ref<any[]>([]);
const payDialog = ref(false);
const currentOrder = ref<any>(null);
const payStatus = ref('pending');
const mockPaying = ref(false);
const checkingPay = ref(false);
const payProvider = ref('');
const mockPayEnabled = ref(false);
const canPayOnline = computed(() => payProvider.value === 'wechat' || mockPayEnabled.value);
let pollTimer: ReturnType<typeof setInterval> | null = null;

async function loadAll() {
  const [{ data: ov }, { data: pkgs }, { rows }] = await Promise.all([
    getBillingOverview(),
    getBillingPackages(),
    getPayOrders({ pageNum: 1, pageSize: 20 })
  ]);
  overview.value = ov;
  payProvider.value = ov.payProvider || '';
  mockPayEnabled.value = ov.mockPayEnabled === true;
  packages.value = pkgs;
  payRows.value = rows;
}

async function openRecharge(pkg: any) {
  if (payProvider.value && !canPayOnline.value) {
    ElMessage.warning('在线充值尚未开通，请联系平台管理员');
    return;
  }
  const { data } = await createRechargeOrder(pkg.id);
  currentOrder.value = data;
  payStatus.value = 'pending';
  payDialog.value = true;
  startPoll(data.orderNo);
}

function startPoll(orderNo: string) {
  stopPoll();
  pollTimer = setInterval(() => refreshPayStatus(true), 3000);
}

function stopPoll() {
  if (pollTimer) {
    clearInterval(pollTimer);
    pollTimer = null;
  }
}

function closePay() {
  stopPoll();
  payDialog.value = false;
}

async function simulatePay() {
  if (!currentOrder.value) return;
  mockPaying.value = true;
  try {
    await mockPayNotify(currentOrder.value.orderNo);
    await refreshPayStatus(true);
  } finally {
    mockPaying.value = false;
  }
}

async function refreshPayStatus(silent = false) {
  if (!currentOrder.value || checkingPay.value) return;
  checkingPay.value = true;
  try {
    const { data } = await getPayOrder(currentOrder.value.orderNo);
    if (data.status === 'paid') {
      payStatus.value = 'paid';
      stopPoll();
      loadAll();
    } else if (!silent) {
      ElMessage.info('暂未收到支付结果，请完成支付后稍后再刷新');
    }
  } catch (e) {
    if (!silent) {
      ElMessage.error('支付状态查询失败，请稍后重试');
    }
  } finally {
    checkingPay.value = false;
  }
}

onMounted(loadAll);
onBeforeUnmount(stopPoll);
</script>

<style scoped>
.h5-page {
  min-height: 100vh;
  background: #f5f6fa;
  padding-bottom: 40px;
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
}
.h5-header {
  background: linear-gradient(135deg, #2b6cb0, #4a90d9);
  color: #fff;
  padding: 32px 20px 60px;
}
.h5-title {
  font-size: 22px;
  font-weight: 700;
}
.h5-sub {
  margin-top: 4px;
  font-size: 13px;
  opacity: 0.85;
}
.balance-card {
  margin: -40px 16px 16px;
  background: #fff;
  border-radius: 12px;
  padding: 20px;
  text-align: center;
  box-shadow: 0 4px 16px rgba(31, 35, 41, 0.08);
}
.b-label {
  color: #909399;
  font-size: 13px;
}
.b-value {
  font-size: 44px;
  font-weight: 700;
  color: #2b6cb0;
}
.b-value.low {
  color: #e65d57;
}
.b-warn {
  color: #b96a1b;
  font-size: 12px;
  margin-top: 6px;
}
.b-factory {
  color: #909399;
  font-size: 13px;
  margin-top: 6px;
}
.section-title {
  font-size: 15px;
  font-weight: 600;
  color: #1f2329;
  padding: 8px 16px;
}
.pkg-list {
  padding: 0 16px;
}
.pkg-item {
  background: #fff;
  border-radius: 12px;
  padding: 16px;
  margin-bottom: 10px;
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.pkg-name {
  font-weight: 600;
}
.pkg-qty {
  color: #606266;
  font-size: 13px;
  margin-top: 4px;
}
.pkg-gift {
  color: #e65d57;
  margin-left: 6px;
}
.pkg-right {
  text-align: right;
}
.pkg-price {
  color: #e65d57;
  font-size: 20px;
  font-weight: 700;
}
.pkg-btn {
  margin-top: 6px;
  display: inline-block;
  background: #2b6cb0;
  color: #fff;
  font-size: 12px;
  padding: 4px 16px;
  border-radius: 999px;
}
.record-list {
  padding: 0 16px;
}
.record-item {
  background: #fff;
  border-radius: 12px;
  padding: 14px 16px;
  margin-bottom: 8px;
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.r-name {
  font-size: 14px;
  color: #1f2329;
}
.r-time {
  font-size: 12px;
  color: #a0a4ab;
  margin-top: 4px;
}
.r-right {
  text-align: right;
}
.r-amount {
  font-weight: 600;
  color: #1f2329;
}
.r-status {
  font-size: 12px;
  margin-top: 4px;
  color: #b96a1b;
}
.r-status.paid {
  color: #2a9d5c;
}
.r-status.closed {
  color: #a0a4ab;
}
.empty {
  text-align: center;
  color: #a0a4ab;
  padding: 30px 0;
  font-size: 13px;
}
.mask {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.5);
  display: flex;
  align-items: flex-end;
  z-index: 99;
}
.pay-sheet {
  width: 100%;
  background: #fff;
  border-radius: 16px 16px 0 0;
  padding: 24px 20px 32px;
  text-align: center;
}
.sheet-title {
  font-size: 17px;
  font-weight: 600;
}
.sheet-summary {
  margin-top: 12px;
  color: #606266;
  font-size: 14px;
}
.sheet-amount {
  font-size: 32px;
  font-weight: 700;
  color: #e65d57;
  margin: 8px 0 16px;
}
.sheet-qr {
  background: #f7f8fa;
  border-radius: 10px;
  padding: 16px;
  margin-bottom: 16px;
}
.qr-mock {
  font-family: monospace;
  font-size: 12px;
  word-break: break-all;
  color: #2b6cb0;
  margin-bottom: 6px;
}
.pay-qr-image {
  display: block;
  width: 240px;
  height: 240px;
  max-width: 100%;
  margin: 0 auto 10px;
}
.qr-tip {
  color: #909399;
  font-size: 12px;
}
.sheet-paid {
  color: #2a9d5c;
  font-weight: 600;
  margin-bottom: 16px;
}
.sheet-mock-btn {
  width: 100%;
  height: 44px;
  background: #ffa940;
  color: #fff;
  border: none;
  border-radius: 10px;
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 10px;
}
.sheet-refresh-btn {
  width: 100%;
  height: 44px;
  background: #2b6cb0;
  color: #fff;
  border: none;
  border-radius: 10px;
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 10px;
}
.sheet-refresh-btn:disabled {
  opacity: 0.65;
}
.sheet-close {
  width: 100%;
  height: 44px;
  background: #f2f3f7;
  color: #606266;
  border: none;
  border-radius: 10px;
  font-size: 15px;
}
</style>
