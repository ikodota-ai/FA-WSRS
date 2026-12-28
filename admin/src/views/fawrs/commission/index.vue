<template>
  <div class="p-2 commission-page">
    <el-tabs v-model="activeTab" @tab-change="handleTabChange">
      <el-tab-pane label="佣金台账" name="records">
        <el-card shadow="never" class="filter-card">
          <el-form :model="recordQuery" :inline="true" @submit.prevent>
            <el-form-item label="店员">
              <el-select v-model="recordQuery.salespersonId" clearable filterable placeholder="全部店员" style="width: 160px">
                <el-option v-for="staff in staffOptions" :key="staff.id" :label="staff.name" :value="staff.id" />
              </el-select>
            </el-form-item>
            <el-form-item label="状态">
              <el-select v-model="recordQuery.status" clearable placeholder="全部状态" style="width: 140px">
                <el-option v-for="(label, value) in commissionStatusOptions" :key="value" :label="label" :value="value" />
              </el-select>
            </el-form-item>
            <el-form-item label="关键词">
              <el-input v-model="recordQuery.keyword" clearable placeholder="单号 / 溯源码 / 货号" style="width: 200px" @keyup.enter="searchRecords" />
            </el-form-item>
            <el-form-item label="上报日期">
              <el-date-picker v-model="recordDates" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始" end-placeholder="结束" style="width: 240px" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" icon="Search" @click="searchRecords">搜索</el-button>
              <el-button icon="Refresh" @click="resetRecords">重置</el-button>
              <el-button v-hasPermi="['fawrs:commission:export']" icon="Download" @click="exportRecords">导出</el-button>
            </el-form-item>
          </el-form>
        </el-card>

        <el-card shadow="never">
          <div class="toolbar">
            <div class="selection-summary">
              已选 <strong>{{ selectedRecords.length }}</strong> 条，合计
              <strong>¥{{ fenToYuan(selectedAmount) }}</strong>
              <span v-if="selectedStaffName" class="muted"> · {{ selectedStaffName }}</span>
            </div>
            <el-button
              v-hasPermi="['fawrs:commission:payout']"
              type="primary"
              :disabled="!selectedRecords.length"
              @click="openPayout"
            >发起付款</el-button>
          </div>
          <el-table v-loading="recordLoading" :data="recordRows" border row-key="id" @selection-change="onSelectionChange">
            <el-table-column type="selection" width="48" :selectable="canSelectRecord" />
            <el-table-column label="店员 / 门店" min-width="150">
              <template #default="{ row }">
                <div class="main-text">{{ row.salespersonName || `#${row.salespersonId}` }}</div>
                <div class="sub-text">{{ row.storeName || row.merchantName || '—' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="销售单 / 溯源码" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">
                <div>{{ row.orderNo || `#${row.orderId}` }}</div>
                <div class="sub-text">{{ row.uniqueValue || '历史按数量上报' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="商品" min-width="200" show-overflow-tooltip>
              <template #default="{ row }">
                <div>{{ row.productName || row.productCode || '—' }}</div>
                <div class="sub-text">{{ [row.productCode, row.colorName, row.sizeName].filter(Boolean).join(' / ') }}</div>
              </template>
            </el-table-column>
            <el-table-column label="吊牌价" width="100" align="right">
              <template #default="{ row }">¥{{ Number(row.tagPrice || 0).toFixed(2) }}</template>
            </el-table-column>
            <el-table-column label="比例 / 佣金" width="120" align="right">
              <template #default="{ row }">
                <div>{{ row.rate }}%</div>
                <div class="commission-amount">¥{{ fenToYuan(row.amountFen) }}</div>
              </template>
            </el-table-column>
            <el-table-column label="已抵扣" width="100" align="right">
              <template #default="{ row }">¥{{ fenToYuan(row.deductedFen) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="110" align="center">
              <template #default="{ row }">
                <el-tag :type="statusTagType(row.status)" effect="plain">{{ commissionStatusText(row.status) }}</el-tag>
                <div v-if="row.statusReason" class="sub-text reason" :title="row.statusReason">{{ row.statusReason }}</div>
              </template>
            </el-table-column>
            <el-table-column label="预计结算" width="165">
              <template #default="{ row }">{{ row.expectedSettleTime || '—' }}</template>
            </el-table-column>
            <el-table-column label="上报时间" prop="createTime" width="165" />
          </el-table>
          <pagination v-show="recordTotal > 0" v-model:page="recordQuery.pageNum" v-model:limit="recordQuery.pageSize" :total="recordTotal" @pagination="loadRecords" />
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="追回管理" name="recoveries">
        <el-card shadow="never" class="filter-card">
          <el-form :inline="true" @submit.prevent>
            <el-form-item label="店员">
              <el-select v-model="recoveryQuery.salespersonId" clearable filterable placeholder="全部店员" style="width: 160px">
                <el-option v-for="staff in staffOptions" :key="staff.id" :label="staff.name" :value="staff.id" />
              </el-select>
            </el-form-item>
            <el-form-item label="状态">
              <el-select v-model="recoveryQuery.status" clearable placeholder="全部状态" style="width: 140px">
                <el-option label="待追回" value="OPEN" />
                <el-option label="部分追回" value="PARTIAL" />
                <el-option label="已结清" value="SETTLED" />
              </el-select>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" icon="Search" @click="searchRecoveries">搜索</el-button>
              <el-button icon="Refresh" @click="resetRecoveries">重置</el-button>
            </el-form-item>
          </el-form>
        </el-card>
        <el-card shadow="never">
          <el-table v-loading="recoveryLoading" :data="recoveryRows" border>
            <el-table-column label="店员" min-width="130">
              <template #default="{ row }">{{ row.salespersonName || `#${row.salespersonId}` }}</template>
            </el-table-column>
            <el-table-column label="原佣金单" prop="commissionId" width="110" />
            <el-table-column label="应追回" width="120" align="right">
              <template #default="{ row }">¥{{ fenToYuan(row.amountFen) }}</template>
            </el-table-column>
            <el-table-column label="已追回" width="120" align="right">
              <template #default="{ row }">¥{{ fenToYuan(row.recoveredFen) }}</template>
            </el-table-column>
            <el-table-column label="待追回" width="120" align="right">
              <template #default="{ row }"><span class="danger-text">¥{{ fenToYuan(row.outstandingFen) }}</span></template>
            </el-table-column>
            <el-table-column label="状态" width="110" align="center">
              <template #default="{ row }">
                <el-tag :type="row.status === 'SETTLED' ? 'success' : 'danger'" effect="plain">{{ recoveryStatusText(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="创建时间" prop="createTime" width="170" />
            <el-table-column label="操作" width="150" fixed="right" align="center">
              <template #default="{ row }">
                <el-button v-if="row.outstandingFen > 0" v-hasPermi="['fawrs:commission:payout']" link type="primary" @click="openRecovery(row)">登记线下追回</el-button>
                <span v-else class="muted">已结清</span>
              </template>
            </el-table-column>
          </el-table>
          <pagination v-show="recoveryTotal > 0" v-model:page="recoveryQuery.pageNum" v-model:limit="recoveryQuery.pageSize" :total="recoveryTotal" @pagination="loadRecoveries" />
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="付款单" name="payouts">
        <el-card shadow="never" class="filter-card">
          <el-form :inline="true" @submit.prevent>
            <el-form-item label="店员">
              <el-select v-model="payoutQuery.salespersonId" clearable filterable placeholder="全部店员" style="width: 160px">
                <el-option v-for="staff in staffOptions" :key="staff.id" :label="staff.name" :value="staff.id" />
              </el-select>
            </el-form-item>
            <el-form-item label="渠道">
              <el-select v-model="payoutQuery.channel" clearable placeholder="全部渠道" style="width: 160px">
                <el-option v-for="(label, value) in channelOptions" :key="value" :label="label" :value="value" />
              </el-select>
            </el-form-item>
            <el-form-item label="状态">
              <el-select v-model="payoutQuery.status" clearable placeholder="全部状态" style="width: 140px">
                <el-option v-for="(label, value) in payoutStatusOptions" :key="value" :label="label" :value="value" />
              </el-select>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" icon="Search" @click="searchPayouts">搜索</el-button>
              <el-button icon="Refresh" @click="resetPayouts">重置</el-button>
            </el-form-item>
          </el-form>
        </el-card>
        <el-card shadow="never">
          <el-table v-loading="payoutLoading" :data="payoutRows" border>
            <el-table-column label="付款单号 / 请求号" min-width="210" show-overflow-tooltip>
              <template #default="{ row }">
                <div>{{ row.payoutNo }}</div>
                <div class="sub-text">{{ row.requestNo }}</div>
              </template>
            </el-table-column>
            <el-table-column label="店员" min-width="120">
              <template #default="{ row }">{{ row.salespersonName || `#${row.salespersonId}` }}</template>
            </el-table-column>
            <el-table-column label="渠道" width="140">
              <template #default="{ row }">{{ channelText(row.channel) }}</template>
            </el-table-column>
            <el-table-column label="金额" width="110" align="right">
              <template #default="{ row }">¥{{ fenToYuan(row.amountFen) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="110" align="center">
              <template #default="{ row }">
                <el-tag :type="payoutTagType(row.status)" effect="plain">{{ payoutStatusText(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="微信单号 / 失败原因" min-width="220" show-overflow-tooltip>
              <template #default="{ row }">
                <div>{{ row.channelOrderNo || row.transactionNo || '—' }}</div>
                <div v-if="row.failReason" class="sub-text danger-text" :title="row.failReason">{{ row.failCode }} · {{ row.failReason }}</div>
              </template>
            </el-table-column>
            <el-table-column label="发起 / 成功时间" width="170">
              <template #default="{ row }">{{ row.successTime || row.requestTime || row.createTime || '—' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="110" fixed="right" align="center">
              <template #default="{ row }">
                <el-button v-if="row.status === 'PROCESSING' || row.status === 'UNKNOWN'" v-hasPermi="['fawrs:commission:payout']" link type="primary" @click="syncPayout(row)">主动查询</el-button>
                <span v-else class="muted">—</span>
              </template>
            </el-table-column>
          </el-table>
          <pagination v-show="payoutTotal > 0" v-model:page="payoutQuery.pageNum" v-model:limit="payoutQuery.pageSize" :total="payoutTotal" @pagination="loadPayouts" />
        </el-card>
      </el-tab-pane>

      <el-tab-pane v-if="canConfig" label="佣金设置" name="config">
        <el-card v-loading="configLoading" shadow="never" class="config-card">
          <el-form :model="configForm" label-width="190px" style="max-width: 760px">
            <el-form-item label="启用店员佣金">
              <el-switch v-model="configForm.enabled" active-value="1" inactive-value="0" active-text="上报销售后按周期计提" />
            </el-form-item>
            <el-form-item label="佣金比例">
              <el-input-number v-model="configForm.rate" :min="0" :max="100" :precision="2" :step="0.5" />
              <span class="form-suffix">%（按每件商品实际成交金额计算）</span>
            </el-form-item>
            <el-form-item label="结算账期">
              <el-input-number v-model="configForm.settleDays" :min="0" :max="90" :precision="0" />
              <span class="form-suffix">天；退货会取消、冻结或生成追回</span>
            </el-form-item>
            <el-form-item label="允许付款渠道">
              <el-checkbox-group v-model="configForm.channels">
                <el-checkbox v-for="(label, value) in channelOptions" :key="value" :value="value">{{ label }}</el-checkbox>
              </el-checkbox-group>
            </el-form-item>
            <template v-if="configForm.channels.includes('WX_TRANSFER')">
              <el-form-item label="店员转账场景 ID">
                <el-input v-model="configForm.wxSceneId" maxlength="64" placeholder="必须使用店员佣金独立场景，不能复用顾客红包场景" />
              </el-form-item>
              <el-form-item label="场景报备信息 JSON">
                <el-input v-model="configForm.wxSceneReport" type="textarea" :rows="5" placeholder="可选；按微信商家转账场景要求填写" />
              </el-form-item>
              <el-alert type="info" :closable="false" show-icon title="收款店员需在企业小程序“我的佣金”中通过微信登录绑定收款身份；处理中或结果未知的付款单不会重复出款。" />
            </template>
            <el-form-item class="config-actions">
              <el-button type="primary" :loading="configSaving" @click="saveConfig">保存设置</el-button>
            </el-form-item>
          </el-form>
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="payoutDialog.visible" title="发起佣金付款" width="580px" :close-on-click-modal="false">
      <el-form label-width="120px">
        <el-form-item label="收款店员">{{ selectedStaffName || `#${payoutDialog.salespersonId}` }}</el-form-item>
        <el-form-item label="本次佣金">
          <span class="dialog-amount">¥{{ fenToYuan(selectedAmount) }}</span>
          <span class="muted">（{{ selectedRecords.length }} 条）</span>
        </el-form-item>
        <el-form-item label="可提现余额">¥{{ fenToYuan(payoutDialog.withdrawableFen) }}</el-form-item>
        <el-form-item label="付款渠道">
          <el-select v-model="payoutDialog.channel" style="width: 100%">
            <el-option v-for="channel in enabledChannels" :key="channel" :label="channelText(channel)" :value="channel" />
          </el-select>
        </el-form-item>
        <template v-if="payoutDialog.channel.startsWith('OFFLINE_')">
          <el-form-item label="微信/银行流水号">
            <el-input v-model="payoutDialog.transactionNo" placeholder="可选，便于对账" />
          </el-form-item>
          <el-form-item label="凭证图片 URL">
            <el-input v-model="payoutDialog.voucherUrl" placeholder="可选，粘贴 OSS 图片地址" />
          </el-form-item>
        </template>
        <el-form-item label="备注">
          <el-input v-model="payoutDialog.remark" type="textarea" :rows="2" placeholder="可选" />
        </el-form-item>
        <el-alert v-if="payoutDialog.channel === 'WX_TRANSFER'" type="warning" :closable="false" show-icon title="提交后将调用微信商家转账。若返回处理中或结果未知，请勿更换渠道或重复发起，先在付款单中主动查询。" />
      </el-form>
      <template #footer>
        <el-button @click="payoutDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="payoutDialog.submitting" @click="submitPayout">确认付款</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="recoveryDialog.visible" title="登记线下追回" width="520px" :close-on-click-modal="false">
      <el-form label-width="110px">
        <el-form-item label="待追回金额">¥{{ fenToYuan(recoveryDialog.outstandingFen) }}</el-form-item>
        <el-form-item label="本次收回金额">
          <el-input v-model="recoveryDialog.amountYuan" placeholder="最多为待追回金额" />
        </el-form-item>
        <el-form-item label="收款流水号">
          <el-input v-model="recoveryDialog.transactionNo" placeholder="可选" />
        </el-form-item>
        <el-form-item label="凭证 URL">
          <el-input v-model="recoveryDialog.voucherUrl" placeholder="可选，粘贴 OSS 图片地址" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="recoveryDialog.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="recoveryDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="recoveryDialog.submitting" @click="submitRecovery">确认登记</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsCommission" lang="ts">
import { computed, getCurrentInstance, onMounted, reactive, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { checkPermi } from '@/utils/permission';
import {
  createOfflinePayout,
  createOfflineRecovery,
  createWxPayout,
  getCommissionBalance,
  getCommissionConfig,
  listCommissionPayouts,
  listCommissionRecords,
  listCommissionRecoveries,
  listCommissionStaffOptions,
  saveCommissionConfig,
  syncCommissionPayout,
  type CommissionPayoutVO,
  type CommissionRecordVO,
  type CommissionRecoveryVO,
  type StaffOptionVO
} from '@/api/fawrs/commission';
import {
  buildCommissionQuery,
  channelText,
  commissionStatusText,
  fenToYuan,
  payoutStatusText,
  recoveryStatusText,
  validateCommissionConfig,
  yuanToFen
} from './commissionUtils';

const { proxy } = getCurrentInstance() as any;
const canConfig = checkPermi(['fawrs:commission:config']);

const activeTab = ref('records');
const staffOptions = ref<StaffOptionVO[]>([]);
const commissionStatusOptions = {
  PENDING: '待结算',
  AVAILABLE: '可付款',
  FROZEN: '风控冻结',
  PAYING: '付款处理中',
  PAID: '已付款',
  CANCELLED: '已取消'
};
const payoutStatusOptions = {
  CREATED: '待发送',
  PROCESSING: '处理中',
  UNKNOWN: '结果未知',
  SUCCESS: '成功',
  FAILED: '失败'
};
const channelOptions = {
  WX_TRANSFER: '微信商家转账',
  OFFLINE_WECHAT: '线下微信',
  OFFLINE_ALIPAY: '线下支付宝',
  OFFLINE_BANK: '线下银行',
  OFFLINE_CASH: '线下现金'
};

const recordLoading = ref(false);
const recordRows = ref<CommissionRecordVO[]>([]);
const recordTotal = ref(0);
const recordDates = ref<[string, string] | null>(null);
const recordQuery = reactive({ pageNum: 1, pageSize: 10, salespersonId: undefined as number | undefined, status: '', keyword: '' });
const selectedRecords = ref<CommissionRecordVO[]>([]);
const selectedAmount = computed(() => selectedRecords.value.reduce((sum, row) => sum + Math.max(0, row.amountFen - (row.deductedFen || 0)), 0));
const selectedStaffName = computed(() => selectedRecords.value[0]?.salespersonName || '');

const recoveryLoading = ref(false);
const recoveryRows = ref<CommissionRecoveryVO[]>([]);
const recoveryTotal = ref(0);
const recoveryQuery = reactive({ pageNum: 1, pageSize: 10, salespersonId: undefined as number | undefined, status: '' });

const payoutLoading = ref(false);
const payoutRows = ref<CommissionPayoutVO[]>([]);
const payoutTotal = ref(0);
const payoutQuery = reactive({ pageNum: 1, pageSize: 10, salespersonId: undefined as number | undefined, channel: '', status: '' });

const configLoading = ref(false);
const configSaving = ref(false);
const configForm = reactive<any>({ enabled: '0', rate: 5, settleDays: 7, channels: ['OFFLINE_WECHAT'], wxSceneId: '', wxSceneReport: '' });
const enabledChannels = computed(() => configForm.channels?.length ? configForm.channels : ['OFFLINE_WECHAT']);

const payoutDialog = reactive({
  visible: false,
  submitting: false,
  salespersonId: 0,
  withdrawableFen: 0,
  channel: 'OFFLINE_WECHAT',
  requestNo: '',
  transactionNo: '',
  voucherUrl: '',
  remark: ''
});

const recoveryDialog = reactive({
  visible: false,
  submitting: false,
  id: 0,
  outstandingFen: 0,
  amountYuan: '',
  requestNo: '',
  transactionNo: '',
  voucherUrl: '',
  remark: ''
});

function canSelectRecord(row: CommissionRecordVO) {
  return row.status === 'AVAILABLE' && row.amountFen - (row.deductedFen || 0) > 0;
}

function onSelectionChange(rows: CommissionRecordVO[]) {
  selectedRecords.value = rows;
}

async function loadStaffOptions() {
  const { data } = await listCommissionStaffOptions();
  staffOptions.value = data || [];
}

async function loadRecords() {
  recordLoading.value = true;
  try {
    const res: any = await listCommissionRecords(buildCommissionQuery({
      ...recordQuery,
      startDate: recordDates.value?.[0],
      endDate: recordDates.value?.[1]
    }));
    recordRows.value = res.rows || [];
    recordTotal.value = res.total || 0;
  } finally {
    recordLoading.value = false;
  }
}

function searchRecords() {
  recordQuery.pageNum = 1;
  loadRecords();
}

function resetRecords() {
  recordQuery.salespersonId = undefined;
  recordQuery.status = '';
  recordQuery.keyword = '';
  recordDates.value = null;
  searchRecords();
}

function exportRecords() {
  proxy?.download('fawrs/commission/export', buildCommissionQuery({
    ...recordQuery,
    startDate: recordDates.value?.[0],
    endDate: recordDates.value?.[1]
  }), `店员佣金台账_${new Date().toISOString().slice(0, 10)}.xlsx`);
}

async function loadRecoveries() {
  recoveryLoading.value = true;
  try {
    const res: any = await listCommissionRecoveries(buildCommissionQuery(recoveryQuery));
    recoveryRows.value = res.rows || [];
    recoveryTotal.value = res.total || 0;
  } finally {
    recoveryLoading.value = false;
  }
}

function searchRecoveries() {
  recoveryQuery.pageNum = 1;
  loadRecoveries();
}

function resetRecoveries() {
  recoveryQuery.salespersonId = undefined;
  recoveryQuery.status = '';
  searchRecoveries();
}

async function loadPayouts() {
  payoutLoading.value = true;
  try {
    const res: any = await listCommissionPayouts(buildCommissionQuery(payoutQuery));
    payoutRows.value = res.rows || [];
    payoutTotal.value = res.total || 0;
  } finally {
    payoutLoading.value = false;
  }
}

function searchPayouts() {
  payoutQuery.pageNum = 1;
  loadPayouts();
}

function resetPayouts() {
  payoutQuery.salespersonId = undefined;
  payoutQuery.channel = '';
  payoutQuery.status = '';
  searchPayouts();
}

async function loadConfig() {
  configLoading.value = true;
  try {
    const { data } = await getCommissionConfig();
    Object.assign(configForm, data);
    configForm.channels = (data.channels || 'OFFLINE_WECHAT').split(',').filter(Boolean);
  } finally {
    configLoading.value = false;
  }
}

async function saveConfig() {
  const error = validateCommissionConfig(configForm);
  if (error) {
    ElMessage.warning(error);
    return;
  }
  configSaving.value = true;
  try {
    await saveCommissionConfig({ ...configForm, channels: configForm.channels.join(',') });
    ElMessage.success('佣金设置已保存');
    await loadConfig();
  } finally {
    configSaving.value = false;
  }
}

async function openPayout() {
  const staffIds = new Set(selectedRecords.value.map((row) => row.salespersonId));
  if (staffIds.size !== 1) {
    ElMessage.warning('一次只能为同一位店员发起付款');
    return;
  }
  if (!configForm.channels?.length) await loadConfig();
  payoutDialog.salespersonId = selectedRecords.value[0].salespersonId;
  payoutDialog.channel = enabledChannels.value[0];
  payoutDialog.requestNo = makeRequestNo('PAY');
  payoutDialog.transactionNo = '';
  payoutDialog.voucherUrl = '';
  payoutDialog.remark = '';
  payoutDialog.withdrawableFen = selectedAmount.value;
  payoutDialog.visible = true;
  const { data } = await getCommissionBalance(payoutDialog.salespersonId);
  payoutDialog.withdrawableFen = data?.withdrawableFen ?? selectedAmount.value;
}

async function submitPayout() {
  const requestNo = payoutDialog.requestNo || makeRequestNo('PAY');
  payoutDialog.submitting = true;
  try {
    const body = {
      salespersonId: payoutDialog.salespersonId,
      commissionIds: selectedRecords.value.map((row) => row.id),
      channel: payoutDialog.channel,
      requestNo,
      transactionNo: payoutDialog.transactionNo || undefined,
      voucherUrl: payoutDialog.voucherUrl || undefined,
      remark: payoutDialog.remark || undefined
    };
    const res: any = payoutDialog.channel === 'WX_TRANSFER'
      ? await createWxPayout(body)
      : await createOfflinePayout(body);
    const order = res.data || res;
    if (order.status === 'SUCCESS') ElMessage.success('付款成功');
    else if (order.status === 'FAILED') ElMessage.error(order.failReason || '微信转账失败，佣金已恢复');
    else ElMessage.warning('付款已提交，结果处理中；请稍后在付款单中查询，不要重复发起');
    payoutDialog.visible = false;
    selectedRecords.value = [];
    await Promise.all([loadRecords(), loadPayouts()]);
  } finally {
    payoutDialog.submitting = false;
  }
}

async function syncPayout(row: CommissionPayoutVO) {
  const { data } = await syncCommissionPayout(row.id);
  if (data?.status === 'SUCCESS') ElMessage.success('微信已确认付款成功');
  else if (data?.status === 'FAILED') ElMessage.warning(data.failReason || '微信已确认失败，佣金已恢复');
  else ElMessage.info(`当前状态：${payoutStatusText(data?.status)}，请稍后继续查询`);
  await Promise.all([loadPayouts(), loadRecords()]);
}

function openRecovery(row: CommissionRecoveryVO) {
  recoveryDialog.id = row.id;
  recoveryDialog.outstandingFen = row.outstandingFen;
  recoveryDialog.amountYuan = fenToYuan(row.outstandingFen);
  recoveryDialog.requestNo = makeRequestNo('REC');
  recoveryDialog.transactionNo = '';
  recoveryDialog.voucherUrl = '';
  recoveryDialog.remark = '';
  recoveryDialog.visible = true;
}

async function submitRecovery() {
  const amountFen = yuanToFen(recoveryDialog.amountYuan);
  if (amountFen === null || amountFen <= 0 || amountFen > recoveryDialog.outstandingFen) {
    ElMessage.warning('请输入大于 0 且不超过待追回金额的有效金额');
    return;
  }
  recoveryDialog.submitting = true;
  try {
    await createOfflineRecovery(recoveryDialog.id, {
      amountFen,
      requestNo: recoveryDialog.requestNo,
      transactionNo: recoveryDialog.transactionNo || undefined,
      voucherUrl: recoveryDialog.voucherUrl || undefined,
      remark: recoveryDialog.remark || undefined
    });
    ElMessage.success('追回登记成功，将优先抵扣该店员后续可付款佣金');
    recoveryDialog.visible = false;
    await loadRecoveries();
  } finally {
    recoveryDialog.submitting = false;
  }
}

function makeRequestNo(prefix: string) {
  return `${prefix}${Date.now()}${Math.floor(Math.random() * 1000)}`;
}

function handleTabChange(name: string | number) {
  if (name === 'recoveries' && !recoveryRows.value.length) loadRecoveries();
  if (name === 'payouts' && !payoutRows.value.length) loadPayouts();
  if (name === 'config' && canConfig) loadConfig();
}

function statusTagType(status: string): any {
  if (status === 'AVAILABLE' || status === 'PAID') return 'success';
  if (status === 'FROZEN' || status === 'CANCELLED') return 'danger';
  if (status === 'PAYING') return 'warning';
  return 'info';
}

function payoutTagType(status: string): any {
  if (status === 'SUCCESS') return 'success';
  if (status === 'FAILED') return 'danger';
  if (status === 'UNKNOWN' || status === 'PROCESSING') return 'warning';
  return 'info';
}

onMounted(async () => {
  await Promise.all([loadStaffOptions(), loadRecords(), loadConfig()]);
});
</script>

<style scoped>
.filter-card { margin-bottom: 12px; }
.toolbar { display: flex; align-items: center; justify-content: space-between; margin-bottom: 14px; }
.selection-summary { font-size: 14px; color: #606266; }
.main-text { font-weight: 600; color: #303133; }
.sub-text { margin-top: 3px; font-size: 12px; color: #909399; line-height: 1.4; }
.reason { max-width: 120px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.commission-amount { color: #e6a23c; font-weight: 600; }
.danger-text { color: #f56c6c; }
.muted { color: #909399; font-size: 12px; }
.form-suffix { margin-left: 12px; color: #909399; font-size: 13px; }
.config-card { min-height: 420px; }
.config-actions { margin-top: 24px; }
.dialog-amount { color: #e6a23c; font-size: 22px; font-weight: 700; }
</style>
