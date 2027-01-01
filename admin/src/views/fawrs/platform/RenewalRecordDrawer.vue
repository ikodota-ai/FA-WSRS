<template>
  <el-drawer v-model="visible" title="服务开通与续费记录" size="720px" append-to-body>
    <div v-if="tenant" class="mb-3 text-sm text-gray-500">{{ tenant.companyName }}（{{ tenant.tenantId }}）</div>
    <el-table v-loading="loading" :data="rows" border size="small">
      <el-table-column prop="createTime" label="时间" width="165" />
      <el-table-column prop="changeType" label="类型" width="100">
        <template #default="{ row }">{{ typeLabel(row.changeType) }}</template>
      </el-table-column>
      <el-table-column prop="months" label="月数" width="70" />
      <el-table-column prop="previousExpireTime" label="续费前" width="160" />
      <el-table-column prop="newExpireTime" label="续费后" width="160" />
      <el-table-column label="金额" width="90">
        <template #default="{ row }">¥{{ ((row.amountFen || 0) / 100).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column prop="operatorName" label="操作人" width="110" />
      <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
    </el-table>
  </el-drawer>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue';
import { getTenantRenewalRecords } from '@/api/fawrs/subscription';

const visible = defineModel<boolean>('visible', { default: false });
const props = defineProps<{ tenant: any }>();
const loading = ref(false);
const rows = ref<any[]>([]);

const labels: Record<string, string> = {
  TRIAL: '试用',
  OFFLINE: '线下开通',
  WECHAT: '在线支付',
  ADMIN_ADJUST: '人工调整'
};

function typeLabel(type: string) {
  return labels[type] || type;
}

watch(visible, async (open) => {
  if (!open || !props.tenant?.tenantId) return;
  loading.value = true;
  try {
    const { data } = await getTenantRenewalRecords(props.tenant.tenantId);
    rows.value = data || [];
  } finally {
    loading.value = false;
  }
});
</script>
