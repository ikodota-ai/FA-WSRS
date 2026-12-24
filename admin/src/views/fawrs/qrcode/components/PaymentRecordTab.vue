<template>
  <div>
    <el-alert type="warning" :closable="false" show-icon class="mb-2">
      <template #title> “结果待确认”表示微信尚未给出明确结果，请先同步原商户单号；系统不会换单或重复付款。只有明确失败才会释放预算和码锁。 </template>
    </el-alert>

    <el-form :inline="true" class="record-filters">
      <el-form-item label="活动">
        <el-select v-model="queryParams.activityId" placeholder="全部活动" clearable filterable style="width: 170px">
          <el-option v-for="item in activityOptions" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="queryParams.status" placeholder="全部状态" clearable style="width: 140px">
          <el-option label="发放中" value="PROCESSING" />
          <el-option label="结果待确认" value="UNKNOWN" />
          <el-option label="已发放" value="SUCCESS" />
          <el-option label="发放失败" value="FAILED" />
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
      <el-form-item label="创建时间">
        <el-date-picker
          v-model="dateRange"
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          value-format="YYYY-MM-DD HH:mm:ss"
          style="width: 330px"
        />
      </el-form-item>
      <el-form-item label="关键字">
        <el-input
          v-model="queryParams.keyword"
          placeholder="溯源码 / 商户单号 / 通道单号 / 联系人"
          clearable
          style="width: 250px"
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
        <el-button icon="Refresh" @click="resetQuery">重置</el-button>
        <el-button v-hasPermi="['fawrs:qrcode:export']" type="success" plain icon="Download" @click="handleExport">导出对账</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="rows" border size="small">
      <el-table-column label="创建时间" prop="createTime" width="165" />
      <el-table-column label="溯源码" prop="traceCode" min-width="160" show-overflow-tooltip />
      <el-table-column label="活动" prop="activityName" min-width="130" show-overflow-tooltip />
      <el-table-column label="金额（元）" width="100" align="right">
        <template #default="scope">{{ fenToYuan(scope.row.amountFen) }}</template>
      </el-table-column>
      <el-table-column label="奖项" prop="prizeName" min-width="120" show-overflow-tooltip>
        <template #default="scope">{{ scope.row.prizeName || '-' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="116" align="center">
        <template #default="scope">
          <el-tag :type="paymentStatusType(scope.row.status)" size="small">
            {{ scope.row.statusText || paymentStatusText(scope.row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="商户单号 / 通道单号" min-width="210" show-overflow-tooltip>
        <template #default="scope">
          <div class="mono-text">{{ scope.row.mchBillNo || '-' }}</div>
          <div class="record-subtext">{{ scope.row.channelOrderNo || '-' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="通道 / 渠道状态" min-width="180" show-overflow-tooltip>
        <template #default="scope">
          <div>{{ channelText(scope.row.channel) }}<span v-if="scope.row.transferMode"> · {{ transferModeText(scope.row.transferMode) }}</span></div>
          <div class="record-subtext">{{ scope.row.channelStatus || '-' }}</div>
          <div v-if="scope.row.packageInfoPresent" class="record-subtext">确认收款 package 已生成</div>
          <div v-if="scope.row.appid" class="record-subtext mono-text">{{ scope.row.appid }}</div>
        </template>
      </el-table-column>
      <el-table-column label="失败码 / 原因" min-width="180" show-overflow-tooltip>
        <template #default="scope">
          <div v-if="scope.row.failCode">{{ scope.row.failCode }}</div>
          <div class="record-subtext">{{ scope.row.failReason || '-' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="查询 / 下次查询" width="165">
        <template #default="scope">
          <div>第 {{ scope.row.queryCount || 0 }} 次</div>
          <div class="record-subtext">{{ scope.row.nextQueryTime || (isTerminal(scope.row.status) ? '已结束' : '-') }}</div>
        </template>
      </el-table-column>
      <el-table-column label="商家 / 门店" min-width="155" show-overflow-tooltip>
        <template #default="scope">
          <div>{{ scope.row.merchantName || '-' }}</div>
          <div class="record-subtext">{{ scope.row.storeName || '-' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="172" align="center" fixed="right">
        <template #default="scope">
          <el-button
            v-if="!isTerminal(scope.row.status)"
            v-hasPermi="['fawrs:qrcode:edit']"
            link
            type="primary"
            :loading="syncingId === scope.row.id"
            @click="handleSync(scope.row)"
            >同步结果</el-button
          >
          <span v-else class="record-subtext">{{ scope.row.successTime || '已完结' }}</span>
          <el-button v-hasPermi="['fawrs:qrcode:identity']" link type="primary" class="identity-button" @click="openIdentity(scope.row.id)"
            >完整身份</el-button
          >
        </template>
      </el-table-column>
    </el-table>
    <pagination v-show="total > 0" v-model:page="queryParams.pageNum" v-model:limit="queryParams.pageSize" :total="total" @pagination="getList" />
    <CustomerIdentityDialog v-model="identityVisible" type="payment" :record-id="identityRecordId" />
  </div>
</template>

<script setup lang="ts">
import { computed, getCurrentInstance, onMounted, reactive, ref } from 'vue';
import { ElMessage } from 'element-plus';
import {
  pagePaymentRecords,
  paymentRecordExportUrl,
  QrcodePaymentRecord,
  QrcodePaymentRecordQuery,
  syncPaymentRecord
} from '@/api/fawrs/qrcodeRecord';
import CustomerIdentityDialog from './CustomerIdentityDialog.vue';

const props = defineProps<{
  activityOptions: { id: number; name: string }[];
  merchantOptions: any[];
  storeOptions: any[];
}>();

const { proxy } = getCurrentInstance() as any;
const loading = ref(false);
const syncingId = ref<number>();
const rows = ref<QrcodePaymentRecord[]>([]);
const total = ref(0);
const identityVisible = ref(false);
const identityRecordId = ref<number>();
const dateRange = ref<string[] | null>([]);
const queryParams = reactive<{
  pageNum: number;
  pageSize: number;
  activityId?: number;
  status?: string;
  merchantId?: number;
  storeId?: number;
  keyword?: string;
}>({ pageNum: 1, pageSize: 10 });

const filteredStores = computed(() => props.storeOptions.filter((store) => !queryParams.merchantId || store.merchantId === queryParams.merchantId));

function buildFilters(): QrcodePaymentRecordQuery {
  return {
    activityId: queryParams.activityId,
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
    const res: any = await pagePaymentRecords({
      ...buildFilters(),
      pageNum: queryParams.pageNum,
      pageSize: queryParams.pageSize
    });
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
  queryParams.status = undefined;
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
  proxy?.$download.zip(paymentRecordExportUrl(buildFilters()), `发放对账记录-${Date.now()}.xlsx`);
}

function openIdentity(recordId: number) {
  identityRecordId.value = recordId;
  identityVisible.value = true;
}

async function handleSync(row: QrcodePaymentRecord) {
  syncingId.value = row.id;
  try {
    const res: any = await syncPaymentRecord(row.id);
    ElMessage.success(`同步完成：${res.data?.statusText || paymentStatusText(res.data?.status)}`);
    await getList();
  } finally {
    syncingId.value = undefined;
  }
}

function isTerminal(status: string) {
  return status === 'SUCCESS' || status === 'FAILED';
}

function fenToYuan(fen?: number) {
  return fen == null ? '-' : (fen / 100).toFixed(2);
}

function paymentStatusText(status: string) {
  const labels: Record<string, string> = {
    SUCCESS: '已发放',
    FAILED: '发放失败',
    PROCESSING: '发放中',
    UNKNOWN: '结果待确认'
  };
  return labels[status] || status || '-';
}

function paymentStatusType(status: string) {
  if (status === 'SUCCESS') return 'success';
  if (status === 'FAILED') return 'danger';
  if (status === 'PROCESSING') return 'primary';
  return 'warning';
}

function channelText(channel: string) {
  if (channel === 'wx_transfer') return '新版商家转账';
  if (channel === 'wework_redpack') return '旧企微红包';
  if (channel === 'mock') return 'Mock';
  return channel || '-';
}

function transferModeText(mode: string) {
  if (mode === 'auto') return '免确认授权';
  if (mode === 'confirm') return '逐笔确认';
  return mode;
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

.mono-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
}
</style>
