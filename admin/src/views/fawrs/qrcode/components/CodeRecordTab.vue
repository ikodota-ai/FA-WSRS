<template>
  <div>
    <el-form :inline="true" class="record-filters">
      <el-form-item label="码类型">
        <el-radio-group v-model="queryParams.codeKind" @change="handleQuery">
          <el-radio-button value="TRACE">溯源码</el-radio-button>
          <el-radio-button value="ITEM">单件码</el-radio-button>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="活动">
        <el-select v-model="queryParams.activityId" placeholder="全部活动" clearable filterable style="width: 180px" @change="handleActivityChange">
          <el-option v-for="item in activityOptions" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="批次">
        <el-select v-model="queryParams.batchId" placeholder="全部批次" clearable filterable :disabled="!queryParams.activityId" style="width: 170px">
          <el-option v-for="item in batchOptions" :key="item.id" :label="item.batchName" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select
          v-model="queryParams.status"
          :placeholder="queryParams.codeKind === 'ITEM' ? '溯源状态' : '全部状态'"
          clearable
          style="width: 120px"
        >
          <el-option label="未上报" value="0" />
          <el-option label="已上报" value="1" />
          <el-option label="已领奖" value="2" />
        </el-select>
      </el-form-item>
      <el-form-item label="商家">
        <el-select v-model="queryParams.merchantId" placeholder="全部商家" clearable filterable style="width: 160px" @change="handleMerchantChange">
          <el-option v-for="item in merchantOptions" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="门店">
        <el-select v-model="queryParams.storeId" placeholder="全部门店" clearable filterable style="width: 160px">
          <el-option v-for="item in filteredStores" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="生成时间">
        <el-date-picker
          v-model="dateRange"
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          value-format="YYYY-MM-DD HH:mm:ss"
          style="width: 340px"
        />
      </el-form-item>
      <el-form-item label="关键字">
        <el-input
          v-model="queryParams.keyword"
          placeholder="溯源码 / 单件码 / 厂家条码 / 上报单号"
          clearable
          style="width: 250px"
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
        <el-button icon="Refresh" @click="resetQuery">重置</el-button>
        <el-button v-hasPermi="['fawrs:qrcode:export']" type="success" plain icon="Download" @click="handleExport">导出</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="rows" border size="small">
      <el-table-column label="溯源码" prop="traceCode" min-width="165">
        <template #default="scope">
          <span v-if="scope.row.traceCode" class="code-text">{{ scope.row.traceCode }}</span>
          <span v-else class="text-gray-400">未生成</span>
        </template>
      </el-table-column>
      <el-table-column label="单件码" prop="itemCode" min-width="190">
        <template #default="scope">
          <span v-if="scope.row.itemCode" class="code-text">{{ scope.row.itemCode }}</span>
          <span v-else class="text-gray-400">未生成</span>
        </template>
      </el-table-column>
      <el-table-column label="商品 / SKU" min-width="220" :show-overflow-tooltip="true">
        <template #default="scope">
          <div>{{ skuText(scope.row) }}</div>
          <div class="record-subtext">厂家条码：{{ scope.row.barcode || '-' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="批次" prop="batchName" min-width="140" :show-overflow-tooltip="true" />
      <el-table-column label="状态" width="90" align="center">
        <template #default="scope">
          <el-tag v-if="scope.row.traceCode" :type="codeStatusType(scope.row.status)" size="small">{{ codeStatusText(scope.row.status) }}</el-tag>
          <span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column label="商家 / 门店" min-width="170" :show-overflow-tooltip="true">
        <template #default="scope">
          <div>{{ scope.row.merchantName || '-' }}</div>
          <div class="record-subtext">{{ scope.row.storeName || '未关联上报门店' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="上报单号" prop="reportOrderNo" min-width="165" :show-overflow-tooltip="true" />
      <el-table-column label="领奖员工" min-width="130">
        <template #default="scope">
          <div>{{ scope.row.claimSalespersonName || '未指定' }}</div>
          <div class="record-subtext">{{ claimOwnerSourceText(scope.row.claimOwnerSource) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="上报时间" prop="reportTime" width="165" />
      <el-table-column label="领奖金额" width="100" align="right">
        <template #default="scope">{{ fenToYuan(scope.row.claimAmount) }}</template>
      </el-table-column>
      <el-table-column label="领奖时间" prop="claimTime" width="165" />
      <el-table-column label="发放单号" prop="channelOrderNo" min-width="165" :show-overflow-tooltip="true" />
      <el-table-column label="操作" width="142" align="center" fixed="right">
        <template #default="scope">
          <el-button link type="primary" @click="openDetail(scope.row)">详情</el-button>
          <el-button
            v-if="scope.row.reportOrderNo && scope.row.status === '1'"
            v-hasPermi="['fawrs:qrcode:claimOwner:edit']"
            link
            type="warning"
            @click="openOrderAssign(scope.row)"
          >
            整单改派
          </el-button>
        </template>
      </el-table-column>
    </el-table>
    <pagination v-show="total > 0" v-model:page="queryParams.pageNum" v-model:limit="queryParams.pageSize" :total="total" @pagination="getList" />

    <CodeDetailDrawer v-model="detailVisible" :code-id="detailCodeId" @changed="getList" />
    <ClaimOwnerAssignDialog
      v-model="orderAssign.visible"
      :store-id="orderAssign.storeId"
      :report-order-no="orderAssign.reportOrderNo"
      @assigned="getList"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, getCurrentInstance, onMounted, reactive, ref } from 'vue';
import { pageQrcodeBatch } from '@/api/fawrs/qrcode';
import { codeRecordExportUrl, pageCodeRecords, QrcodeCodeRecord, QrcodeCodeRecordQuery } from '@/api/fawrs/qrcodeRecord';
import CodeDetailDrawer from './CodeDetailDrawer.vue';
import ClaimOwnerAssignDialog from './ClaimOwnerAssignDialog.vue';
import { claimOwnerSourceText } from '../claimOwnerFormat';

const props = defineProps<{
  activityOptions: { id: number; name: string }[];
  merchantOptions: any[];
  storeOptions: any[];
}>();

const { proxy } = getCurrentInstance() as any;
const loading = ref(false);
const rows = ref<QrcodeCodeRecord[]>([]);
const total = ref(0);
const batchOptions = ref<any[]>([]);
const dateRange = ref<string[] | null>([]);
const detailVisible = ref(false);
const detailCodeId = ref<number>();
const orderAssign = reactive({ visible: false, storeId: undefined as number | undefined, reportOrderNo: '' });
const queryParams = reactive<{
  pageNum: number;
  pageSize: number;
  activityId?: number;
  batchId?: number;
  codeKind: 'TRACE' | 'ITEM';
  status?: string;
  merchantId?: number;
  storeId?: number;
  keyword?: string;
}>({ pageNum: 1, pageSize: 10, codeKind: 'TRACE' });

const filteredStores = computed(() => props.storeOptions.filter((store) => !queryParams.merchantId || store.merchantId === queryParams.merchantId));

function buildFilters(): QrcodeCodeRecordQuery {
  return {
    codeKind: queryParams.codeKind,
    activityId: queryParams.activityId,
    batchId: queryParams.batchId,
    status: queryParams.status,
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
    const res: any = await pageCodeRecords({ ...buildFilters(), pageNum: queryParams.pageNum, pageSize: queryParams.pageSize });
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
  queryParams.codeKind = 'TRACE';
  queryParams.activityId = undefined;
  queryParams.batchId = undefined;
  queryParams.status = undefined;
  queryParams.merchantId = undefined;
  queryParams.storeId = undefined;
  queryParams.keyword = undefined;
  dateRange.value = [];
  batchOptions.value = [];
  handleQuery();
}

async function handleActivityChange(activityId?: number) {
  queryParams.batchId = undefined;
  batchOptions.value = [];
  if (!activityId) return;
  const res: any = await pageQrcodeBatch({ activityId, pageNum: 1, pageSize: 200 });
  batchOptions.value = res.rows || [];
}

function handleMerchantChange() {
  queryParams.storeId = undefined;
}

function handleExport() {
  const name = queryParams.codeKind === 'ITEM' ? '单件码明细' : '溯源码明细';
  proxy?.$download.zip(codeRecordExportUrl(buildFilters()), `${name}-${Date.now()}.xlsx`);
}

function openDetail(row: QrcodeCodeRecord) {
  detailCodeId.value = row.id;
  detailVisible.value = true;
}

function openOrderAssign(row: QrcodeCodeRecord) {
  orderAssign.storeId = row.storeId;
  orderAssign.reportOrderNo = row.reportOrderNo || '';
  orderAssign.visible = true;
}

function skuText(row: QrcodeCodeRecord) {
  return [row.productCode, row.productName, row.colorName, row.sizeName].filter(Boolean).join(' / ') || '-';
}

function codeStatusText(status: string) {
  return { '0': '未上报', '1': '已上报', '2': '已领奖' }[status] || status;
}

function codeStatusType(status: string) {
  return { '0': 'info', '1': 'success', '2': 'warning' }[status] as any;
}

function fenToYuan(fen?: number) {
  return fen == null ? '-' : (fen / 100).toFixed(2);
}

onMounted(getList);
</script>

<style scoped>
.record-filters :deep(.el-form-item) {
  margin-bottom: 10px;
}

.code-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-weight: 600;
}

.record-subtext {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
