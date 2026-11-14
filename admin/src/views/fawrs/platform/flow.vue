<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>计费流水（跨租户）</template>
      <el-form inline>
        <el-form-item label="租户编号">
          <el-input v-model="query.tenantId" placeholder="如 100001" clearable style="width: 140px" @keyup.enter="loadList" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="query.bizType" clearable style="width: 150px">
            <el-option label="销售扣费" value="sale" />
            <el-option label="退货退回" value="return" />
            <el-option label="在线充值" value="recharge_online" />
            <el-option label="手动充值" value="recharge_manual" />
            <el-option label="厂家代充" value="recharge_factory" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Search" @click="loadList">查询</el-button>
        </el-form-item>
      </el-form>
      <el-table v-loading="loading" :data="rows" stripe size="small">
        <el-table-column prop="createTime" label="时间" width="165" />
        <el-table-column prop="tenantId" label="租户" width="80" />
        <el-table-column prop="bizType" label="类型" width="110">
          <template #default="{ row }">{{ bizTypeLabel(row.bizType) }}</template>
        </el-table-column>
        <el-table-column prop="bizNo" label="单号" min-width="160" show-overflow-tooltip />
        <el-table-column prop="changeQty" label="变动" width="90">
          <template #default="{ row }">
            <span :style="{ color: row.changeQty > 0 ? '#2a9d5c' : '#e65d57' }">{{ row.changeQty > 0 ? '+' + row.changeQty : row.changeQty }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="balanceAfter" label="余额" width="90" />
        <el-table-column prop="operator" label="操作人" width="100" />
        <el-table-column prop="remark" label="备注" min-width="170" show-overflow-tooltip />
      </el-table>
      <pagination v-model:page="query.pageNum" v-model:limit="query.pageSize" :total="total" @pagination="loadList" />
    </el-card>
  </div>
</template>

<script setup name="FawrsPlatformFlow" lang="ts">
import { onMounted, ref } from 'vue';
import { getPlatformFlows } from '@/api/fawrs/platform';

const rows = ref<any[]>([]);
const total = ref(0);
const loading = ref(false);
const query = ref<any>({ pageNum: 1, pageSize: 10, tenantId: '', bizType: '' });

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

async function loadList() {
  loading.value = true;
  try {
    const { rows: list, total: count } = await getPlatformFlows(query.value);
    rows.value = list;
    total.value = count;
  } finally {
    loading.value = false;
  }
}

onMounted(loadList);
</script>
