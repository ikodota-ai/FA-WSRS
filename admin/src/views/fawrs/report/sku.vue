<template>
  <div class="p-2">
    <el-card shadow="hover" class="mb-[10px]">
      <el-form :inline="true">
        <el-form-item label="业务日期">
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 250px"
          />
        </el-form-item>
        <el-form-item label="渠道">
          <el-select v-model="queryParams.channel" clearable placeholder="全部渠道" style="width: 140px">
            <el-option label="门店销售" value="STORE" />
            <el-option label="仓库直发" value="WAREHOUSE" />
            <el-option label="商城发货" value="MALL" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="queryParams.keyword" placeholder="货号/品名/条码/颜色/尺码" clearable style="width: 210px" @keyup.enter="loadRows" />
        </el-form-item>
        <el-form-item label="品牌">
          <el-input v-model="queryParams.brand" clearable style="width: 130px" @keyup.enter="loadRows" />
        </el-form-item>
        <el-form-item label="门店">
          <el-select v-model="queryParams.storeId" clearable filterable placeholder="全部门店" style="width: 160px">
            <el-option v-for="store in storeOptions" :key="store.id" :label="store.name" :value="store.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="queryParams.channel === 'WAREHOUSE'" label="仓库">
          <el-select v-model="queryParams.warehouseId" clearable filterable placeholder="全部仓库" style="width: 160px">
            <el-option v-for="warehouse in warehouseOptions" :key="warehouse.id" :label="warehouse.name" :value="warehouse.id" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Search" @click="loadRows">查询</el-button>
          <el-button icon="Refresh" @click="resetQuery">重置</el-button>
          <el-button v-hasPermi="['fawrs:report:sku']" type="success" icon="Download" @click="exportRows">导出</el-button>
        </el-form-item>
      </el-form>
      <el-alert type="info" :closable="false" title="净销量 = 销售数量 - 退货数量，作废单不计；按业务日期统计，最多查询 92 天。商城订购量不会计入销量。" />
    </el-card>

    <el-card v-if="matrix.visible" shadow="hover" class="mb-[10px]">
      <template #header>
        <div class="flex items-center justify-between">
          <span>颜色 × 尺码净销量矩阵：{{ matrix.productCode }}</span>
          <el-button link type="danger" @click="matrix.visible = false">关闭</el-button>
        </div>
      </template>
      <el-table :data="matrixRows" border size="small">
        <el-table-column prop="color" label="颜色" width="130" fixed />
        <el-table-column v-for="size in matrix.sizes" :key="size" :prop="size" :label="size" min-width="80" align="right">
          <template #default="{ row }">{{ row[size] || 0 }}</template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card shadow="hover">
      <template #header>
        <div class="flex items-center justify-between">
          <span>SKU 净销量排行</span>
          <span class="text-[13px] text-gray-500">当前筛选净销量合计：{{ totalNet }} 件</span>
        </div>
      </template>
      <el-table v-loading="loading" :data="rows" border>
        <el-table-column type="index" label="#" width="55" />
        <el-table-column prop="productCode" label="货号" width="130" />
        <el-table-column prop="productName" label="品名" min-width="150" show-overflow-tooltip />
        <el-table-column prop="brand" label="品牌" width="110" show-overflow-tooltip />
        <el-table-column prop="colorName" label="颜色" width="100" />
        <el-table-column prop="sizeName" label="尺码" width="80" />
        <el-table-column prop="barcode" label="条码" width="150" />
        <el-table-column prop="saleQty" label="销量" width="85" align="right" />
        <el-table-column prop="returnedQty" label="退货量" width="85" align="right" />
        <el-table-column prop="netQty" label="净销量" width="95" align="right">
          <template #default="{ row }"><strong :class="row.netQty < 0 ? 'text-red-500' : 'text-blue-600'">{{ row.netQty }}</strong></template>
        </el-table-column>
        <el-table-column label="矩阵" width="80" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openMatrix(row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup name="FawrsSkuSales" lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { downloadSkuSalesExport, getSkuMatrix, getSkuSales, type SkuSalesQuery } from '@/api/fawrs/report';
import { listStore } from '@/api/fawrs/store';
import { listWarehouse } from '@/api/fawrs/warehouse';
import type { StoreVO } from '@/api/fawrs/types';
import type { WarehouseVO } from '@/api/fawrs/warehouseTypes';

function defaultRange(): [string, string] {
  const end = new Date();
  const start = new Date();
  start.setDate(end.getDate() - 29);
  const format = (date: Date) => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  return [format(start), format(end)];
}

const dateRange = ref<[string, string]>(defaultRange());
const loading = ref(false);
const rows = ref<any[]>([]);
const totalNet = ref(0);
const storeOptions = ref<StoreVO[]>([]);
const warehouseOptions = ref<WarehouseVO[]>([]);
const queryParams = reactive<SkuSalesQuery>({
  channel: '',
  keyword: '',
  brand: '',
  storeId: undefined,
  warehouseId: undefined
});
const matrix = reactive({ visible: false, productCode: '', data: {} as Record<string, Record<string, number>> });

const matrixSizes = computed(() => {
  const sizes = new Set<string>();
  Object.values(matrix.data).forEach((row) => Object.keys(row).forEach((size) => sizes.add(size)));
  return [...sizes].sort((left, right) => left.localeCompare(right, 'zh-CN', { numeric: true }));
});
const matrixRows = computed(() => Object.entries(matrix.data).map(([color, values]) => ({ color, ...values })));

function params(): SkuSalesQuery {
  return {
    ...queryParams,
    startDate: dateRange.value?.[0],
    endDate: dateRange.value?.[1]
  };
}

async function loadRows() {
  loading.value = true;
  try {
    const result = (await getSkuSales(params())).data;
    rows.value = result.rows || [];
    totalNet.value = result.totalNet || 0;
    if (matrix.visible && matrix.productCode) await loadMatrix(matrix.productCode);
  } finally {
    loading.value = false;
  }
}

async function loadMatrix(productCode: string) {
  const result = (await getSkuMatrix({ ...params(), productCode })).data;
  matrix.data = result || {};
  matrix.productCode = productCode;
  matrix.visible = true;
}

function openMatrix(row: any) {
  void loadMatrix(row.productCode);
}

function resetQuery() {
  dateRange.value = defaultRange();
  queryParams.channel = '';
  queryParams.keyword = '';
  queryParams.brand = '';
  queryParams.storeId = undefined;
  queryParams.warehouseId = undefined;
  matrix.visible = false;
  void loadRows();
}

async function exportRows() {
  const blob = await downloadSkuSalesExport(params());
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = `SKU净销量-${dateRange.value[0]}-${dateRange.value[1]}.xlsx`;
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

onMounted(async () => {
  const [stores, warehouses] = await Promise.all([
    listStore({ pageNum: 1, pageSize: 200, orgType: 'STORE' }),
    listWarehouse({ pageNum: 1, pageSize: 200 })
  ]);
  storeOptions.value = stores.rows || [];
  warehouseOptions.value = warehouses.rows || [];
  await loadRows();
});
</script>
