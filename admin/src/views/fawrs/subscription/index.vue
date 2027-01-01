<template>
  <div class="subscription-page p-4">
    <el-card shadow="never" class="mb-4">
      <div class="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h2 class="m-0 text-xl font-semibold">{{ subscription.companyName || '企业服务' }}</h2>
          <div class="mt-2 text-sm text-gray-500">
            企业编号：{{ subscription.tenantId || '-' }}　计费方式：{{ billingModeLabel(subscription.billingMode) }}
          </div>
        </div>
        <el-tag :type="copy.type" size="large">{{ copy.title }}</el-tag>
      </div>
      <el-alert class="mt-4" :type="copy.type" :closable="false" show-icon :title="copy.message" />
      <el-descriptions class="mt-4" :column="3" border size="small">
        <el-descriptions-item label="服务到期时间">{{ formatDate(subscription.expireTime) || '长期有效' }}</el-descriptions-item>
        <el-descriptions-item label="试用截止">{{ formatDate(subscription.trialEndTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="账号状态">{{ subscription.status === '1' ? '已停用' : '正常' }}</el-descriptions-item>
      </el-descriptions>
      <div v-if="subscription.billingMode === 'ITEM' && !copy.renewalOnly" class="mt-4">
        <el-button type="primary" @click="router.push('/fawrs/billing')">前往按件充值</el-button>
      </div>
      <el-alert
        v-if="copy.renewalOnly && subscription.billingMode !== 'PERIOD'"
        class="mt-4"
        type="warning"
        :closable="false"
        title="当前计费方式需由平台办理服务续期；请联系平台延长服务到期时间。"
      />
    </el-card>

    <el-card v-if="subscription.billingMode === 'PERIOD'" shadow="never" class="mb-4">
      <template #header>
        <div class="flex items-center justify-between">
          <span class="font-semibold">在线续费</span>
          <span class="text-xs text-gray-500">微信 Native 扫码支付；支付成功后自动延长服务期。</span>
        </div>
      </template>
      <el-empty v-if="!plans.length" description="暂未配置在线续费套餐，请联系平台" :image-size="70" />
      <div v-else class="plan-grid">
        <div v-for="plan in plans" :key="plan.id" class="plan-card">
          <div class="text-base font-semibold">{{ plan.name }}</div>
          <div class="my-3"><span class="text-3xl font-bold text-red-500">¥{{ Number(plan.price).toFixed(2) }}</span></div>
          <div class="mb-4 text-sm text-gray-500">服务时长 {{ plan.months }} 个月</div>
          <el-button type="primary" plain :loading="payingPlanId === plan.id" @click="startPay(plan)">微信扫码续费</el-button>
        </div>
      </div>
      <el-alert
        v-if="subscription.disabledReason === 'MANUAL'"
        class="mt-3"
        type="warning"
        :closable="false"
        title="人工停用企业即使支付成功也不会自动恢复，请支付后联系平台处理。"
      />
    </el-card>

    <el-card shadow="never">
      <template #header><span class="font-semibold">续费记录</span></template>
      <el-table v-loading="loadingRecords" :data="records" border size="small">
        <el-table-column prop="createTime" label="时间" width="170">
          <template #default="{ row }">{{ formatDate(row.createTime) }}</template>
        </el-table-column>
        <el-table-column prop="changeType" label="类型" width="110">
          <template #default="{ row }">{{ typeLabel(row.changeType) }}</template>
        </el-table-column>
        <el-table-column prop="months" label="月数" width="80" />
        <el-table-column label="续费前" width="170">
          <template #default="{ row }">{{ formatDate(row.previousExpireTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="续费后" width="170">
          <template #default="{ row }">{{ formatDate(row.newExpireTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="金额" width="100">
          <template #default="{ row }">¥{{ ((row.amountFen || 0) / 100).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="180" show-overflow-tooltip />
      </el-table>
    </el-card>

    <el-dialog v-model="payVisible" title="微信扫码支付" width="420px" :close-on-click-modal="false">
      <div v-if="order" class="text-center">
        <div class="mb-2 text-sm text-gray-500">{{ order.packageName }} · ¥{{ ((order.amount || 0) / 100).toFixed(2) }}</div>
        <img v-if="order.qrDataUrl" :src="order.qrDataUrl" class="mx-auto h-60 w-60" alt="续费支付二维码" />
        <div v-else class="break-all rounded bg-gray-50 p-4 text-xs">{{ order.codeUrl }}</div>
        <div class="mt-4">
          <el-tag v-if="payStatus === 'paid'" type="success">支付成功，服务期已更新</el-tag>
          <template v-else>
            <span class="mr-3 text-sm text-gray-500">等待微信支付结果…</span>
            <el-button size="small" :loading="checking" @click="refreshOrder(false)">刷新状态</el-button>
            <el-button v-if="payConfig.mockPayEnabled" type="warning" size="small" :loading="mockPaying" @click="simulatePay">
              模拟支付成功
            </el-button>
          </template>
        </div>
      </div>
      <template #footer><el-button @click="payVisible = false">关闭</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsSubscription" lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import {
  createServiceOrder,
  getCurrentSubscription,
  getSubscriptionPayConfig,
  getMyRenewalRecords,
  getServiceOrder,
  getServicePlans
} from '@/api/fawrs/subscription';
import { mockPayNotify } from '@/api/fawrs/billing';
import {
  billingModeLabel,
  getSubscriptionViewState,
  subscriptionCopy
} from './subscriptionUtils';

const router = useRouter();
const subscription = ref<any>({});
const plans = ref<any[]>([]);
const records = ref<any[]>([]);
const loadingRecords = ref(false);
const payingPlanId = ref<string | number>('');
const payVisible = ref(false);
const order = ref<any>(null);
const payStatus = ref('pending');
const checking = ref(false);
const mockPaying = ref(false);
const payConfig = ref<any>({ provider: '', mockPayEnabled: false, graceDays: 7 });
const graceDays = ref(7);
let pollTimer: ReturnType<typeof setInterval> | null = null;

const state = computed(() => getSubscriptionViewState(subscription.value, Date.now(), graceDays.value));
const copy = computed(() => subscriptionCopy(state.value));

const typeLabels: Record<string, string> = {
  TRIAL: '试用',
  OFFLINE: '线下开通',
  WECHAT: '在线支付',
  ADMIN_ADJUST: '人工调整'
};

function typeLabel(type: string) {
  return typeLabels[type] || type;
}

function formatDate(value?: string) {
  return value ? String(value).replace('T', ' ').slice(0, 19) : '';
}

async function loadCurrent() {
  const { data } = await getCurrentSubscription();
  subscription.value = data || {};
}

async function loadRecords() {
  loadingRecords.value = true;
  try {
    const { data } = await getMyRenewalRecords();
    records.value = data || [];
  } finally {
    loadingRecords.value = false;
  }
}

async function startPay(plan: any) {
  payingPlanId.value = plan.id;
  try {
    const { data } = await createServiceOrder(plan.id);
    order.value = data;
    payStatus.value = 'pending';
    payVisible.value = true;
    startPolling(data.orderNo);
  } finally {
    payingPlanId.value = '';
  }
}

function startPolling(orderNo: string) {
  stopPolling();
  pollTimer = setInterval(() => refreshOrder(true, orderNo), 3000);
}

function stopPolling() {
  if (pollTimer) clearInterval(pollTimer);
  pollTimer = null;
}

async function refreshOrder(silent = false, orderNo = order.value?.orderNo) {
  if (!orderNo || checking.value) return;
  checking.value = true;
  try {
    const { data } = await getServiceOrder(orderNo);
    if (data.status === 'paid') {
      payStatus.value = 'paid';
      stopPolling();
      ElMessage.success('续费成功');
      await Promise.all([loadCurrent(), loadRecords()]);
      window.setTimeout(() => window.location.reload(), 800);
    } else if (!silent) {
      ElMessage.info('暂未收到支付结果，请稍后再试');
    }
  } finally {
    checking.value = false;
  }
}

async function simulatePay() {
  if (!order.value?.orderNo) return;
  mockPaying.value = true;
  try {
    await mockPayNotify(order.value.orderNo);
    await refreshOrder(true);
  } finally {
    mockPaying.value = false;
  }
}

onMounted(async () => {
  await loadCurrent();
  const [planResult, payResult] = await Promise.allSettled([
    getServicePlans(),
    getSubscriptionPayConfig(),
    loadRecords()
  ]);
  if (planResult.status === 'fulfilled') plans.value = planResult.value.data || [];
  if (payResult.status === 'fulfilled') {
    payConfig.value = payResult.value.data || {};
    const configuredDays = Number(payConfig.value.graceDays);
    if (Number.isFinite(configuredDays)) graceDays.value = configuredDays;
  }
});

onBeforeUnmount(stopPolling);
</script>

<style scoped>
.plan-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 16px;
}
.plan-card {
  padding: 20px;
  border: 1px solid var(--el-border-color);
  border-radius: 10px;
  text-align: center;
  transition: border-color 0.2s, box-shadow 0.2s;
}
.plan-card:hover {
  border-color: var(--el-color-primary);
  box-shadow: 0 6px 18px rgb(31 45 61 / 8%);
}
</style>
