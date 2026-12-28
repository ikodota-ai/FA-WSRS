<template>
  <el-dialog v-model="visible" title="商城销售补报" width="900px" append-to-body @closed="handleClosed">
    <el-alert type="info" :closable="false" class="mb-3">
      <p>一行一枚溯源码；同一外部订单号可有多行，整批校验通过后才会生成销售单。</p>
      <p>填写店员时以店员所属门店为准；未填写店员时必须填写门店编码，且不产生默认店员或佣金归属。</p>
      <p>重复外部订单且内容一致会幂等跳过；同单号内容不一致或任一行失败时，本批次零落单。</p>
    </el-alert>

    <div class="mb-3 flex items-center gap-2">
      <el-button plain icon="Download" @click="handleDownloadTemplate">下载 Excel 模板</el-button>
      <el-upload
        ref="uploadRef"
        :auto-upload="false"
        :limit="1"
        accept=".xlsx,.xls"
        :disabled="uploading"
        :on-change="onFileChange"
        :on-exceed="onFileExceed"
      >
        <el-button type="primary" plain icon="FolderOpened">选择补报文件</el-button>
      </el-upload>
      <el-button type="success" :loading="uploading" :disabled="!file" @click="submitImport">开始导入</el-button>
    </div>

    <el-result
      v-if="result"
      :icon="result.status === 'SUCCESS' ? 'success' : 'error'"
      :title="result.message"
      :sub-title="`共 ${result.totalRows} 行；新增 ${result.orderCount} 单；幂等跳过 ${result.duplicateCount} 单；错误 ${result.errorCount} 项`"
      class="import-result"
    >
      <template v-if="result.errors?.length" #extra>
        <el-table :data="result.errors" max-height="260" border>
          <el-table-column label="Excel 行" prop="rowNumber" width="90" align="center" />
          <el-table-column label="外部单号" prop="externalOrderNo" width="150" :show-overflow-tooltip="true" />
          <el-table-column label="溯源码" prop="traceCode" width="180" :show-overflow-tooltip="true" />
          <el-table-column label="失败原因" prop="message" min-width="280" :show-overflow-tooltip="true" />
        </el-table>
      </template>
    </el-result>

    <div class="batch-header">
      <span class="font-medium">最近导入批次</span>
      <el-button link type="primary" icon="Refresh" @click="loadBatches">刷新</el-button>
    </div>
    <el-table v-loading="batchLoading" :data="batches" border size="small">
      <el-table-column label="批次号" prop="batchNo" width="170" :show-overflow-tooltip="true" />
      <el-table-column label="文件" prop="fileName" min-width="150" :show-overflow-tooltip="true" />
      <el-table-column label="状态" width="120" align="center">
        <template #default="scope">
          <el-tag :type="importBatchStatusType(scope.row.status)">{{ importBatchStatusLabel(scope.row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="行数" prop="totalRows" width="70" align="right" />
      <el-table-column label="新增/跳过" width="100" align="center">
        <template #default="scope">{{ scope.row.orderCount }} / {{ scope.row.duplicateCount }}</template>
      </el-table-column>
      <el-table-column label="错误" prop="errorCount" width="70" align="right" />
      <el-table-column label="操作人" prop="operatorName" width="100" :show-overflow-tooltip="true" />
      <el-table-column label="时间" prop="createTime" width="165" />
      <el-table-column label="明细" width="80" align="center" fixed="right">
        <template #default="scope">
          <el-button link type="primary" @click="openDetail(scope.row.id)">查看</el-button>
        </template>
      </el-table-column>
    </el-table>
    <pagination
      v-if="total > 0"
      v-model:total="total"
      v-model:page="queryParams.pageNum"
      v-model:limit="queryParams.pageSize"
      @pagination="loadBatches"
    />

    <el-drawer v-model="detailVisible" title="导入批次明细" size="680px" append-to-body>
      <div v-loading="detailLoading">
        <el-descriptions v-if="detail.batch" :column="2" border>
          <el-descriptions-item label="批次号" :span="2">{{ detail.batch.batchNo }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{ importBatchStatusLabel(detail.batch.status) }}</el-descriptions-item>
          <el-descriptions-item label="错误数">{{ detail.batch.errorCount }}</el-descriptions-item>
          <el-descriptions-item label="新增订单">{{ detail.batch.orderCount }}</el-descriptions-item>
          <el-descriptions-item label="幂等跳过">{{ detail.batch.duplicateCount }}</el-descriptions-item>
          <el-descriptions-item label="批次说明" :span="2">{{ detail.batch.errorMessage || '-' }}</el-descriptions-item>
        </el-descriptions>
        <el-table :data="detail.errors || []" border class="mt-3" max-height="520">
          <el-table-column label="Excel 行" prop="rowNo" width="90" align="center" />
          <el-table-column label="外部单号" prop="externalOrderNo" width="150" :show-overflow-tooltip="true" />
          <el-table-column label="溯源码" prop="uniqueValue" width="180" :show-overflow-tooltip="true" />
          <el-table-column label="原因" prop="errorMessage" min-width="260" :show-overflow-tooltip="true" />
        </el-table>
      </div>
    </el-drawer>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { ElMessage, UploadFile, UploadInstance, UploadRawFile, genFileId } from 'element-plus';
import {
  SaleImportBatch,
  MallSaleImportError,
  MallSaleImportResult,
  downloadMallSaleTemplate,
  getMallSaleBatch,
  importMallSales,
  listMallSaleBatch
} from '@/api/fawrs/mallSale';
import { importBatchStatusLabel, importBatchStatusType } from './mallSaleImportUtils';

const props = defineProps<{ modelValue: boolean }>();
const emit = defineEmits<{ 'update:modelValue': [value: boolean]; imported: [] }>();

const visible = computed({
  get: () => props.modelValue,
  set: (value) => emit('update:modelValue', value)
});

const uploadRef = ref<UploadInstance>();
const file = ref<File | null>(null);
const uploading = ref(false);
const result = ref<MallSaleImportResult | null>(null);
const batches = ref<SaleImportBatch[]>([]);
const batchLoading = ref(false);
const total = ref(0);
const queryParams = reactive({ pageNum: 1, pageSize: 10 });

const detailVisible = ref(false);
const detailLoading = ref(false);
const detail = ref<{ batch?: SaleImportBatch; errors?: MallSaleImportError[] }>({});

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      resetImport();
      void loadBatches();
    }
  }
);

function resetImport() {
  file.value = null;
  result.value = null;
  uploadRef.value?.clearFiles();
}

function handleClosed() {
  resetImport();
}

async function handleDownloadTemplate() {
  const blob = await downloadMallSaleTemplate();
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = '商城销售补报模板.xlsx';
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

function onFileChange(uploadFile: UploadFile) {
  file.value = (uploadFile.raw as File) || null;
  result.value = null;
}

function onFileExceed(files: File[]) {
  uploadRef.value?.clearFiles();
  const next = files[0] as UploadRawFile;
  next.uid = genFileId();
  uploadRef.value?.handleStart(next);
}

async function submitImport() {
  if (!file.value) return;
  uploading.value = true;
  try {
    const response = await importMallSales(file.value);
    result.value = response.data;
    if (response.data.status === 'SUCCESS') {
      ElMessage.success(response.data.message || '导入完成');
    } else {
      ElMessage.warning(response.data.message || '导入失败，请查看错误明细');
    }
    queryParams.pageNum = 1;
    await loadBatches();
    emit('imported');
  } finally {
    uploading.value = false;
  }
}

async function loadBatches() {
  batchLoading.value = true;
  try {
    const response = await listMallSaleBatch(queryParams);
    batches.value = response.rows;
    total.value = response.total;
  } finally {
    batchLoading.value = false;
  }
}

async function openDetail(id: number) {
  detailVisible.value = true;
  detailLoading.value = true;
  detail.value = {};
  try {
    const response = await getMallSaleBatch(id);
    detail.value = response.data;
  } finally {
    detailLoading.value = false;
  }
}
</script>

<style scoped>
.import-result {
  padding: 8px 16px;
}

.batch-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 8px 0;
}
</style>
