<template>
  <div class="p-2">
    <el-row :gutter="12">
      <el-col v-for="card in cards" :key="card.label" :xs="12" :sm="8" :md="4">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-value">{{ card.value }}</div>
          <div class="stat-label">{{ card.label }}</div>
        </el-card>
      </el-col>
    </el-row>
    <el-card v-if="expiringTenants.length" shadow="hover" class="mt-2">
      <template #header><span>即将到期企业（30 天内）</span></template>
      <el-table :data="expiringTenants" size="small">
        <el-table-column prop="tenantId" label="租户编号" width="100" />
        <el-table-column prop="companyName" label="公司" min-width="160" show-overflow-tooltip />
        <el-table-column prop="expireTime" label="到期日" width="110" />
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <el-tag :type="expiryTagType(row)">
              {{ row.expired ? '已过期' : row.daysLeft + ' 天后到期' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
    <el-card shadow="hover" class="mt-2">
      <el-alert type="info" :closable="false"
        title="运营报表为平台全域实时统计：租户/充值/消耗/单量/扫码/红包/到期提醒。计费准确口径以计费流水为准（流水合计 = 余额变动）。" />
    </el-card>
  </div>
</template>

<script setup name="FawrsPlatformOps" lang="ts">
import { computed, onMounted, ref } from 'vue';
import { getOpsStats } from '@/api/fawrs/platform';

const stats = ref<any>({});

const cards = computed(() => [
  { label: '租户数', value: stats.value.tenantCount ?? '-' },
  { label: '近7日活跃企业', value: stats.value.activeTenants7d ?? '-' },
  { label: '累计充值(件)', value: stats.value.totalRechargedQty ?? '-' },
  { label: '累计消耗(件)', value: stats.value.totalConsumedQty ?? '-' },
  { label: '今日充值(件)', value: stats.value.todayRechargedQty ?? '-' },
  { label: '今日订单', value: stats.value.todayOrders ?? '-' },
  { label: '今日净件数', value: stats.value.todayNetQty ?? '-' },
  { label: '待支付订单', value: stats.value.pendingPayOrders ?? '-' },
  { label: '累计扫码', value: stats.value.totalScans ?? '-' },
  { label: '今日扫码', value: stats.value.todayScans ?? '-' },
  { label: '红包发放(笔)', value: stats.value.totalClaims ?? '-' },
  { label: '红包金额(元)', value: stats.value.totalClaimedYuan ?? '-' }
]);

const expiringTenants = computed(() => stats.value.expiringTenants || []);

function expiryTagType(row: any): 'danger' | 'warning' | 'info' {
  if (row.expired) return 'danger';
  if (row.daysLeft <= 7) return 'warning';
  return 'info';
}

onMounted(async () => {
  const { data } = await getOpsStats();
  stats.value = data;
});
</script>

<style scoped>
.stat-card {
  text-align: center;
  margin-bottom: 12px;
}
.stat-value {
  font-size: 28px;
  font-weight: 700;
  color: #2b6cb0;
}
.stat-label {
  margin-top: 6px;
  color: #909399;
  font-size: 13px;
}
</style>
