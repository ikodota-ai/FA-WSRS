<template>
  <div class="p-2">
    <el-row :gutter="16">
      <el-col v-for="card in cards" :key="card.label" :xs="12" :sm="8" :md="4">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-icon" :style="{ background: card.bg }">
            <el-icon :size="22"><component :is="card.icon" /></el-icon>
          </div>
          <div class="stat-body">
            <div class="stat-value">{{ card.value }}</div>
            <div class="stat-label">{{ card.label }}</div>
          </div>
        </el-card>
      </el-col>
    </el-row>
    <el-card shadow="hover" class="mt-4">
      <template #header>快速开始</template>
      <el-space wrap>
        <el-button type="primary" icon="Plus" @click="proxy?.$router.push('/fawrs/merchant')">新建商家</el-button>
        <el-button type="success" icon="OfficeBuilding" @click="proxy?.$router.push('/fawrs/store')">新建门店</el-button>
        <el-button type="warning" icon="Goods" @click="proxy?.$router.push('/fawrs/product')">录入商品</el-button>
        <el-button icon="Document" @click="proxy?.$router.push('/fawrs/sale')">查看销售单</el-button>
        <el-button type="danger" icon="DataAnalysis" @click="openScreen">销售大屏</el-button>
      </el-space>
      <el-alert class="mt-4" type="info" :closable="false"
        title="门店与店员通过门店端（小程序/H5）凭编码登录报销售；本页数据为租户内今日实时统计。" />
    </el-card>
  </div>
</template>

<script setup name="FawrsWorkbench" lang="ts">
import { computed, getCurrentInstance, onMounted, ref } from 'vue';
import { getWorkbenchStats } from '@/api/fawrs/workbench';
import { WorkbenchStats } from '@/api/fawrs/types';

const { proxy } = getCurrentInstance() as any;

function openScreen() {
  const route = proxy?.$router.resolve({ path: '/fawrs/screen' });
  window.open(route?.href || '/fawrs/screen', '_blank');
}

const stats = ref<WorkbenchStats>({
  todayOrderCount: 0,
  todayQty: 0,
  todayAmount: '0.00',
  storeCount: 0,
  merchantCount: 0,
  productCount: 0
});

const cards = computed(() => [
  { label: '今日订单', value: stats.value.todayOrderCount, icon: 'Document', bg: '#ecf5ff' },
  { label: '今日件数', value: stats.value.todayQty, icon: 'Box', bg: '#f0f9eb' },
  { label: '今日金额(元)', value: stats.value.todayAmount, icon: 'Money', bg: '#fdf6ec' },
  { label: '门店数', value: stats.value.storeCount, icon: 'OfficeBuilding', bg: '#f4f4f5' },
  { label: '商家数', value: stats.value.merchantCount, icon: 'User', bg: '#ecf5ff' },
  { label: '商品数', value: stats.value.productCount, icon: 'Goods', bg: '#fef0f0' }
]);

onMounted(async () => {
  const res = await getWorkbenchStats();
  stats.value = res.data;
});
</script>

<style scoped lang="scss">
.stat-card {
  margin-bottom: 12px;
  :deep(.el-card__body) {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 16px;
  }
}
.stat-icon {
  width: 44px;
  height: 44px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--el-color-primary);
}
.stat-value {
  font-size: 22px;
  font-weight: 600;
  line-height: 1.2;
}
.stat-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
