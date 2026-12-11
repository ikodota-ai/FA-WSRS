<template>
  <div>
    <el-form :inline="true" class="record-filters">
      <el-form-item label="活动">
        <el-select v-model="queryParams.activityId" placeholder="全部活动" clearable filterable style="width: 170px">
          <el-option v-for="item in activityOptions" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="场景">
        <el-select v-model="queryParams.scene" placeholder="全部场景" clearable style="width: 140px">
          <el-option label="门店报销售" value="store_report" />
          <el-option label="顾客领奖" value="claim" />
        </el-select>
      </el-form-item>
      <el-form-item label="结果">
        <el-select v-model="queryParams.result" placeholder="全部结果" clearable style="width: 120px">
          <el-option label="正常" value="normal" />
          <el-option label="异常" value="abnormal" />
        </el-select>
      </el-form-item>
      <el-form-item label="商家">
        <el-select v-model="queryParams.merchantId" placeholder="全部商家" clearable filterable style="width: 150px" @change="handleMerchantChange">
          <el-option v-for="item in merchantOptions" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="门店">
        <el-select v-model="queryParams.storeId" placeholder="全部门店" clearable filterable style="width: 150px">
          <el-option v-for="item in filteredStores" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="扫码时间">
        <el-date-picker v-model="dateRange" type="datetimerange" range-separator="至" start-placeholder="开始时间"
          end-placeholder="结束时间" value-format="YYYY-MM-DD HH:mm:ss" style="width: 330px" />
      </el-form-item>
      <el-form-item label="关键字">
        <el-input v-model="queryParams.keyword" placeholder="溯源码 / 原因 / 扫码人 / IP" clearable style="width: 210px" @keyup.enter="handleQuery" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
        <el-button icon="Refresh" @click="resetQuery">重置</el-button>
        <el-button v-hasPermi="['fawrs:qrcode:export']" type="success" plain icon="Download" @click="handleExport">导出</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="rows" border size="small">
      <el-table-column label="扫码时间" prop="time" width="165" />
      <el-table-column label="溯源码" prop="traceCode" min-width="165" show-overflow-tooltip />
      <el-table-column label="场景" width="120">
        <template #default="scope">{{ sceneText(scope.row.scene) }}</template>
      </el-table-column>
      <el-table-column label="结果" width="90" align="center">
        <template #default="scope">
          <el-tag :type="scope.row.result === 'normal' ? 'success' : 'danger'" size="small">
            {{ scope.row.result === 'normal' ? '正常' : '异常' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="原因 / 说明" prop="reason" min-width="210" show-overflow-tooltip>
        <template #default="scope">{{ scope.row.reason || '校验通过' }}</template>
      </el-table-column>
      <el-table-column label="商家 / 门店" min-width="160" show-overflow-tooltip>
        <template #default="scope">
          <div>{{ scope.row.merchantName || '-' }}</div>
          <div class="record-subtext">{{ scope.row.storeName || '-' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="扫码人" min-width="150" show-overflow-tooltip>
        <template #default="scope">
          <div>{{ scope.row.scannerType || '-' }}</div>
          <div class="record-subtext">{{ scope.row.scannerIdMasked || '-' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="IP / User-Agent" min-width="200" show-overflow-tooltip>
        <template #default="scope">
          <div>{{ scope.row.ip || '-' }}</div>
          <div class="record-subtext">{{ scope.row.userAgent || '-' }}</div>
        </template>
      </el-table-column>
    </el-table>
    <pagination v-show="total > 0" v-model:page="queryParams.pageNum" v-model:limit="queryParams.pageSize"
      :total="total" @pagination="getList" />
  </div>
</template>

<script setup lang="ts">
import { computed, getCurrentInstance, onMounted, reactive, ref } from 'vue';
import { pageScanRecords, scanRecordExportUrl, QrcodeScanRecord, QrcodeScanRecordQuery } from '@/api/fawrs/qrcodeRecord';

const props = defineProps<{
  activityOptions: { id: number; name: string }[];
  merchantOptions: any[];
  storeOptions: any[];
}>();

const { proxy } = getCurrentInstance() as any;
const loading = ref(false);
const rows = ref<QrcodeScanRecord[]>([]);
const total = ref(0);
const dateRange = ref<string[] | null>([]);
const queryParams = reactive<{
  pageNum: number;
  pageSize: number;
  activityId?: number;
  scene?: string;
  result?: string;
  merchantId?: number;
  storeId?: number;
  keyword?: string;
}>({ pageNum: 1, pageSize: 10 });

const filteredStores = computed(() => props.storeOptions.filter((store) =>
  !queryParams.merchantId || store.merchantId === queryParams.merchantId));

function buildFilters(): QrcodeScanRecordQuery {
  return {
    activityId: queryParams.activityId,
    scene: queryParams.scene,
    result: queryParams.result,
    merchantId: queryParams.merchantId,
    storeId: queryParams.storeId,
    keyword: queryParams.keyword,
    startTime: dateRange.value?.[0] || undefined,
    endTime: dateRange.value?.[1] || undefined
  };
}

async function getList() {
  loading.value = true;
  try {
    const res: any = await pageScanRecords({ ...buildFilters(), pageNum: queryParams.pageNum, pageSize: queryParams.pageSize });
    rows.value = res.rows || [];
    total.value = res.total || 0;
  } finally {
    loading.value = false;
  }
}

function handleQuery() {
  queryParams.pageNum = 1;
  getList();
}

function resetQuery() {
  queryParams.activityId = undefined;
  queryParams.scene = undefined;
  queryParams.result = undefined;
  queryParams.merchantId = undefined;
  queryParams.storeId = undefined;
  queryParams.keyword = undefined;
  dateRange.value = [];
  handleQuery();
}

function handleMerchantChange() {
  queryParams.storeId = undefined;
}

function handleExport() {
  proxy?.$download.zip(scanRecordExportUrl(buildFilters()), `扫码记录-${Date.now()}.xlsx`);
}

function sceneText(scene: string) {
  return { store_report: '门店报销售', claim: '顾客领奖' }[scene] || scene;
}

onMounted(getList);
</script>

<style scoped>
.record-filters :deep(.el-form-item) {
  margin-bottom: 10px;
}

.record-subtext {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
