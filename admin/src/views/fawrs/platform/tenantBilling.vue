<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>
        <div class="card-head">
          <span>用量与充值</span>
          <el-button type="primary" icon="Plus" @click="goCreate">{{ CREATE_TENANT_LABEL }}</el-button>
        </div>
      </template>
      <el-table v-loading="loading" :data="rows" stripe size="small">
        <el-table-column prop="tenantId" label="租户编号" width="90" />
        <el-table-column prop="companyName" label="公司" min-width="150" show-overflow-tooltip />
        <el-table-column label="计费方式" width="110">
          <template #default="{ row }">{{ billingModeLabel(row.billingMode) }}</template>
        </el-table-column>
        <el-table-column prop="balance" label="余额(件)" width="90">
          <template #default="{ row }">
            <span v-if="row.billingMode === 'ITEM'" :style="{ color: row.balance <= row.alertThreshold ? '#e65d57' : '#1f2329', fontWeight: 600 }">{{
              row.balance
            }}</span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="pricePerItem" label="单价(元)" width="90" />
        <el-table-column prop="overdraftLimit" label="欠费额度" width="90" />
        <el-table-column label="拦截" width="70">
          <template #default="{ row }">
            <el-tag :type="row.blockOnOverdraft ? 'danger' : 'info'" size="small">{{ row.blockOnOverdraft ? '开' : '关' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="alertThreshold" label="阈值" width="70" />
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">{{ row.status === '0' ? '正常' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="到期" width="130">
          <template #default="{ row }">
            <el-tooltip v-if="row.expireTime" :content="'到期日 ' + formatExpire(row).date" placement="top">
              <el-tag :type="formatExpire(row).type" size="small">{{ formatExpire(row).text }}</el-tag>
            </el-tooltip>
            <span v-else style="color: #909399">长期</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="400" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.tenantId !== '000000' && row.status === '0'"
              link
              type="warning"
              size="small"
              :loading="impersonatingId === row.tenantId"
              @click="handleImpersonate(row)"
              >进入企业</el-button
            >
            <el-button v-if="row.billingMode === 'ITEM'" link type="primary" size="small" @click="openRecharge(row)">充值</el-button>
            <el-button v-if="row.billingMode === 'ITEM'" link type="primary" size="small" @click="openParams(row)">计费参数</el-button>
            <el-button link type="success" size="small" @click="openRenew(row)">{{ renewActionLabel(row.billingMode) }}</el-button>
            <el-button link type="primary" size="small" @click="openRecords(row)">续费记录</el-button>
            <el-button v-if="row.status === '0'" link type="danger" size="small" @click="toggleStatus(row, '1')">停用</el-button>
            <el-button v-else link type="success" size="small" @click="toggleStatus(row, '0')">恢复</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="rechargeDialog" title="手动充值（线下收款）" width="440px">
      <el-form label-width="90px">
        <el-form-item label="租户">
          <span>{{ current?.companyName }}（{{ current?.tenantId }}）</span>
        </el-form-item>
        <el-form-item label="充值件数" required>
          <el-input-number v-model="rechargeForm.qty" :min="1" :max="1000000" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="rechargeForm.remark" placeholder="如：对公转账尾号 1234" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rechargeDialog = false">取消</el-button>
        <el-button type="primary" :loading="recharging" @click="handleRecharge">确认充值</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="paramsDialog" title="计费参数（平台代管）" width="480px">
      <el-form label-width="130px">
        <el-form-item label="租户">
          <span>{{ current?.companyName }}（{{ current?.tenantId }}）</span>
        </el-form-item>
        <el-form-item label="单价(元/件)">
          <el-input-number v-model="paramsForm.pricePerItem" :min="0" :precision="4" :step="0.01" />
        </el-form-item>
        <el-form-item label="欠费额度(件)">
          <el-input-number v-model="paramsForm.overdraftLimit" :min="0" :max="100000" />
        </el-form-item>
        <el-form-item label="欠费拦截">
          <el-switch v-model="paramsForm.blockOnOverdraft" active-text="暂停上报" inactive-text="只提醒" />
        </el-form-item>
        <el-form-item label="提醒阈值(件)">
          <el-input-number v-model="paramsForm.alertThreshold" :min="0" :max="100000" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="paramsDialog = false">取消</el-button>
        <el-button type="primary" :loading="paramsSaving" @click="handleSaveParams">保存</el-button>
      </template>
    </el-dialog>
    <renew-tenant-dialog v-model:visible="renewVisible" :tenant="current" @saved="loadList" />
    <renewal-record-drawer v-model:visible="recordsVisible" :tenant="current" />
  </div>
</template>

<script setup name="FawrsPlatformTenantBilling" lang="ts">
function formatExpire(row: any): { date: string; text: string; type: 'danger' | 'warning' | 'info' } {
  const date = String(row.expireTime).slice(0, 10);
  const days = Math.ceil((new Date(date + 'T23:59:59').getTime() - Date.now()) / 86400000);
  if (days < 0) return { date, text: '已过期', type: 'danger' };
  if (days <= 7) return { date, text: days + '天后', type: 'warning' };
  return { date, text: days + '天后', type: 'info' };
}

import { onMounted, ref, watch } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { changeTenantStatus, getPlatformTenantList, startImpersonation, manualRecharge, saveTenantBillingParams } from '@/api/fawrs/platform';
import { beginImpersonation } from '@/utils/impersonation';
import { CREATE_TENANT_LABEL, createTenantLocation, shouldOpenCreateTenantDialog } from '@/utils/tenantEntry';
import { useRoute, useRouter } from 'vue-router';
import RenewTenantDialog from './RenewTenantDialog.vue';
import RenewalRecordDrawer from './RenewalRecordDrawer.vue';
import { billingModeLabel, renewActionLabel } from '@/views/fawrs/subscription/subscriptionUtils';

const rows = ref<any[]>([]);
const loading = ref(false);
const renewVisible = ref(false);
const recordsVisible = ref(false);
const rechargeDialog = ref(false);
const recharging = ref(false);
const rechargeForm = ref<any>({ qty: 1000, remark: '' });
const paramsDialog = ref(false);
const paramsSaving = ref(false);
const paramsForm = ref<any>({});
const current = ref<any>(null);
const impersonatingId = ref('');
const route = useRoute();
const router = useRouter();

async function loadList() {
  loading.value = true;
  try {
    const { data } = await getPlatformTenantList();
    rows.value = data;
  } finally {
    loading.value = false;
  }
}

function consumeCreateRequest() {
  if (!shouldOpenCreateTenantDialog(route.query)) return;
  router.replace(createTenantLocation());
}

function goCreate() {
  router.push(createTenantLocation());
}

function openRenew(row: any) {
  current.value = row;
  renewVisible.value = true;
}

function openRecords(row: any) {
  current.value = row;
  recordsVisible.value = true;
}

function openRecharge(row: any) {
  current.value = row;
  rechargeForm.value = { qty: 1000, remark: '' };
  rechargeDialog.value = true;
}

async function handleRecharge() {
  recharging.value = true;
  try {
    const { data } = await manualRecharge({ tenantId: current.value.tenantId, qty: rechargeForm.value.qty, remark: rechargeForm.value.remark });
    ElMessage.success(`充值成功，余额 ${data.balance} 件（操作人：${data.operator}）`);
    rechargeDialog.value = false;
    loadList();
  } finally {
    recharging.value = false;
  }
}

function openParams(row: any) {
  current.value = row;
  paramsForm.value = {
    pricePerItem: Number(row.pricePerItem),
    overdraftLimit: row.overdraftLimit,
    blockOnOverdraft: row.blockOnOverdraft,
    alertThreshold: row.alertThreshold
  };
  paramsDialog.value = true;
}

async function handleSaveParams() {
  paramsSaving.value = true;
  try {
    const payload: any = {
      pricePerItem: paramsForm.value.pricePerItem,
      overdraftLimit: paramsForm.value.overdraftLimit,
      blockOnOverdraft: paramsForm.value.blockOnOverdraft ? '1' : '0',
      alertThreshold: paramsForm.value.alertThreshold
    };
    await saveTenantBillingParams(current.value.tenantId, payload);
    ElMessage.success('计费参数已保存');
    paramsDialog.value = false;
    loadList();
  } finally {
    paramsSaving.value = false;
  }
}

async function toggleStatus(row: any, status: string) {
  const action = status === '1' ? '停用' : '恢复';
  await ElMessageBox.confirm(
    `确认${action}租户「${row.companyName}」？${status === '1' ? '停用后其门店端与后台将不可登录。' : ''}`,
    `${action}确认`,
    { type: 'warning' }
  );
  await changeTenantStatus(row.tenantId, status);
  ElMessage.success(`已${action}`);
  loadList();
}

async function handleImpersonate(row: any) {
  await ElMessageBox.confirm(`将以「${row.companyName}」管理员身份进入企业，有效期 30 分钟。操作会记录审计，确认继续？`, '进入企业确认', {
    type: 'warning',
    confirmButtonText: '进入企业',
    cancelButtonText: '取消'
  });
  impersonatingId.value = row.tenantId;
  try {
    const { data } = await startImpersonation(row.tenantId, '平台运维支持');
    const returnTo = route.fullPath || createTenantLocation().path;
    beginImpersonation(data.access_token, { ...data, returnTo });
    window.location.replace('/');
  } finally {
    impersonatingId.value = '';
  }
}

watch(() => route.query.create, consumeCreateRequest);

onMounted(() => {
  loadList();
  consumeCreateRequest();
});
</script>

<style scoped>
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
