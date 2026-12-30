<template>
  <div class="p-2">
    <el-card shadow="hover" class="mb-[10px]">
      <el-form :model="queryParams" :inline="true">
        <el-form-item label="门店">
          <el-select v-model="queryParams.storeId" placeholder="全部" clearable filterable style="width: 180px">
            <el-option v-for="store in storeOptions" :key="store.id" :label="store.name" :value="store.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="渠道">
          <el-select v-model="queryParams.businessChannel" placeholder="全部渠道" clearable style="width: 140px">
            <el-option label="门店销售" value="STORE" />
            <el-option label="仓库发货" value="WAREHOUSE" />
            <el-option label="商城销售" value="MALL" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="queryParams.status" placeholder="全部" clearable style="width: 140px">
            <el-option label="已提交" value="submitted" />
            <el-option label="部分退货" value="partial_returned" />
            <el-option label="已作废" value="voided" />
          </el-select>
        </el-form-item>
        <el-form-item label="业务日期">
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 240px"
          />
        </el-form-item>
        <el-form-item label="单号">
          <el-input v-model="queryParams.keyword" placeholder="销售单号/外部订单号" clearable @keyup.enter="handleQuery" />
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
            <el-button type="primary" plain icon="ShoppingCart" @click="goMallOrders">
              前往商城履约
            </el-button>
          </el-col>
        </el-row>
      </template>
      <el-table v-loading="loading" :data="saleList">
        <el-table-column label="单号" prop="orderNo" width="180" />
        <el-table-column label="外部订单号" prop="externalOrderNo" width="170" :show-overflow-tooltip="true" />
        <el-table-column label="商家" width="140" :show-overflow-tooltip="true">
          <template #default="scope">{{ merchantLabel(scope.row) }}</template>
        </el-table-column>
        <el-table-column label="门店/仓库" width="150" :show-overflow-tooltip="true">
          <template #default="scope">{{ storeName(scope.row.storeId) }}</template>
        </el-table-column>
        <el-table-column label="渠道" width="105" align="center">
          <template #default="scope">
            <el-tag :type="scope.row.businessChannel === 'WAREHOUSE' ? 'warning' : 'info'" effect="plain">
              {{ channelLabel(scope.row.businessChannel) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作人" prop="reportOperatorName" width="110" show-overflow-tooltip>
          <template #default="scope">{{ scope.row.reportOperatorName || '—' }}</template>
        </el-table-column>
        <el-table-column label="业务日期" prop="bizDate" width="110" align="center" />
        <el-table-column label="件数" prop="totalQty" width="80" align="right" />
        <el-table-column label="金额" prop="totalAmount" width="110" align="right" />
        <el-table-column label="来源" prop="source" width="90" align="center">
          <template #default="scope">
            <el-tag :type="saleSourceTagType(scope.row.source)">
              {{ saleSourceLabel(scope.row.source) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" prop="status" width="100" align="center">
          <template #default="scope">
            <el-tag :type="statusTagType(scope.row.status)">{{ statusLabel(scope.row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="ERP" prop="erpSyncStatus" width="100" align="center">
          <template #default="scope">
            <el-tag :type="erpTagType(scope.row.erpSyncStatus)" effect="plain">{{ erpLabel(scope.row.erpSyncStatus) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" prop="createTime" width="170" />
        <el-table-column label="操作" width="90" align="center" fixed="right">
          <template #default="scope">
            <el-button link type="primary" icon="View" @click="handleDetail(scope.row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>
      <pagination
        v-if="total > 0"
        v-model:total="total"
        v-model:page="queryParams.pageNum"
        v-model:limit="queryParams.pageSize"
        @pagination="getList"
      />
    </el-card>

    <el-drawer v-model="drawer.visible" title="销售单详情" size="660px">
      <div v-loading="drawer.loading">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="单号" :span="2">{{ detail.order?.orderNo }}</el-descriptions-item>
          <el-descriptions-item label="商家">{{ detail.merchantName || merchantLabel(detail.order) }}</el-descriptions-item>
          <el-descriptions-item label="门店/仓库">{{ detail.warehouseName || detail.storeName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="渠道">{{ channelLabel(detail.order?.businessChannel) }}</el-descriptions-item>
          <el-descriptions-item label="操作人">{{ detail.operatorName || detail.order?.reportOperatorName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="业务日期">{{ detail.order?.bizDate }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="statusTagType(detail.order?.status)">{{ statusLabel(detail.order?.status) }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="来源">{{ saleSourceLabel(detail.order?.source) }}</el-descriptions-item>
          <el-descriptions-item label="总件数">{{ detail.order?.totalQty }}</el-descriptions-item>
          <el-descriptions-item label="总金额">¥{{ detail.order?.totalAmount }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.order?.externalOrderNo" label="外部订单号">
            {{ detail.order.externalOrderNo }}
          </el-descriptions-item>
          <el-descriptions-item v-if="detail.order?.externalSaleTime" label="外部销售时间">
            {{ detail.order.externalSaleTime }}
          </el-descriptions-item>
          <el-descriptions-item label="营业员" :span="2">
            <template v-if="detail.salespersons?.length">
              <el-tag v-for="sp in detail.salespersons" :key="sp.id" effect="plain" class="mr-[6px]">
                {{ sp.salespersonName }}
              </el-tag>
            </template>
            <span v-else>-</span>
          </el-descriptions-item>
        </el-descriptions>
        <el-table :data="detail.items || []" border class="mt-[12px]">
          <el-table-column label="货号" prop="productCode" width="110" />
          <el-table-column label="款名" prop="productName" :show-overflow-tooltip="true" />
          <el-table-column label="颜色" prop="colorName" width="90" />
          <el-table-column label="尺码" prop="sizeName" width="80" />
          <el-table-column label="数量" prop="qty" width="70" align="right" />
          <el-table-column label="单价" prop="unitPrice" width="90" align="right" />
          <el-table-column label="金额" prop="amount" width="100" align="right" />
        </el-table>
      </div>
    </el-drawer>
  </div>
</template>

<script setup name="FawrsSale" lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { getSaleDetail, listSale } from '@/api/fawrs/sale';
import { listStore } from '@/api/fawrs/store';
import { listWarehouse } from '@/api/fawrs/warehouse';
import { listMerchant } from '@/api/fawrs/merchant';
import { MerchantVO, SaleDetail, SaleOrderVO, SaleQuery, StoreVO } from '@/api/fawrs/types';
import { WarehouseVO } from '@/api/fawrs/warehouseTypes';
import { saleSourceLabel, saleSourceTagType } from './mallSaleImportUtils';
import { warehouseChannelLabel, warehouseMerchantLabel } from '../warehouse/warehouseUtils';

const loading = ref(false);
const saleList = ref<SaleOrderVO[]>([]);
const total = ref(0);
const storeOptions = ref<StoreVO[]>([]);
const warehouseOptions = ref<WarehouseVO[]>([]);
const merchantOptions = ref<MerchantVO[]>([]);
const dateRange = ref<[string, string] | null>(null);
const route = useRoute();
const router = useRouter();
const defaultChannel = (route.query.channel as string) || 'STORE';

const queryParams = reactive<SaleQuery>({
  pageNum: 1,
  pageSize: 10,
  storeId: undefined,
  status: '',
  keyword: '',
  businessChannel: defaultChannel,
  startDate: undefined,
  endDate: undefined
});

const drawer = reactive({ visible: false, loading: false });
const detail = ref<Partial<SaleDetail>>({});

const STATUS_LABELS: Record<string, string> = {
  submitted: '已提交',
  partial_returned: '部分退货',
  voided: '已作废'
};

const ERP_LABELS: Record<string, string> = {
  none: '未推送',
  success: '已推送',
  failed: '推送失败'
};

function statusLabel(status?: string) {
  return STATUS_LABELS[status || ''] || status || '-';
}

function statusTagType(status?: string) {
  if (status === 'voided') return 'danger';
  if (status === 'partial_returned') return 'warning';
  return 'success';
}

function erpLabel(status?: string) {
  return ERP_LABELS[status || 'none'] || status || '-';
}

function erpTagType(status?: string) {
  if (status === 'success') return 'success';
  if (status === 'failed') return 'danger';
  return 'info';
}

function storeName(storeId?: number) {
  return (
    storeOptions.value.find((store) => store.id === storeId)?.name ||
    warehouseOptions.value.find((warehouse) => warehouse.id === storeId)?.name ||
    `#${storeId}`
  );
}

function channelLabel(channel?: string) {
  return warehouseChannelLabel(channel);
}

function merchantLabel(row?: SaleOrderVO) {
  if (!row) return '-';
  const merchantName =
    row.merchantName || merchantOptions.value.find((merchant) => merchant.id === row.merchantId)?.name;
  return warehouseMerchantLabel({ ...row, merchantName });
}

async function getList() {
  loading.value = true;
  queryParams.startDate = dateRange.value?.[0];
  queryParams.endDate = dateRange.value?.[1];
  try {
    const res = await listSale(queryParams);
    saleList.value = res.rows;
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
  queryParams.storeId = undefined;
  queryParams.status = '';
  queryParams.keyword = '';
  queryParams.businessChannel = defaultChannel;
  dateRange.value = null;
  handleQuery();
}

function goMallOrders() {
  void router.push('/fawrs/mall-order');
}

async function handleDetail(row: SaleOrderVO) {
  drawer.visible = true;
  drawer.loading = true;
  detail.value = {};
  try {
    const res = await getSaleDetail(row.id);
    detail.value = res.data;
  } finally {
    drawer.loading = false;
  }
}

async function loadStoreOptions() {
  const [storeRes, warehouseRes, merchantRes]: any[] = await Promise.all([
    listStore({ pageNum: 1, pageSize: 200, orgType: 'STORE' }),
    listWarehouse({ pageNum: 1, pageSize: 200 }),
    listMerchant({ pageNum: 1, pageSize: 200 })
  ]);
  storeOptions.value = storeRes.rows || [];
  warehouseOptions.value = warehouseRes.rows || [];
  merchantOptions.value = merchantRes.rows || [];
}

onMounted(() => {
  loadStoreOptions();
  getList();
});
</script>
