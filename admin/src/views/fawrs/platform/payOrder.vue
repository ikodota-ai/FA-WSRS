<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>支付订单（跨租户）</template>
      <el-form inline>
        <el-form-item label="租户编号">
          <el-input v-model="query.tenantId" placeholder="如 100001" clearable style="width: 140px" @keyup.enter="loadList" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" clearable style="width: 130px">
            <el-option label="待支付" value="pending" />
            <el-option label="已支付" value="paid" />
            <el-option label="已关闭" value="closed" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Search" @click="loadList">查询</el-button>
        </el-form-item>
      </el-form>
      <el-table v-loading="loading" :data="rows" stripe size="small">
        <el-table-column prop="createTime" label="时间" width="165" />
        <el-table-column prop="tenantId" label="租户" width="80" />
        <el-table-column prop="orderNo" label="支付单号" min-width="175" show-overflow-tooltip />
        <el-table-column prop="packageName" label="档位" width="100" />
        <el-table-column label="件数" width="120">
          <template #default="{ row }">{{ row.buyQty }}<span v-if="row.giftQty"> + {{ row.giftQty }}</span></template>
        </el-table-column>
        <el-table-column label="金额" width="90">
          <template #default="{ row }">¥{{ (row.amount / 100).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column prop="payerType" label="付款方" width="90">
          <template #default="{ row }">{{ row.payerType === 'factory' ? '厂家代付' : '租户自付' }}</template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 'paid' ? 'success' : row.status === 'pending' ? 'warning' : 'info'" size="small">
              {{ row.status === 'paid' ? '已支付' : row.status === 'pending' ? '待支付' : '已关闭' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="transactionId" label="微信单号" min-width="160" show-overflow-tooltip />
      </el-table>
      <pagination v-model:page="query.pageNum" v-model:limit="query.pageSize" :total="total" @pagination="loadList" />
    </el-card>
  </div>
</template>

<script setup name="FawrsPlatformPayOrder" lang="ts">
import { onMounted, ref } from 'vue';
import { getPlatformPayOrders } from '@/api/fawrs/platform';

const rows = ref<any[]>([]);
const total = ref(0);
const loading = ref(false);
const query = ref<any>({ pageNum: 1, pageSize: 10, tenantId: '', status: '' });

async function loadList() {
  loading.value = true;
  try {
    const { rows: list, total: count } = await getPlatformPayOrders(query.value);
    rows.value = list;
    total.value = count;
  } finally {
    loading.value = false;
  }
}

onMounted(loadList);
</script>
