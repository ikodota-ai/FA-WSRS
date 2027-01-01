<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>
        <div class="flex items-center justify-between">
          <div>
            <span class="font-semibold">企业服务价格</span>
            <span class="ml-2 text-xs text-gray-500">PERIOD 企业按包月/包年开通或续费，不按销售件数扣费。</span>
          </div>
          <el-button v-hasPermi="['fawrs:platform:servicePlan']" type="primary" icon="Plus" @click="openEditor()">新增价格</el-button>
        </div>
      </template>
      <el-table v-loading="loading" :data="rows" border size="small">
        <el-table-column prop="sort" label="排序" width="80" />
        <el-table-column prop="name" label="套餐名称" min-width="160" />
        <el-table-column prop="months" label="时长（月）" width="110" />
        <el-table-column label="售价" width="130">
          <template #default="{ row }">¥{{ Number(row.price).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === '0' ? 'success' : 'info'" size="small">{{ row.status === '0' ? '上架' : '下架' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="updateTime" label="更新时间" width="180" />
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEditor(row)">编辑</el-button>
            <el-button link :type="row.status === '0' ? 'warning' : 'success'" size="small" @click="toggleStatus(row)">
              {{ row.status === '0' ? '下架' : '上架' }}
            </el-button>
            <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
    <service-plan-editor v-model:visible="editorVisible" :plan="editingPlan" @saved="load" />
  </div>
</template>

<script setup name="FawrsPlatformServicePlan" lang="ts">
import { onMounted, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { deleteServicePlan, getPlatformServicePlans, updateServicePlan } from '@/api/fawrs/subscription';
import ServicePlanEditor from './ServicePlanEditor.vue';

const rows = ref<any[]>([]);
const loading = ref(false);
const editorVisible = ref(false);
const editingPlan = ref<any>(null);

async function load() {
  loading.value = true;
  try {
    const { data } = await getPlatformServicePlans();
    rows.value = data || [];
  } finally {
    loading.value = false;
  }
}

function openEditor(row?: any) {
  editingPlan.value = row ? { ...row } : null;
  editorVisible.value = true;
}

async function toggleStatus(row: any) {
  await updateServicePlan({ ...row, status: row.status === '0' ? '1' : '0' });
  ElMessage.success('状态已更新');
  load();
}

async function remove(row: any) {
  await ElMessageBox.confirm(`确认删除“${row.name}”？历史支付单与续费记录会保留价格快照。`, '删除确认', { type: 'warning' });
  await deleteServicePlan(row.id);
  ElMessage.success('已删除');
  load();
}

onMounted(load);
</script>
