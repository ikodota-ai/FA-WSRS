<template>
  <div>
    <el-form :inline="true" class="record-filters">
      <el-form-item label="活动">
        <el-select v-model="queryParams.activityId" placeholder="全部活动" clearable filterable style="width: 170px">
          <el-option v-for="item in activityOptions" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="通道">
        <el-select v-model="queryParams.channel" placeholder="全部通道" clearable style="width: 150px">
          <el-option label="企业微信红包" value="wework_redpack" />
          <el-option label="微信商家转账" value="wx_transfer" />
          <el-option label="Mock" value="mock" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="queryParams.status" placeholder="全部状态" clearable style="width: 130px">
          <el-option label="成功" value="0" />
          <el-option label="失败" value="1" />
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
      <el-form-item label="领取时间">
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
          placeholder="溯源码 / 联系人 / 商户单号 / 失败原因"
          clearable
          style="width: 230px"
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
      <el-table-column label="领取时间" prop="time" width="165" />
      <el-table-column label="溯源码" prop="traceCode" min-width="165" show-overflow-tooltip />
      <el-table-column label="活动" prop="activityName" min-width="140" show-overflow-tooltip />
      <el-table-column label="外部联系人" prop="externalUseridMasked" min-width="150" show-overflow-tooltip />
      <el-table-column label="金额（元）" width="105" align="right">
        <template #default="scope">{{ fenToYuan(scope.row.amountFen) }}</template>
      </el-table-column>
      <el-table-column label="奖项" prop="prizeName" min-width="120" show-overflow-tooltip>
        <template #default="scope">{{ scope.row.prizeName || '-' }}</template>
      </el-table-column>
      <el-table-column label="通道" width="130">
        <template #default="scope">{{ channelText(scope.row.channel) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="120" align="center">
        <template #default="scope">
          <el-tag :type="claimStatusType(scope.row.status)" size="small">{{ claimStatusText(scope.row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="商户单号" prop="channelOrderNo" min-width="170" show-overflow-tooltip />
      <el-table-column label="商家 / 门店" min-width="160" show-overflow-tooltip>
        <template #default="scope">
          <div>{{ scope.row.merchantName || '-' }}</div>
          <div class="record-subtext">{{ scope.row.storeName || '-' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="失败原因" prop="failReason" min-width="180" show-overflow-tooltip />
      <el-table-column label="操作" width="104" align="center" fixed="right">
        <template #default="scope">
          <el-button v-hasPermi="['fawrs:qrcode:identity']" link type="primary" @click="openIdentity(scope.row.id)"
            >完整身份</el-button
          >
        </template>
      </el-table-column>
    </el-table>
    <pagination v-show="total > 0" v-model:page="queryParams.pageNum" v-model:limit="queryParams.pageSize" :total="total" @pagination="getList" />
    <CustomerIdentityDialog v-model="identityVisible" type="claim" :record-id="identityRecordId" />
  </div>
</template>

<script setup lang="ts">
import { computed, getCurrentInstance, onMounted, reactive, ref } from 'vue';
import { claimRecordExportUrl, pageClaimRecords, QrcodeClaimRecord, QrcodeClaimRecordQuery } from '@/api/fawrs/qrcodeRecord';
import CustomerIdentityDialog from './CustomerIdentityDialog.vue';

const props = defineProps<{
  activityOptions: { id: number; name: string }[];
  merchantOptions: any[];
  storeOptions: any[];
}>();

const { proxy } = getCurrentInstance() as any;
const loading = ref(false);
const rows = ref<QrcodeClaimRecord[]>([]);
const total = ref(0);
const identityVisible = ref(false);
const identityRecordId = ref<number>();
const dateRange = ref<string[] | null>([]);
const queryParams = reactive<{
  pageNum: number;
  pageSize: number;
  activityId?: number;
  channel?: string;
  status?: string;
  merchantId?: number;
  storeId?: number;
  keyword?: string;
}>({ pageNum: 1, pageSize: 10 });

const filteredStores = computed(() => props.storeOptions.filter((store) => !queryParams.merchantId || store.merchantId === queryParams.merchantId));

function buildFilters(): QrcodeClaimRecordQuery {
  return {
    activityId: queryParams.activityId,
    channel: queryParams.channel,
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
    const res: any = await pageClaimRecords({ ...buildFilters(), pageNum: queryParams.pageNum, pageSize: queryParams.pageSize });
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
  queryParams.channel = undefined;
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
  proxy?.$download.zip(claimRecordExportUrl(buildFilters()), `领取发放记录-${Date.now()}.xlsx`);
}

function openIdentity(recordId: number) {
  identityRecordId.value = recordId;
  identityVisible.value = true;
}

function fenToYuan(fen?: number) {
  return fen == null ? '-' : (fen / 100).toFixed(2);
}

function channelText(channel: string) {
  return { wework_redpack: '企业微信红包', wx_transfer: '微信商家转账', mock: 'Mock' }[channel] || channel;
}

function claimStatusText(status: string) {
  const labels: Record<string, string> = {
    '0': '成功',
    '1': '失败',
    SUCCESS: '发放成功',
    FAILED: '发放失败',
    PROCESSING: '发放处理中',
    UNKNOWN: '结果待确认'
  };
  return labels[status] || status;
}

function claimStatusType(status: string) {
  if (status === '0' || status === 'SUCCESS') return 'success';
  if (status === '1' || status === 'FAILED') return 'danger';
  if (status === 'PROCESSING') return 'primary';
  return 'warning';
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
