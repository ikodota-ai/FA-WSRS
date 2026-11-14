<template>
  <div class="p-2">
    <el-card shadow="hover" class="mb-[10px]">
      <el-form :model="queryParams" :inline="true">
        <el-form-item label="关键词">
          <el-input v-model="queryParams.keyword" placeholder="活动名称" clearable @keyup.enter="handleQuery" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="queryParams.status" placeholder="全部" clearable style="width: 120px">
            <el-option label="草稿" value="0" />
            <el-option label="启用" value="1" />
            <el-option label="停用" value="2" />
            <el-option label="结束" value="3" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
          <el-button icon="Refresh" @click="resetQuery">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>
    <el-card shadow="hover">
      <template #header>
        <el-row :gutter="10" class="mb8">
          <el-col :span="1.5">
            <el-button type="primary" plain icon="Plus" @click="handleAdd">新建活动</el-button>
          </el-col>
        </el-row>
      </template>
      <el-table v-loading="loading" :data="activityList">
        <el-table-column label="活动名称" prop="name" min-width="140" :show-overflow-tooltip="true" />
        <el-table-column label="状态" prop="status" width="80" align="center">
          <template #default="scope">
            <el-tag :type="statusTagType(scope.row.status)">{{ statusText(scope.row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="领奖时间窗" min-width="200">
          <template #default="scope">
            <span v-if="scope.row.claimStartTime">{{ scope.row.claimStartTime }} ~ {{ scope.row.claimEndTime }}</span>
            <span v-else class="text-gray-400">未设置</span>
          </template>
        </el-table-column>
        <el-table-column label="红包规则" min-width="130">
          <template #default="scope">{{ rewardText(scope.row.rewardRule) }}</template>
        </el-table-column>
        <el-table-column label="限领/人" prop="perUserLimit" width="80" align="center" />
        <el-table-column label="预算(已发/上限)" min-width="130" align="center">
          <template #default="scope">
            {{ fenToYuan(scope.row.budgetUsedFen) }} / {{ scope.row.budgetLimitFen > 0 ? fenToYuan(scope.row.budgetLimitFen) : '不限' }}
          </template>
        </el-table-column>
        <el-table-column label="创建时间" prop="createTime" width="165" />
        <el-table-column label="操作" width="330" align="center" fixed="right">
          <template #default="scope">
            <el-button v-if="scope.row.status !== '3'" link type="primary" icon="Upload" @click="handleImport(scope.row)">导入</el-button>
            <el-button link type="primary" icon="Files" @click="handleBatches(scope.row)">批次</el-button>
            <el-button v-if="scope.row.status === '0' || scope.row.status === '2'" link type="success" icon="VideoPlay" @click="handleStatus(scope.row, '1')">启用</el-button>
            <el-button v-if="scope.row.status === '1'" link type="warning" icon="VideoPause" @click="handleStatus(scope.row, '2')">停用</el-button>
            <el-button v-if="scope.row.status !== '3'" link type="primary" icon="Edit" @click="handleUpdate(scope.row)">编辑</el-button>
            <el-button v-if="scope.row.status !== '3'" link type="danger" icon="CircleClose" @click="handleStatus(scope.row, '3')">结束</el-button>
            <el-button v-if="scope.row.status === '0'" link type="danger" icon="Delete" @click="handleDelete(scope.row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <pagination v-model:page="queryParams.pageNum" v-model:limit="queryParams.pageSize" :total="total" @pagination="getList" />
    </el-card>

    <!-- 新建/编辑活动 -->
    <el-dialog v-model="dialog.visible" :title="dialog.title" width="640px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="活动名称" prop="name">
          <el-input v-model="form.name" placeholder="如：夏季扫码领红包" maxlength="100" />
        </el-form-item>
        <el-form-item label="领奖时间窗" prop="timeRange">
          <el-date-picker v-model="form.timeRange" type="datetimerange" range-separator="至"
            start-placeholder="开始时间" end-placeholder="结束时间" value-format="YYYY-MM-DD HH:mm:ss" style="width: 100%" />
        </el-form-item>
        <el-form-item label="红包类型">
          <el-radio-group v-model="form.rewardType">
            <el-radio value="fixed">固定金额</el-radio>
            <el-radio value="random">随机区间</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.rewardType === 'fixed'" label="固定金额(元)">
          <el-input-number v-model="form.amountYuan" :min="0.01" :precision="2" :step="0.1" />
        </el-form-item>
        <el-form-item v-else label="金额区间(元)">
          <el-input-number v-model="form.minYuan" :min="0.01" :precision="2" style="width: 140px" />
          <span class="mx-2">~</span>
          <el-input-number v-model="form.maxYuan" :min="0.01" :precision="2" style="width: 140px" />
        </el-form-item>
        <el-form-item label="每人限领(次)">
          <el-input-number v-model="form.perUserLimit" :min="1" :max="99" />
        </el-form-item>
        <el-form-item label="预算上限(元)">
          <el-input-number v-model="form.budgetYuan" :min="0" :precision="2" :step="100" />
          <span class="ml-2 text-gray-400 text-xs">0 = 不限</span>
        </el-form-item>
        <el-form-item label="适用商家">
          <el-input v-model="form.merchantScope" placeholder="留空=名下全部商家；否则填商家ID，逗号分隔" />
        </el-form-item>
        <el-form-item label="溯源展示">
          <el-checkbox v-model="form.traceBrand">品牌</el-checkbox>
          <el-checkbox v-model="form.traceMerchant">商家</el-checkbox>
          <el-checkbox v-model="form.traceStore">门店</el-checkbox>
          <el-checkbox v-model="form.traceReportTime">上报时间</el-checkbox>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">确定</el-button>
      </template>
    </el-dialog>

    <!-- Excel 导入 -->
    <el-dialog v-model="importDialog.visible" title="Excel 导入生成" width="560px" append-to-body>
      <el-alert type="info" :closable="false" class="mb-3">
        <p>列：【条码 / 数量 / 序号长度 / 批次号名称】；按批次号名称分组生成批次。</p>
        <p>序号从该条码已生成最大序号 +1 续排，超位自动扩位（9999 → 10000）。</p>
      </el-alert>
      <el-upload ref="uploadRef" :auto-upload="false" :limit="1" accept=".xlsx,.xls" :on-change="onFileChange" :on-exceed="onFileExceed">
        <el-button type="primary" icon="FolderOpened">选择文件</el-button>
        <template #tip>
          <div class="el-upload__tip">仅支持 xlsx/xls，活动：{{ importDialog.activityName }}</div>
        </template>
      </el-upload>
      <div v-if="importDialog.result.length > 0" class="mt-3">
        <el-alert v-for="batch in importDialog.result" :key="batch.id" :type="batch.failRows > 0 ? 'warning' : 'success'" :closable="false" class="mb-2">
          批次「{{ batch.batchName }}」：共 {{ batch.totalRows }} 行，成功 {{ batch.successRows }}，失败 {{ batch.failRows }}
          <template v-if="batch.failDetail">；失败明细 {{ batch.failDetail }}</template>
        </el-alert>
      </div>
      <template #footer>
        <el-button @click="importDialog.visible = false">关闭</el-button>
        <el-button type="primary" :loading="importDialog.uploading" :disabled="!importDialog.file" @click="submitImport">开始导入</el-button>
      </template>
    </el-dialog>

    <!-- 批次抽屉 -->
    <el-drawer v-model="batchDrawer.visible" :title="`批次 - ${batchDrawer.activityName}`" size="70%">
      <el-table v-loading="batchDrawer.loading" :data="batchDrawer.list">
        <el-table-column label="批次号名称" prop="batchName" min-width="120" :show-overflow-tooltip="true" />
        <el-table-column label="源文件" prop="sourceFile" min-width="140" :show-overflow-tooltip="true" />
        <el-table-column label="总行数" prop="totalRows" width="80" align="center" />
        <el-table-column label="成功" prop="successRows" width="70" align="center" />
        <el-table-column label="失败" prop="failRows" width="70" align="center">
          <template #default="scope">
            <el-tooltip v-if="scope.row.failRows > 0" :content="scope.row.failDetail" placement="top">
              <span class="text-red-500 cursor-pointer">{{ scope.row.failRows }}</span>
            </el-tooltip>
            <span v-else>0</span>
          </template>
        </el-table-column>
        <el-table-column label="导入时间" prop="createTime" width="165" />
        <el-table-column label="操作" width="220" align="center" fixed="right">
          <template #default="scope">
            <el-button link type="primary" icon="Download" @click="handleDownloadZip(scope.row)">QR打包</el-button>
            <el-button link type="primary" icon="Document" @click="handleExportCodes(scope.row)">码值Excel</el-button>
          </template>
        </el-table-column>
      </el-table>
      <pagination v-model:page="batchDrawer.pageNum" v-model:limit="batchDrawer.pageSize" :total="batchDrawer.total" @pagination="getBatchList" />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { getCurrentInstance, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, FormInstance, FormRules, UploadFile, UploadInstance, UploadRawFile, genFileId } from 'element-plus';
import {
  pageQrcodeActivity, getQrcodeActivity, createQrcodeActivity, editQrcodeActivity,
  changeQrcodeActivityStatus, deleteQrcodeActivity, pageQrcodeBatch, importQrcodeBatch
} from '@/api/fawrs/qrcode';

const { proxy } = getCurrentInstance() as any;

const loading = ref(false);
const submitting = ref(false);
const activityList = ref<any[]>([]);
const total = ref(0);
const queryParams = reactive({ pageNum: 1, pageSize: 10, keyword: '', status: '' });

const dialog = reactive({ visible: false, title: '' });
const formRef = ref<FormInstance>();
const form = reactive({
  id: null as number | null,
  name: '',
  timeRange: [] as string[],
  rewardType: 'fixed',
  amountYuan: 1.0,
  minYuan: 0.5,
  maxYuan: 2.0,
  perUserLimit: 1,
  budgetYuan: 0,
  merchantScope: '',
  traceBrand: true,
  traceMerchant: true,
  traceStore: true,
  traceReportTime: true,
  remark: ''
});
const rules: FormRules = {
  name: [{ required: true, message: '活动名称不能为空', trigger: 'blur' }]
};

const importDialog = reactive({ visible: false, activityId: 0, activityName: '', file: null as File | null, uploading: false, result: [] as any[] });
const uploadRef = ref<UploadInstance>();

const batchDrawer = reactive({ visible: false, activityId: 0, activityName: '', loading: false, list: [] as any[], total: 0, pageNum: 1, pageSize: 10 });

function statusText(status: string) {
  return { '0': '草稿', '1': '启用', '2': '停用', '3': '结束' }[status] || status;
}
function statusTagType(status: string) {
  return { '0': 'info', '1': 'success', '2': 'warning', '3': 'danger' }[status] as any;
}
function fenToYuan(fen: number) {
  return ((fen || 0) / 100).toFixed(2);
}
function rewardText(rule: string) {
  try {
    const r = JSON.parse(rule);
    if (r.type === 'fixed') return `固定 ${(r.amountFen / 100).toFixed(2)} 元`;
    if (r.type === 'random') return `随机 ${(r.minFen / 100).toFixed(2)}~${(r.maxFen / 100).toFixed(2)} 元`;
  } catch (e) { /* ignore */ }
  return rule;
}

async function getList() {
  loading.value = true;
  try {
    const res: any = await pageQrcodeActivity(queryParams);
    activityList.value = res.rows;
    total.value = res.total;
  } finally {
    loading.value = false;
  }
}
function handleQuery() {
  queryParams.pageNum = 1;
  getList();
}
function resetQuery() {
  queryParams.keyword = '';
  queryParams.status = '';
  handleQuery();
}

function resetForm() {
  form.id = null;
  form.name = '';
  form.timeRange = [];
  form.rewardType = 'fixed';
  form.amountYuan = 1.0;
  form.minYuan = 0.5;
  form.maxYuan = 2.0;
  form.perUserLimit = 1;
  form.budgetYuan = 0;
  form.merchantScope = '';
  form.traceBrand = true;
  form.traceMerchant = true;
  form.traceStore = true;
  form.traceReportTime = true;
  form.remark = '';
}
function handleAdd() {
  resetForm();
  dialog.title = '新建活动';
  dialog.visible = true;
}
async function handleUpdate(row: any) {
  resetForm();
  const res: any = await getQrcodeActivity(row.id);
  const data = res.data;
  form.id = data.id;
  form.name = data.name;
  form.timeRange = data.claimStartTime ? [data.claimStartTime, data.claimEndTime] : [];
  form.perUserLimit = data.perUserLimit;
  form.budgetYuan = (data.budgetLimitFen || 0) / 100;
  form.merchantScope = data.merchantScope || '';
  form.remark = data.remark || '';
  try {
    const r = JSON.parse(data.rewardRule);
    form.rewardType = r.type;
    if (r.type === 'fixed') form.amountYuan = r.amountFen / 100;
    else { form.minYuan = r.minFen / 100; form.maxYuan = r.maxFen / 100; }
  } catch (e) { /* ignore */ }
  try {
    const t = JSON.parse(data.traceConfig || '{}');
    form.traceBrand = t.brand !== false;
    form.traceMerchant = t.merchant !== false;
    form.traceStore = t.store !== false;
    form.traceReportTime = t.reportTime !== false;
  } catch (e) { /* ignore */ }
  dialog.title = '编辑活动';
  dialog.visible = true;
}
function buildPayload() {
  const rewardRule = form.rewardType === 'fixed'
    ? { type: 'fixed', amountFen: Math.round(form.amountYuan * 100) }
    : { type: 'random', minFen: Math.round(form.minYuan * 100), maxFen: Math.round(form.maxYuan * 100) };
  return {
    name: form.name,
    claimStartTime: form.timeRange?.[0] || null,
    claimEndTime: form.timeRange?.[1] || null,
    rewardRule: JSON.stringify(rewardRule),
    perUserLimit: form.perUserLimit,
    budgetLimitFen: Math.round(form.budgetYuan * 100),
    merchantScope: form.merchantScope || null,
    traceConfig: JSON.stringify({ brand: form.traceBrand, merchant: form.traceMerchant, store: form.traceStore, reportTime: form.traceReportTime }),
    remark: form.remark
  };
}
async function submitForm() {
  await formRef.value?.validate();
  submitting.value = true;
  try {
    if (form.id) {
      await editQrcodeActivity(form.id, buildPayload());
      ElMessage.success('编辑成功');
    } else {
      await createQrcodeActivity(buildPayload());
      ElMessage.success('创建成功（草稿，启用后方可导入/领奖）');
    }
    dialog.visible = false;
    getList();
  } finally {
    submitting.value = false;
  }
}

async function handleStatus(row: any, status: string) {
  const action = statusText(status);
  if (status === '3') {
    await ElMessageBox.confirm(`结束后不可恢复，确认结束活动「${row.name}」？`, '提示', { type: 'warning' });
  }
  await changeQrcodeActivityStatus(row.id, status);
  ElMessage.success(`${action}成功`);
  getList();
}
async function handleDelete(row: any) {
  await ElMessageBox.confirm(`确认删除草稿活动「${row.name}」？`, '提示', { type: 'warning' });
  await deleteQrcodeActivity(row.id);
  ElMessage.success('删除成功');
  getList();
}

function handleImport(row: any) {
  importDialog.activityId = row.id;
  importDialog.activityName = row.name;
  importDialog.file = null;
  importDialog.result = [];
  importDialog.visible = true;
}
function onFileChange(uploadFile: UploadFile) {
  importDialog.file = uploadFile.raw as File;
}
function onFileExceed(files: File[]) {
  uploadRef.value?.clearFiles();
  const file = files[0] as UploadRawFile;
  file.uid = genFileId();
  uploadRef.value?.handleStart(file);
}
async function submitImport() {
  if (!importDialog.file) return;
  importDialog.uploading = true;
  try {
    const res: any = await importQrcodeBatch(importDialog.activityId, importDialog.file);
    importDialog.result = res.data || [];
    ElMessage.success('导入完成');
    getList();
  } finally {
    importDialog.uploading = false;
  }
}

function handleBatches(row: any) {
  batchDrawer.activityId = row.id;
  batchDrawer.activityName = row.name;
  batchDrawer.pageNum = 1;
  batchDrawer.visible = true;
  getBatchList();
}
async function getBatchList() {
  batchDrawer.loading = true;
  try {
    const res: any = await pageQrcodeBatch({ activityId: batchDrawer.activityId, pageNum: batchDrawer.pageNum, pageSize: batchDrawer.pageSize });
    batchDrawer.list = res.rows;
    batchDrawer.total = res.total;
  } finally {
    batchDrawer.loading = false;
  }
}
function handleDownloadZip(row: any) {
  proxy?.download(`fawrs/qrcode/batch/${row.id}/qrcode.zip`, {}, `活码QR-${row.batchName}.zip`);
}
function handleExportCodes(row: any) {
  proxy?.download(`fawrs/qrcode/batch/${row.id}/export`, {}, `码值-${row.batchName}.xlsx`);
}

onMounted(getList);
</script>
