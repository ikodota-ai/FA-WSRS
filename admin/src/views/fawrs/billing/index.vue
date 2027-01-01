<template>
  <div class="p-2">
    <el-row :gutter="12">
      <el-col :xs="24" :md="8">
        <el-card shadow="hover" class="balance-card">
          <div class="balance-label">件数余额</div>
          <div class="balance-value" :class="{ low: overview.balance <= overview.alertThreshold }">{{ overview.balance }}</div>
          <div class="balance-sub">
            单价 ¥{{ overview.pricePerItem }}/件 · 提醒阈值 {{ overview.alertThreshold }} 件
            <el-button link type="primary" size="small" @click="thresholdDialog = true">调整</el-button>
          </div>
          <el-alert v-if="overview.balance <= overview.alertThreshold" class="mt-2" type="warning" :closable="false" title="余额不足，请及时充值" />
        </el-card>
      </el-col>
      <el-col :xs="24" :md="16">
        <el-card shadow="hover">
          <template #header>
            <span>在线充值</span>
          </template>
          <el-row :gutter="12">
            <el-col v-for="pkg in packages" :key="pkg.id" :xs="12" :sm="8">
              <div class="pkg-card" @click="openRecharge(pkg)">
                <div class="pkg-name">{{ pkg.name }}</div>
                <div class="pkg-qty">
                  {{ pkg.buyQty }} 件<span v-if="pkg.giftQty"> + 送 {{ pkg.giftQty }}</span>
                </div>
                <div class="pkg-price">¥{{ pkg.price }}</div>
                <el-button type="primary" size="small" round>立即充值</el-button>
              </div>
            </el-col>
          </el-row>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="hover" class="mt-2">
      <template #header>计费流水</template>
      <el-table v-loading="flowLoading" :data="flowRows" stripe size="small">
        <el-table-column prop="createTime" label="时间" width="170" />
        <el-table-column prop="bizType" label="类型" width="130">
          <template #default="{ row }">{{ bizTypeLabel(row.bizType) }}</template>
        </el-table-column>
        <el-table-column prop="bizNo" label="单号" min-width="160" show-overflow-tooltip />
        <el-table-column prop="changeQty" label="变动" width="90">
          <template #default="{ row }">
            <span :style="{ color: row.changeQty > 0 ? '#2a9d5c' : '#e65d57' }">{{ row.changeQty > 0 ? '+' + row.changeQty : row.changeQty }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="balanceAfter" label="余额" width="90" />
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
      </el-table>
      <pagination v-model:page="flowQuery.pageNum" v-model:limit="flowQuery.pageSize" :total="flowTotal" @pagination="loadFlows" />
    </el-card>

    <el-card shadow="hover" class="mt-2">
      <template #header>充值记录</template>
      <el-table v-loading="payLoading" :data="payRows" stripe size="small">
        <el-table-column prop="createTime" label="时间" width="170" />
        <el-table-column prop="orderNo" label="支付单号" min-width="170" show-overflow-tooltip />
        <el-table-column prop="packageName" label="档位" width="110" />
        <el-table-column label="件数" width="130">
          <template #default="{ row }"
            >{{ row.buyQty }}<span v-if="row.giftQty"> + {{ row.giftQty }}赠送</span></template
          >
        </el-table-column>
        <el-table-column label="金额" width="100">
          <template #default="{ row }">¥{{ (row.amount / 100).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 'paid' ? 'success' : row.status === 'pending' ? 'warning' : 'info'" size="small">
              {{ row.status === 'paid' ? '已支付' : row.status === 'pending' ? '待支付' : '已关闭' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
      <pagination v-model:page="payQuery.pageNum" v-model:limit="payQuery.pageSize" :total="payTotal" @pagination="loadPayOrders" />
    </el-card>

    <el-dialog v-model="thresholdDialog" title="调整提醒阈值" width="420px">
      <el-form label-width="120px">
        <el-form-item :label="`阈值（${overview.thresholdMin}~${overview.thresholdMax}件）`">
          <el-input-number v-model="thresholdValue" :min="overview.thresholdMin" :max="overview.thresholdMax" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="thresholdDialog = false">取消</el-button>
        <el-button type="primary" :loading="thresholdSaving" @click="saveThreshold">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="payDialog" title="扫码充值" width="460px" @close="stopPoll">
      <div v-if="currentOrder" class="pay-dialog">
        <div class="pay-summary">
          {{ currentOrder.packageName }}：{{ currentOrder.buyQty }} 件<span v-if="currentOrder.giftQty"> + 送 {{ currentOrder.giftQty }} 件</span> ·
          应付 <b>¥{{ (currentOrder.amount / 100).toFixed(2) }}</b>
        </div>
        <div class="qr-box">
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
        <div class="pay-status">
          <template v-if="payStatus === 'paid'">
            <el-tag type="success" size="large">支付成功，件数已到账</el-tag>
          </template>
          <template v-else>
            <span>等待支付…</span>
            <el-button size="small" :loading="checkingPay" @click="refreshPayStatus()">刷新支付状态</el-button>
            <el-button v-if="mockPayEnabled" type="warning" size="small" :loading="mockPaying" @click="simulatePay">模拟支付成功</el-button>
          </template>
        </div>
      </div>
      <template #footer>
        <el-button @click="payDialog = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsBilling" lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { useRouter } from 'vue-router';
import { getCurrentSubscription } from '@/api/fawrs/subscription';
import {
  createRechargeOrder,
  getBillingFlows,
  getBillingOverview,
  getBillingPackages,
  getPayOrder,
  getPayOrders,
  mockPayNotify,
  updateThreshold
} from '@/api/fawrs/billing';

const overview = ref<any>({ balance: 0, alertThreshold: 100, thresholdMin: 50, thresholdMax: 500, pricePerItem: '0.05' });
const router = useRouter();
const packages = ref<any[]>([]);
const flowRows = ref<any[]>([]);
const flowTotal = ref(0);
const flowLoading = ref(false);
const flowQuery = ref({ pageNum: 1, pageSize: 10 });
const payRows = ref<any[]>([]);
const payTotal = ref(0);
const payLoading = ref(false);
const payQuery = ref({ pageNum: 1, pageSize: 10 });
const thresholdDialog = ref(false);
const thresholdValue = ref(100);
const thresholdSaving = ref(false);
const payDialog = ref(false);
const currentOrder = ref<any>(null);
const payStatus = ref('pending');
const mockPaying = ref(false);
const checkingPay = ref(false);
const payProvider = ref('');
const mockPayEnabled = ref(false);
const canPayOnline = computed(() => payProvider.value === 'wechat' || mockPayEnabled.value);
let pollTimer: ReturnType<typeof setInterval> | null = null;

function bizTypeLabel(type: string): string {
  const map: Record<string, string> = {
    sale: '销售扣费',
    return: '退货退回',
    recharge_online: '在线充值',
    recharge_manual: '手动充值',
    recharge_factory: '厂家代充'
  };
  return map[type] || type;
}

async function loadOverview() {
  const { data } = await getBillingOverview();
  overview.value = data;
  thresholdValue.value = data.alertThreshold;
  payProvider.value = data.payProvider || '';
  mockPayEnabled.value = data.mockPayEnabled === true;
}

async function loadPackages() {
  const { data } = await getBillingPackages();
  packages.value = data;
}

async function loadFlows() {
  flowLoading.value = true;
  try {
    const { rows, total } = await getBillingFlows(flowQuery.value);
    flowRows.value = rows;
    flowTotal.value = total;
  } finally {
    flowLoading.value = false;
  }
}

async function loadPayOrders() {
  payLoading.value = true;
  try {
    const { rows, total } = await getPayOrders(payQuery.value);
    payRows.value = rows;
    payTotal.value = total;
  } finally {
    payLoading.value = false;
  }
}

async function saveThreshold() {
  thresholdSaving.value = true;
  try {
    await updateThreshold(thresholdValue.value);
    ElMessage.success('阈值已更新');
    thresholdDialog.value = false;
    loadOverview();
  } finally {
    thresholdSaving.value = false;
  }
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
      loadOverview();
      loadFlows();
      loadPayOrders();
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

onMounted(() => {
  getCurrentSubscription().then(({ data }) => {
    if (data?.billingMode && data.billingMode !== 'ITEM') {
      router.replace('/fawrs/subscription');
      return;
    }
    loadOverview();
    loadPackages();
    loadFlows();
    loadPayOrders();
  });
});

onBeforeUnmount(stopPoll);
</script>

<style scoped>
.balance-card {
  text-align: center;
}
.balance-label {
  color: #909399;
  font-size: 14px;
}
.balance-value {
  font-size: 52px;
  font-weight: 700;
  color: #2b6cb0;
  margin: 8px 0;
}
.balance-value.low {
  color: #e65d57;
}
.balance-sub {
  color: #606266;
  font-size: 13px;
}
.factory-tip {
  color: #909399;
  font-size: 13px;
}
.factory-block {
  color: #909399;
  padding: 20px 0;
  text-align: center;
}
.pkg-card {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 16px;
  text-align: center;
  cursor: pointer;
  transition: all 0.2s;
  margin-bottom: 12px;
}
.pkg-card:hover {
  border-color: #2b6cb0;
  box-shadow: 0 2px 12px rgba(43, 108, 176, 0.15);
}
.pkg-name {
  font-weight: 600;
}
.pkg-qty {
  color: #606266;
  font-size: 13px;
  margin: 8px 0;
}
.pkg-price {
  color: #e65d57;
  font-size: 22px;
  font-weight: 700;
  margin-bottom: 10px;
}
.pay-dialog {
  text-align: center;
}
.pay-summary {
  font-size: 15px;
  margin-bottom: 16px;
}
.qr-box {
  background: #f7f8fa;
  border-radius: 8px;
  padding: 20px;
  margin-bottom: 16px;
}
.qr-mock {
  font-family: monospace;
  word-break: break-all;
  color: #2b6cb0;
  margin-bottom: 8px;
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
.pay-status {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
}
</style>
