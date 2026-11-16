<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>
        <div class="card-head">
          <span>租户计费</span>
          <el-button type="primary" icon="Plus" @click="openDialog = true">开户</el-button>
        </div>
      </template>
      <el-table v-loading="loading" :data="rows" stripe size="small">
        <el-table-column prop="tenantId" label="租户编号" width="90" />
        <el-table-column prop="companyName" label="公司" min-width="150" show-overflow-tooltip />
        <el-table-column prop="balance" label="余额(件)" width="90">
          <template #default="{ row }">
            <span :style="{ color: row.balance <= row.alertThreshold ? '#e65d57' : '#1f2329', fontWeight: 600 }">{{ row.balance }}</span>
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
            <span v-else style="color:#909399">长期</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="260" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openRecharge(row)">充值</el-button>
            <el-button link type="primary" size="small" @click="openParams(row)">计费参数</el-button>
            <el-button v-if="row.status === '0'" link type="danger" size="small" @click="toggleStatus(row, '1')">停用</el-button>
            <el-button v-else link type="success" size="small" @click="toggleStatus(row, '0')">恢复</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="openDialog" title="租户开户" width="520px">
      <el-form :model="openForm" label-width="110px">
        <el-form-item label="公司/品牌名" required>
          <el-input v-model="openForm.companyName" placeholder="如：杭州某某服饰" />
        </el-form-item>
        <el-form-item label="联系人">
          <el-input v-model="openForm.contactUserName" />
        </el-form-item>
        <el-form-item label="联系电话">
          <el-input v-model="openForm.contactPhone" placeholder="余额提醒接收号码" />
        </el-form-item>
        <el-form-item label="管理员账号">
          <el-input v-model="openForm.username" placeholder="默认 admin，可修改" maxlength="20">
            <template #append>@企业编号</template>
          </el-input>
          <div class="form-tip">完整账号：{{ openForm.username || 'admin' }}@企业编号，实际编号开户后生成</div>
        </el-form-item>
        <el-form-item label="管理员密码" required>
          <el-input v-model="openForm.password" type="password" show-password />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="openForm.remark" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="openDialog = false">取消</el-button>
        <el-button type="primary" :loading="opening" @click="handleOpen">开户</el-button>
      </template>
    </el-dialog>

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

import { onMounted, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  changeTenantStatus,
  getPlatformTenantList,
  manualRecharge,
  openTenant,
  saveTenantBillingParams
} from '@/api/fawrs/platform';

const rows = ref<any[]>([]);
const loading = ref(false);
const openDialog = ref(false);
const opening = ref(false);
const openForm = ref<any>({ companyName: '', contactUserName: '', contactPhone: '', username: 'admin', password: '', remark: '' });
const rechargeDialog = ref(false);
const recharging = ref(false);
const rechargeForm = ref<any>({ qty: 1000, remark: '' });
const paramsDialog = ref(false);
const paramsSaving = ref(false);
const paramsForm = ref<any>({});
const current = ref<any>(null);

async function loadList() {
  loading.value = true;
  try {
    const { data } = await getPlatformTenantList();
    rows.value = data;
  } finally {
    loading.value = false;
  }
}

async function handleOpen() {
  if (!openForm.value.companyName || !openForm.value.password) {
    ElMessage.warning('公司名/管理员密码必填');
    return;
  }
  opening.value = true;
  try {
    const payload: any = { ...openForm.value };
    const { data } = await openTenant(payload);
    ElMessage.success(`开户成功：租户编号 ${data.tenantId}，管理员 ${data.username}`);
    openDialog.value = false;
    openForm.value = { companyName: '', contactUserName: '', contactPhone: '', username: 'admin', password: '', remark: '' };
    loadList();
  } finally {
    opening.value = false;
  }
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
    alertThreshold: row.alertThreshold,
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
  await ElMessageBox.confirm(`确认${action}租户「${row.companyName}」？${status === '1' ? '停用后其门店端与后台将不可登录。' : ''}`, `${action}确认`, { type: 'warning' });
  await changeTenantStatus(row.tenantId, status);
  ElMessage.success(`已${action}`);
  loadList();
}

onMounted(loadList);
</script>

<style scoped>
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
