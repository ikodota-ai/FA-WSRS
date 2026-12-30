<template>
  <div class="p-2">
    <el-card shadow="hover" class="mb-[10px]">
      <el-form :inline="true">
        <el-form-item label="外部订单号">
          <el-input v-model="queryParams.keyword" placeholder="订单号/归属店员" clearable @keyup.enter="handleQuery" />
        </el-form-item>
        <el-form-item label="履约状态">
          <el-select v-model="queryParams.status" placeholder="全部" clearable style="width: 190px">
            <el-option v-for="item in statusOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
          <el-button icon="Refresh" @click="resetQuery">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="hover">
      <el-tabs v-model="activeTab" @tab-change="handleTabChange">
        <el-tab-pane label="履约订单" name="orders">
          <div class="mb-[12px] flex flex-wrap gap-[8px]">
            <el-button v-hasPermi="['fawrs:mallOrder:import']" type="success" icon="Upload" @click="chooseFile">导入商城订单</el-button>
            <el-button icon="Download" @click="downloadTemplate">下载导入模板</el-button>
            <el-button type="primary" plain @click="goMallSales">查看商城销售</el-button>
            <input ref="fileInputRef" class="hidden" type="file" accept=".xlsx,.xls" @change="handleFileChange" />
          </div>
          <el-alert type="info" :closable="false" class="mb-[12px]" title="导入只形成拣货依据，不计销量、不扣费；仓库扫码确认发货后才生成商城销售并激活溯源码。SHIPPED 仅表示本单 FA 溯源商品已发完。" />
          <el-table v-loading="loading" :data="orderRows" border>
            <el-table-column label="外部订单号" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">{{ row.order.externalOrderNo }}</template>
            </el-table-column>
            <el-table-column label="状态" width="180">
              <template #default="{ row }">
                <el-tag :type="mallStatusTagType(row.order.status)">{{ mallStatusLabel(row.order.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="归属门店" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.order.storeId || '企业直营/未指定' }}</template>
            </el-table-column>
            <el-table-column label="归属店员" min-width="120" show-overflow-tooltip>
              <template #default="{ row }">{{ row.order.salespersonName || '—' }}</template>
            </el-table-column>
            <el-table-column label="订购/已发" width="110" align="center">
              <template #default="{ row }">{{ row.orderedQty }} / {{ row.shippedQty }}</template>
            </el-table-column>
            <el-table-column label="下单时间" width="170">
              <template #default="{ row }">{{ row.order.externalSaleTime || '—' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="250" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openDetail(row.order.id)">详情</el-button>
                <el-button
                  v-if="['PENDING', 'PARTIAL_SHIPPED'].includes(row.order.status)"
                  v-hasPermi="['fawrs:mallOrder:adjust']"
                  link
                  type="primary"
                  @click="adjustFirstItem(row)"
                >调整数量</el-button>
                <el-button
                  v-if="row.order.status === 'PENDING'"
                  v-hasPermi="['fawrs:mallOrder:cancel']"
                  link
                  type="danger"
                  @click="cancelOrder(row.order)"
                >取消</el-button>
                <el-button
                  v-if="row.order.status === 'PARTIAL_SHIPPED'"
                  v-hasPermi="['fawrs:mallOrder:cancel']"
                  link
                  type="warning"
                  @click="closeRemainder(row.order)"
                >关闭余量</el-button>
              </template>
            </el-table-column>
          </el-table>
          <pagination
            v-if="total > 0"
            v-model:total="total"
            v-model:page="queryParams.pageNum"
            v-model:limit="queryParams.pageSize"
            @pagination="getOrders"
          />
        </el-tab-pane>

        <el-tab-pane label="导入批次" name="batches">
          <el-table v-loading="batchLoading" :data="batchRows" border>
            <el-table-column prop="batchNo" label="批次号" width="180" />
            <el-table-column prop="fileName" label="文件" min-width="180" show-overflow-tooltip />
            <el-table-column prop="orderCount" label="新增订单" width="100" align="right" />
            <el-table-column prop="duplicateCount" label="重复订单" width="100" align="right" />
            <el-table-column prop="skippedRows" label="跳过行" width="90" align="right" />
            <el-table-column prop="skippedQuantity" label="跳过件数" width="100" align="right" />
            <el-table-column prop="errorCount" label="错误行" width="90" align="right" />
            <el-table-column prop="operatorName" label="操作人" width="110" />
            <el-table-column prop="createTime" label="导入时间" width="170" />
            <el-table-column label="操作" width="180" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openBatch(row.id)">明细</el-button>
                <el-button v-hasPermi="['fawrs:mallOrder:import']" link type="warning" @click="reprocess(row)">重处理跳过行</el-button>
              </template>
            </el-table-column>
          </el-table>
          <pagination
            v-if="batchTotal > 0"
            v-model:total="batchTotal"
            v-model:page="batchQuery.pageNum"
            v-model:limit="batchQuery.pageSize"
            @pagination="getBatches"
          />
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-drawer v-model="detailVisible" title="商城履约单详情" size="760px">
      <div v-loading="detailLoading">
        <el-descriptions v-if="detail.order" :column="2" border>
          <el-descriptions-item label="外部订单号">{{ detail.order.externalOrderNo }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="mallStatusTagType(detail.order.status)">{{ mallStatusLabel(detail.order.status) }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="归属店员">{{ detail.order.salespersonName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="下单时间">{{ detail.order.externalSaleTime || '—' }}</el-descriptions-item>
        </el-descriptions>

        <h4>溯源商品明细</h4>
        <el-table :data="detail.items || []" border size="small">
          <el-table-column prop="productCode" label="货号" width="120" />
          <el-table-column prop="productName" label="品名" min-width="120" />
          <el-table-column prop="colorName" label="颜色" width="90" />
          <el-table-column prop="sizeName" label="尺码" width="80" />
          <el-table-column prop="barcode" label="条码" width="140" />
          <el-table-column prop="orderedQty" label="订购" width="70" align="right" />
          <el-table-column prop="shippedQty" label="已发" width="70" align="right" />
        </el-table>

        <h4>发货批次</h4>
        <el-table :data="detail.shipments || []" border size="small">
          <el-table-column prop="shipmentNo" label="出库单号" min-width="190" />
          <el-table-column prop="saleOrderId" label="销售单ID" width="100" />
          <el-table-column prop="operatorName" label="操作人" width="110" />
          <el-table-column prop="confirmTime" label="发货时间" width="170" />
        </el-table>

        <h4>异常发货记录</h4>
        <el-empty v-if="!(detail.exceptions || []).length" description="无异常" :image-size="60" />
        <el-table v-else :data="detail.exceptions" border size="small">
          <el-table-column prop="exceptionType" label="类型" width="130" />
          <el-table-column prop="actualSkuId" label="实际SKU" width="100" />
          <el-table-column prop="reason" label="原因" min-width="180" />
          <el-table-column prop="operatorName" label="授权人" width="100" />
          <el-table-column prop="createTime" label="时间" width="170" />
        </el-table>

        <h4>跳过行</h4>
        <el-table :data="detail.skippedRows || []" border size="small">
          <el-table-column prop="rowNo" label="行号" width="70" />
          <el-table-column prop="rawBarcode" label="条码" width="140" />
          <el-table-column prop="rawProductCode" label="货号" width="120" />
          <el-table-column prop="message" label="原因" min-width="200" show-overflow-tooltip />
        </el-table>
      </div>
    </el-drawer>

    <el-drawer v-model="batchDetailVisible" title="导入批次明细" size="760px">
      <div class="mb-[12px]">
        <el-button plain icon="Download" @click="downloadBatchCsv">导出异常/跳过行 CSV</el-button>
      </div>
      <el-table v-loading="batchDetailLoading" :data="batchDetail.rows || []" border size="small">
        <el-table-column prop="rowNo" label="行号" width="70" />
        <el-table-column prop="externalOrderNo" label="订单号" min-width="160" />
        <el-table-column prop="resultStatus" label="结果" width="150" />
        <el-table-column prop="rawBarcode" label="条码" width="140" />
        <el-table-column prop="rawQty" label="数量" width="70" />
        <el-table-column prop="message" label="说明" min-width="200" show-overflow-tooltip />
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup name="FawrsMallOrder" lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  adjustMallOrderItem,
  cancelMallOrder,
  closeMallOrderRemainder,
  downloadMallOrderTemplate,
  getMallImportBatch,
  getMallOrder,
  importMallOrders,
  pageMallImportBatches,
  pageMallOrders,
  reprocessMallSkippedRows
} from '@/api/fawrs/mallOrder';
import { mallStatusLabel, mallStatusTagType } from './mallUtils';

const router = useRouter();
const activeTab = ref('orders');
const loading = ref(false);
const orderRows = ref<any[]>([]);
const total = ref(0);
const queryParams = reactive({ pageNum: 1, pageSize: 10, keyword: '', status: '' });
const statusOptions = [
  { value: 'PENDING', label: '溯源商品待发货' },
  { value: 'PARTIAL_SHIPPED', label: '溯源商品部分发货' },
  { value: 'SHIPPED', label: '溯源商品已发完' },
  { value: 'CLOSED', label: '未发余量已关闭' },
  { value: 'CANCELLED', label: '未发货已取消' }
];

const fileInputRef = ref<HTMLInputElement>();
const detailVisible = ref(false);
const detailLoading = ref(false);
const detail = ref<any>({});

const batchLoading = ref(false);
const batchRows = ref<any[]>([]);
const batchTotal = ref(0);
const batchQuery = reactive({ pageNum: 1, pageSize: 10 });
const batchDetailVisible = ref(false);
const batchDetailLoading = ref(false);
const batchDetail = ref<any>({});

async function getOrders() {
  loading.value = true;
  try {
    const res = await pageMallOrders(queryParams);
    orderRows.value = res.rows;
    total.value = res.total;
  } finally {
    loading.value = false;
  }
}

function handleQuery() {
  queryParams.pageNum = 1;
  void getOrders();
}

function resetQuery() {
  queryParams.keyword = '';
  queryParams.status = '';
  handleQuery();
}

function handleTabChange(name: string | number) {
  if (name === 'batches' && !batchRows.value.length) void getBatches();
}

async function getBatches() {
  batchLoading.value = true;
  try {
    const res = await pageMallImportBatches(batchQuery);
    batchRows.value = res.rows;
    batchTotal.value = res.total;
  } finally {
    batchLoading.value = false;
  }
}

function chooseFile() {
  fileInputRef.value?.click();
}

async function handleFileChange(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file) return;
  try {
    const res = await importMallOrders(file);
    const result = res.data || {};
    ElMessage.success(`导入完成：新增订单 ${result.orderCount ?? 0}，重复 ${result.duplicateCount ?? 0}，跳过 ${result.skippedRows ?? 0} 行/${result.skippedQuantity ?? 0} 件`);
    await getOrders();
    if (activeTab.value === 'batches') await getBatches();
  } finally {
    input.value = '';
  }
}

async function downloadTemplate() {
  const blob = await downloadMallOrderTemplate();
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = '商城履约订单导入模板.xlsx';
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

async function openDetail(id: number) {
  detailVisible.value = true;
  detailLoading.value = true;
  detail.value = {};
  try {
    detail.value = (await getMallOrder(id)).data;
  } finally {
    detailLoading.value = false;
  }
}

async function cancelOrder(order: any) {
  const { value } = await ElMessageBox.prompt('请输入取消原因', '取消未发货订单', {
    inputValidator: (text) => !!text?.trim() || '原因不能为空'
  });
  await cancelMallOrder(order.id, value.trim());
  ElMessage.success('订单已取消');
  await getOrders();
}

async function closeRemainder(order: any) {
  const { value } = await ElMessageBox.prompt('请输入关闭未发余量的原因', '关闭未发余量', {
    inputValidator: (text) => !!text?.trim() || '原因不能为空'
  });
  await closeMallOrderRemainder(order.id, value.trim());
  ElMessage.success('未发余量已关闭');
  await getOrders();
}

async function adjustFirstItem(row: any) {
  const item = row.items?.[0];
  if (!item) return;
  const { value } = await ElMessageBox.prompt(`调整「${item.productCode} ${item.colorName}/${item.sizeName}」的订购数量，不能低于已发 ${item.shippedQty}`, '调整订购数量', {
    inputValue: String(item.orderedQty),
    inputPattern: /^\d+$/,
    inputValidator: (text) => Number(text) >= item.shippedQty || `不能低于已发数量 ${item.shippedQty}`
  });
  const { value: reason } = await ElMessageBox.prompt('请输入调整原因', '审计原因', {
    inputValidator: (text) => !!text?.trim() || '原因不能为空'
  });
  await adjustMallOrderItem(item.id, Number(value), reason.trim());
  ElMessage.success('数量已调整');
  await getOrders();
}

async function openBatch(id: number) {
  batchDetailVisible.value = true;
  batchDetailLoading.value = true;
  batchDetail.value = {};
  try {
    batchDetail.value = (await getMallImportBatch(id)).data;
  } finally {
    batchDetailLoading.value = false;
  }
}

async function reprocess(row: any) {
  await reprocessMallSkippedRows(row.id);
  ElMessage.success('跳过行已重新匹配');
  await getBatches();
}

function downloadBatchCsv() {
  const rows = (batchDetail.value.rows || []).filter((row: any) => row.resultStatus !== 'IMPORTED');
  const lines = ['行号,外部订单号,结果,条码,货号,颜色,尺码,数量,说明'];
  for (const row of rows) {
    const values = [row.rowNo, row.externalOrderNo, row.resultStatus, row.rawBarcode, row.rawProductCode,
      row.rawColorName, row.rawSizeName, row.rawQty, row.message];
    lines.push(values.map(csvCell).join(','));
  }
  const blob = new Blob(['﻿' + lines.join('\n')], { type: 'text/csv;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = `商城导入批次-${batchDetail.value.batch?.batchNo || 'detail'}.csv`;
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

function csvCell(value: any) {
  const text = String(value ?? '');
  return `"${text.replaceAll('"', '""')}"`;
}

function goMallSales() {
  void router.push('/fawrs/sale?channel=MALL');
}

onMounted(getOrders);
</script>

<style scoped>
h4 { margin: 22px 0 10px; font-size: 15px; color: #303133; }
:deep(.el-drawer__body) { padding: 16px 20px 32px; }
</style>
