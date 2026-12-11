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
          <el-col :span="1.5">
            <el-button plain icon="Tickets" @click="templateDialogVisible = true">打印模板</el-button>
          </el-col>
        </el-row>
      </template>
      <el-alert type="info" :closable="false" class="mb-3">
        <template #title>三端入口不要混用</template>
        <div>企业 Admin：当前页面负责发码、打印、记录、活动和凭证。</div>
        <div>店员 H5：<code>/h5/</code>，扫码上报销售；顾客领奖页：<code>/fawrs/qrcode/r?c=...&amp;s=...</code>，由服务端直接输出 HTML。</div>
        <div>企微欢迎语领奖入口：<code>/fawrs/qrcode/claim/ticket?token=...</code>，不是店员 App 页面。</div>
      </el-alert>
      <el-table v-loading="loading" :data="activityList">
        <el-table-column label="活动名称" prop="name" min-width="140" :show-overflow-tooltip="true" />
        <el-table-column label="状态" prop="status" width="80" align="center">
          <template #default="scope">
            <el-tag :type="statusTagType(scope.row.status)">{{ statusText(scope.row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="领奖时间窗" min-width="200">
          <template #default="scope">
            <span v-if="!claimEnabled(scope.row)" class="text-gray-400">未开启领奖</span>
            <span v-else-if="scope.row.claimStartTime">{{ scope.row.claimStartTime }} ~ {{ scope.row.claimEndTime }}</span>
            <span v-else class="text-gray-400">未设置</span>
          </template>
        </el-table-column>
        <el-table-column label="红包规则" min-width="130">
          <template #default="scope">{{ claimEnabled(scope.row) ? rewardText(scope.row.rewardRule) : '纯溯源展示' }}</template>
        </el-table-column>
        <el-table-column label="限领/人" prop="perUserLimit" width="80" align="center" />
        <el-table-column label="预算占用/上限" min-width="130" align="center">
          <template #default="scope">
            {{ fenToYuan(scope.row.budgetUsedFen) }} / {{ scope.row.budgetLimitFen > 0 ? fenToYuan(scope.row.budgetLimitFen) : '不限' }}
          </template>
        </el-table-column>
        <el-table-column label="创建时间" prop="createTime" width="165" />
        <el-table-column label="操作" width="405" align="center" fixed="right">
          <template #default="scope">
            <el-button v-if="scope.row.status !== '3'" link type="primary" icon="Postcard" @click="handleGenerate(scope.row)">发码</el-button>
            <el-button v-if="scope.row.status !== '3'" link type="primary" icon="Upload" @click="handleImport(scope.row)">导入</el-button>
            <el-button link type="primary" icon="Files" @click="handleBatches(scope.row)">批次</el-button>
            <el-button
              v-if="scope.row.status === '0' || scope.row.status === '2'"
              link
              type="success"
              icon="VideoPlay"
              @click="handleStatus(scope.row, '1')"
              >启用</el-button
            >
            <el-button v-if="scope.row.status === '1'" link type="warning" icon="VideoPause" @click="handleStatus(scope.row, '2')">停用</el-button>
            <el-button v-if="scope.row.status !== '3'" link type="primary" icon="Edit" @click="handleUpdate(scope.row)">编辑</el-button>
            <el-button v-if="scope.row.status !== '3'" link type="danger" icon="CircleClose" @click="handleStatus(scope.row, '3')">结束</el-button>
            <el-button v-if="scope.row.status === '0'" link type="danger" icon="Delete" @click="handleDelete(scope.row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <pagination v-model:page="queryParams.pageNum" v-model:limit="queryParams.pageSize" :total="total" @pagination="getList" />
    </el-card>

    <el-card shadow="hover" class="mt-[10px]">
      <template #header>
        <div class="record-header">
          <span>运营记录</span>
          <span class="record-header-hint">按企业与子账号数据范围展示，导出复用当前筛选</span>
        </div>
      </template>
      <el-tabs v-model="recordTab">
        <el-tab-pane label="溯源码明细" name="code" lazy>
          <CodeRecordTab :activity-options="activityOptions" :merchant-options="merchantOptions" :store-options="storeOptions" />
        </el-tab-pane>
        <el-tab-pane label="扫码记录" name="scan" lazy>
          <ScanRecordTab :activity-options="activityOptions" :merchant-options="merchantOptions" :store-options="storeOptions" />
        </el-tab-pane>
        <el-tab-pane label="领取日志" name="claim" lazy>
          <ClaimRecordTab :activity-options="activityOptions" :merchant-options="merchantOptions" :store-options="storeOptions" />
        </el-tab-pane>
        <el-tab-pane label="发放与对账" name="payment" lazy>
          <PaymentRecordTab :activity-options="activityOptions" :merchant-options="merchantOptions" :store-options="storeOptions" />
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 新建/编辑活动 -->
    <el-dialog v-model="dialog.visible" :title="dialog.title" width="640px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-alert
          type="info"
          :closable="false"
          class="mb-4"
          title="时间窗、每人限领、预算和适用商家调整仅影响新发起的领取，不会改变已有发放单的金额与商户单号。"
        />
        <el-form-item label="活动名称" prop="name">
          <el-input v-model="form.name" placeholder="如：夏季扫码领红包" maxlength="100" />
        </el-form-item>
        <el-form-item label="扫码领奖">
          <el-switch v-model="form.claimEnabled" active-text="开启加微/现金红包" inactive-text="仅展示溯源" />
          <div class="el-upload__tip">关闭后，顾客扫码只查看商品与溯源信息，不展示加微或领奖步骤。</div>
        </el-form-item>
        <template v-if="form.claimEnabled">
          <el-form-item label="领奖时间窗" prop="timeRange">
            <el-date-picker
              v-model="form.timeRange"
              type="datetimerange"
              range-separator="至"
              start-placeholder="开始时间"
              end-placeholder="结束时间"
              value-format="YYYY-MM-DD HH:mm:ss"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="红包类型">
            <el-radio-group v-model="form.rewardType">
              <el-radio value="fixed">固定金额</el-radio>
              <el-radio value="random">随机区间</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item v-if="form.rewardType === 'fixed'" label="固定金额(元)">
            <el-input-number v-model="form.amountYuan" :min="minRedpackYuan" :precision="2" :step="0.1" />
            <span class="ml-2 text-gray-400 text-xs">最低 {{ minRedpackYuan.toFixed(2) }} 元</span>
          </el-form-item>
          <el-form-item v-else label="金额区间(元)">
            <el-input-number v-model="form.minYuan" :min="minRedpackYuan" :precision="2" style="width: 140px" />
            <span class="mx-2">~</span>
            <el-input-number v-model="form.maxYuan" :min="minRedpackYuan" :precision="2" style="width: 140px" />
            <span class="ml-2 text-gray-400 text-xs">下限不低于 {{ minRedpackYuan.toFixed(2) }} 元</span>
          </el-form-item>
          <el-form-item label="每人限领(次)">
            <el-input-number v-model="form.perUserLimit" :min="1" :max="99" />
          </el-form-item>
          <el-form-item label="预算上限(元)">
            <el-input-number v-model="form.budgetYuan" :min="0" :precision="2" :step="100" />
            <span class="ml-2 text-gray-400 text-xs">0 = 不限；占用含发放中、结果未知和已成功，明确失败后自动释放</span>
          </el-form-item>
          <el-form-item label="适用商家">
            <el-select v-model="form.merchantIds" multiple clearable filterable style="width: 100%" placeholder="留空=当前企业全部商家">
              <el-option
                v-for="merchant in merchantOptions"
                :key="merchant.id"
                :label="`${merchant.name}（${merchant.code}）`"
                :value="merchant.id"
              />
            </el-select>
            <div class="el-upload__tip">仅限制活动参与资格，不改变账号本身的数据权限；留空表示全部商家。</div>
          </el-form-item>
        </template>
        <el-form-item label="溯源展示">
          <el-checkbox v-model="form.traceBrand">品牌</el-checkbox>
          <el-checkbox v-model="form.traceMerchant">商家</el-checkbox>
          <el-checkbox v-model="form.traceStore">门店</el-checkbox>
          <el-checkbox v-model="form.traceReportTime">上报时间</el-checkbox>
          <div class="el-upload__tip">系统溯源码、厂家商品条码和防伪查询提示始终展示。</div>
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
        <p>历史 Excel 导入列：【条码 / 数量 / 序号长度 / 批次号名称】；条码必须匹配当前企业已导入的商品 SKU。</p>
        <p>新批次建议关闭此窗口后使用“发码”，可直接按 SKU 选择并生成；溯源码由系统全局发号。</p>
      </el-alert>
      <el-upload ref="uploadRef" :auto-upload="false" :limit="1" accept=".xlsx,.xls" :on-change="onFileChange" :on-exceed="onFileExceed">
        <el-button type="primary" icon="FolderOpened">选择文件</el-button>
        <template #tip>
          <div class="el-upload__tip">仅支持 xlsx/xls，活动：{{ importDialog.activityName }}</div>
        </template>
      </el-upload>
      <div v-if="importDialog.result.length > 0" class="mt-3">
        <el-alert
          v-for="batch in importDialog.result"
          :key="batch.id"
          :type="batch.failRows > 0 ? 'warning' : 'success'"
          :closable="false"
          class="mb-2"
        >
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
        <el-table-column label="方式" width="82" align="center">
          <template #default="scope">
            <el-tag size="small" :type="scope.row.generateMode === 'sku' ? 'success' : 'info'">
              {{ scope.row.generateMode === 'sku' ? 'SKU发码' : 'Excel' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="码类型" width="120" align="center">
          <template #default="scope">
            <el-tag v-if="scope.row.traceEnabled !== '0'" size="small" type="success">溯源码</el-tag>
            <el-tag v-if="scope.row.itemEnabled === '1'" size="small" type="warning" class="ml-1">单件码</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="源文件" prop="sourceFile" min-width="140" :show-overflow-tooltip="true" />
        <el-table-column label="码量" width="80" align="center">
          <template #default="scope">{{ scope.row.totalQuantity ?? scope.row.successRows ?? 0 }}</template>
        </el-table-column>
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
        <el-table-column label="操作" width="300" align="center" fixed="right">
          <template #default="scope">
            <el-button link type="primary" icon="Printer" @click="handlePrint(scope.row)">打印标签</el-button>
            <el-button v-if="scope.row.traceEnabled !== '0'" link type="primary" icon="Download" @click="handleDownloadZip(scope.row)"
              >QR打包</el-button
            >
            <el-button link type="primary" icon="Document" @click="handleExportCodes(scope.row)">码值Excel</el-button>
          </template>
        </el-table-column>
      </el-table>
      <pagination v-model:page="batchDrawer.pageNum" v-model:limit="batchDrawer.pageSize" :total="batchDrawer.total" @pagination="getBatchList" />
    </el-drawer>

    <GenerateCodeDialog
      v-model="generateDialog.visible"
      :activity-id="generateDialog.activityId"
      :activity-name="generateDialog.activityName"
      @success="handleGenerated"
    />
    <PrintTemplateDialog v-model="templateDialogVisible" />
    <PrintDialog v-model="printDialog.visible" :batch="printDialog.batch" @manage-templates="handleManageTemplates" />
  </div>
</template>

<script setup lang="ts">
import { computed, getCurrentInstance, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, FormInstance, FormRules, UploadFile, UploadInstance, UploadRawFile, genFileId } from 'element-plus';
import {
  pageQrcodeActivity,
  getQrcodeActivity,
  getQrcodeActivityRuleConfig,
  createQrcodeActivity,
  editQrcodeActivity,
  changeQrcodeActivityStatus,
  deleteQrcodeActivity,
  pageQrcodeBatch,
  importQrcodeBatch,
  qrcodeZipUrl,
  qrcodeExportUrl
} from '@/api/fawrs/qrcode';
import GenerateCodeDialog from './components/GenerateCodeDialog.vue';
import PrintTemplateDialog from './components/PrintTemplateDialog.vue';
import PrintDialog from './components/PrintDialog.vue';
import CodeRecordTab from './components/CodeRecordTab.vue';
import ScanRecordTab from './components/ScanRecordTab.vue';
import ClaimRecordTab from './components/ClaimRecordTab.vue';
import PaymentRecordTab from './components/PaymentRecordTab.vue';
import { listMerchant } from '@/api/fawrs/merchant';
import { listStore } from '@/api/fawrs/store';

const { proxy } = getCurrentInstance() as any;

const loading = ref(false);
const submitting = ref(false);
const activityList = ref<any[]>([]);
const total = ref(0);
const recordTab = ref('code');
const activityOptions = ref<any[]>([]);
const merchantOptions = ref<any[]>([]);
const storeOptions = ref<any[]>([]);
const minRedpackFen = ref(100);
const minRedpackYuan = computed(() => minRedpackFen.value / 100);
const queryParams = reactive({ pageNum: 1, pageSize: 10, keyword: '', status: '' });

const dialog = reactive({ visible: false, title: '' });
const formRef = ref<FormInstance>();
const form = reactive({
  id: null as number | null,
  name: '',
  claimEnabled: true,
  timeRange: [] as string[],
  rewardType: 'fixed',
  amountYuan: 1.0,
  minYuan: 1.0,
  maxYuan: 2.0,
  perUserLimit: 1,
  budgetYuan: 0,
  merchantIds: [] as number[],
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

const batchDrawer = reactive({
  visible: false,
  activityId: 0,
  activityName: '',
  loading: false,
  list: [] as any[],
  total: 0,
  pageNum: 1,
  pageSize: 10
});
const generateDialog = reactive({ visible: false, activityId: 0, activityName: '' });
const templateDialogVisible = ref(false);
const printDialog = reactive({ visible: false, batch: null as any });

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
  } catch (e) {
    /* ignore */
  }
  return rule;
}

function claimEnabled(row: any) {
  return row.claimEnabled !== '0';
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
  form.claimEnabled = true;
  form.timeRange = [];
  form.rewardType = 'fixed';
  form.amountYuan = 1.0;
  form.minYuan = 1.0;
  form.maxYuan = 2.0;
  form.perUserLimit = 1;
  form.budgetYuan = 0;
  form.merchantIds = [];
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
  form.claimEnabled = data.claimEnabled !== '0';
  form.timeRange = data.claimStartTime ? [data.claimStartTime, data.claimEndTime] : [];
  form.perUserLimit = data.perUserLimit;
  form.budgetYuan = (data.budgetLimitFen || 0) / 100;
  form.merchantIds = parseMerchantScope(data.merchantScope);
  form.remark = data.remark || '';
  if (data.rewardRule) {
    try {
      const r = JSON.parse(data.rewardRule);
      form.rewardType = r.type;
      if (r.type === 'fixed') form.amountYuan = r.amountFen / 100;
      else {
        form.minYuan = r.minFen / 100;
        form.maxYuan = r.maxFen / 100;
      }
    } catch (e) {
      /* ignore */
    }
  }
  try {
    const t = JSON.parse(data.traceConfig || '{}');
    form.traceBrand = t.brand !== false;
    form.traceMerchant = t.merchant !== false;
    form.traceStore = t.store !== false;
    form.traceReportTime = t.reportTime !== false;
  } catch (e) {
    /* ignore */
  }
  dialog.title = '编辑活动';
  dialog.visible = true;
}
function buildPayload() {
  const rewardRule =
    form.rewardType === 'fixed'
      ? { type: 'fixed', amountFen: Math.round(form.amountYuan * 100) }
      : { type: 'random', minFen: Math.round(form.minYuan * 100), maxFen: Math.round(form.maxYuan * 100) };
  return {
    name: form.name,
    claimEnabled: form.claimEnabled ? '1' : '0',
    claimStartTime: form.claimEnabled ? form.timeRange?.[0] || null : null,
    claimEndTime: form.claimEnabled ? form.timeRange?.[1] || null : null,
    rewardRule: form.claimEnabled ? JSON.stringify(rewardRule) : null,
    perUserLimit: form.perUserLimit,
    budgetLimitFen: Math.round(form.budgetYuan * 100),
    merchantScope: form.merchantIds.length ? form.merchantIds.join(',') : null,
    traceConfig: JSON.stringify({ brand: form.traceBrand, merchant: form.traceMerchant, store: form.traceStore, reportTime: form.traceReportTime }),
    remark: form.remark
  };
}

function parseMerchantScope(value?: string): number[] {
  return String(value || '')
    .replace(/[\[\]"]/g, '')
    .split(/[,，]/)
    .map((item) => Number(item.trim()))
    .filter((item) => Number.isInteger(item) && item > 0);
}

async function loadRuleConfig() {
  try {
    const res: any = await getQrcodeActivityRuleConfig();
    minRedpackFen.value = res.data?.minRedpackFen || 100;
  } catch (e) {
    minRedpackFen.value = 100;
  }
}

async function submitForm() {
  await formRef.value?.validate();
  if (form.claimEnabled) {
    const minimumFen = minRedpackFen.value;
    const rewardMinFen = form.rewardType === 'fixed' ? Math.round(form.amountYuan * 100) : Math.round(form.minYuan * 100);
    if (rewardMinFen < minimumFen) {
      ElMessage.warning(`红包金额不能低于 ${(minimumFen / 100).toFixed(2)} 元`);
      return;
    }
    if (form.rewardType === 'random' && Math.round(form.maxYuan * 100) < rewardMinFen) {
      ElMessage.warning('随机红包上限不能低于下限');
      return;
    }
  }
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
    loadActivityOptions();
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

async function handleGenerate(row: any) {
  const existing: any = await pageQrcodeBatch({ activityId: row.id, pageNum: 1, pageSize: 1 });
  if ((existing.total || 0) > 0) {
    ElMessage.warning('该活动已有批次；继续生产请新建下一批活动');
    return;
  }
  generateDialog.activityId = row.id;
  generateDialog.activityName = row.name;
  generateDialog.visible = true;
}

function handleGenerated() {
  getList();
  if (batchDrawer.visible && batchDrawer.activityId === generateDialog.activityId) {
    getBatchList();
  }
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
  proxy?.$download.zip(qrcodeZipUrl(row.id), `活码QR-${row.batchName}.zip`);
}
function handleExportCodes(row: any) {
  proxy?.$download.zip(qrcodeExportUrl(row.id), `码值-${row.batchName}.xlsx`);
}

function handlePrint(row: any) {
  printDialog.batch = row;
  printDialog.visible = true;
}

function handleManageTemplates() {
  printDialog.visible = false;
  templateDialogVisible.value = true;
}

async function loadActivityOptions() {
  const res: any = await pageQrcodeActivity({ pageNum: 1, pageSize: 200 });
  activityOptions.value = res.rows || [];
}

async function loadOrganizationOptions() {
  const [merchantRes, storeRes]: any[] = await Promise.all([
    listMerchant({ pageNum: 1, pageSize: 500, status: '0' }),
    listStore({ pageNum: 1, pageSize: 1000, status: '0' })
  ]);
  merchantOptions.value = merchantRes.rows || [];
  storeOptions.value = storeRes.rows || [];
}

onMounted(() => {
  getList();
  loadActivityOptions();
  loadOrganizationOptions();
  loadRuleConfig();
});
</script>

<style scoped>
.record-header {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.record-header-hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  font-weight: 400;
}
</style>
