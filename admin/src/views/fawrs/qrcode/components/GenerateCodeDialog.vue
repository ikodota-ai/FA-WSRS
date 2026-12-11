<template>
  <el-dialog v-model="visible" title="按商品条码生产码" width="1280px" top="4vh" append-to-body :close-on-click-modal="false" @open="handleOpen">
    <el-alert type="info" :closable="false" class="mb-4">
      一次生产对应一个活动、一个批次。溯源码用于顾客扫码与领奖；单件码用于企业内部单件识别和 Code128 打印，不参与领奖。
    </el-alert>

    <div class="code-mode-bar">
      <span class="mode-title">码类型</span>
      <el-checkbox v-model="codeMode.traceEnabled">生成溯源码（二维码）</el-checkbox>
      <el-checkbox v-model="codeMode.itemEnabled">生成单件码（条码+序号）</el-checkbox>
      <span v-if="codeMode.traceEnabled" class="prefix-field">
        <label>溯源前缀</label>
        <el-input v-model="codeMode.tracePrefix" maxlength="32" placeholder="SY" style="width: 130px" />
        <span class="mode-tip">如 SY → SY-0001</span>
      </span>
      <span class="bulk-activity">活动：{{ activityName }}</span>
    </div>

    <div class="bulk-bar">
      <div class="bulk-title">一键填充</div>
      <span class="bulk-field">
        <label>数量</label>
        <el-input-number v-model="bulkForm.quantity" :min="1" :max="100000" :controls="false" style="width: 92px" />
      </span>
      <span class="bulk-field">
        <label>序号位数</label>
        <el-input-number v-model="bulkForm.seqLen" :min="1" :max="20" :controls="false" style="width: 78px" />
      </span>
      <el-button plain type="primary" @click="applyBulk"> 应用到{{ checkedItems.length ? `勾选行（${checkedItems.length}）` : '全部行' }} </el-button>
      <span class="batch-name-tip">批次名称默认使用活动名称：{{ activityName }}</span>
    </div>

    <el-row :gutter="16">
      <el-col :span="11">
        <div class="section-title">1. 搜索并勾选厂家条码</div>
        <el-input
          v-model="keyword"
          placeholder="品牌 / 货号 / 品名 / 颜色 / 尺码 / 条码"
          clearable
          class="mb-2"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        >
          <template #append>
            <el-button icon="Search" @click="handleSearch">搜索</el-button>
          </template>
        </el-input>
        <el-table
          ref="searchTableRef"
          v-loading="skuLoading"
          :data="skuList"
          row-key="barcodeId"
          height="390"
          border
          size="small"
          @selection-change="handleSearchSelectionChange"
        >
          <el-table-column type="selection" width="42" reserve-selection :selectable="canSelectBarcode" />
          <el-table-column label="货号 / 品名" min-width="132" :show-overflow-tooltip="true">
            <template #default="scope">
              <div class="font-medium">{{ scope.row.productCode || '-' }}</div>
              <div class="text-xs text-gray-500">{{ scope.row.productName || '-' }}</div>
            </template>
          </el-table-column>
          <el-table-column label="颜色 / 尺码" width="104" align="center">
            <template #default="scope">{{ scope.row.colorName || '-' }} / {{ scope.row.sizeName || '-' }}</template>
          </el-table-column>
          <el-table-column label="厂家条码" prop="barcode" min-width="126" :show-overflow-tooltip="true" />
          <el-table-column label="状态" width="62" align="center">
            <template #default="scope">
              <el-tag v-if="isAdded(scope.row)" type="success" size="small">已添加</el-tag>
              <span v-else class="text-xs text-gray-400">待选</span>
            </template>
          </el-table-column>
        </el-table>
        <pagination v-show="skuTotal > 0" v-model:page="query.pageNum" v-model:limit="query.pageSize" :total="skuTotal" @pagination="getSkuList" />
        <el-button type="primary" plain class="mt-2" :disabled="checkedSearchRows.length === 0" @click="addSelected">
          添加勾选条码{{ checkedSearchRows.length ? `（${checkedSearchRows.length}）` : '' }}
        </el-button>
      </el-col>

      <el-col :span="13">
        <div class="section-title">2. 本次发码清单</div>
        <el-table
          :data="selectedItems"
          row-key="barcodeId"
          height="438"
          border
          size="small"
          empty-text="请从左侧勾选条码并添加"
          @selection-change="handleSelectedSelectionChange"
        >
          <el-table-column type="selection" width="38" />
          <el-table-column label="商品 / 条码" min-width="150" :show-overflow-tooltip="true">
            <template #default="scope">
              <div class="font-medium">{{ scope.row.productCode }}</div>
              <div class="text-xs text-gray-500">{{ scope.row.colorName }} / {{ scope.row.sizeName }}</div>
              <div class="barcode-text">{{ scope.row.barcode }}</div>
            </template>
          </el-table-column>
          <el-table-column label="数量" width="88" align="center">
            <template #default="scope">
              <el-input-number v-model="scope.row.quantity" :min="1" :max="100000" :controls="false" style="width: 72px" />
            </template>
          </el-table-column>
          <el-table-column label="位数" width="72" align="center">
            <template #default="scope">
              <el-input-number v-model="scope.row.seqLen" :min="1" :max="20" :controls="false" style="width: 58px" />
            </template>
          </el-table-column>
          <el-table-column label="" width="40" align="center">
            <template #default="scope">
              <el-button link type="danger" icon="Delete" @click="removeItem(scope.row)" />
            </template>
          </el-table-column>
        </el-table>
        <div class="total-bar">
          <span
            >共 <b>{{ selectedItems.length }}</b> 个条码行</span
          >
          <span
            >商品件数 <b :class="{ 'text-red-500': totalQuantity > 200000 }">{{ totalQuantity }}</b> 件</span
          >
        </div>
        <div class="text-xs text-gray-500 mt-2">单条码行 1~100,000 枚，单次合计最多 200,000 枚；序号超位自动扩位。</div>
      </el-col>
    </el-row>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="submit">确认发码</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { generateQrcodeBatch, pageQrcodeSku } from '@/api/fawrs/qrcode';

const props = defineProps<{
  modelValue: boolean;
  activityId: number;
  activityName: string;
}>();

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void;
  (e: 'success', batchId: number): void;
}>();

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value)
});

const keyword = ref('');
const skuLoading = ref(false);
const skuList = ref<any[]>([]);
const skuTotal = ref(0);
const query = reactive({ pageNum: 1, pageSize: 10 });
const searchTableRef = ref<any>();
const checkedSearchRows = ref<any[]>([]);
const selectedItems = ref<any[]>([]);
const checkedItems = ref<any[]>([]);
const submitting = ref(false);
const bulkForm = reactive({ quantity: 1, seqLen: 4 });
const codeMode = reactive({ traceEnabled: true, itemEnabled: false, tracePrefix: 'SY' });

const totalQuantity = computed(() => selectedItems.value.reduce((sum, item) => sum + (Number(item.quantity) || 0), 0));

async function handleOpen() {
  keyword.value = '';
  query.pageNum = 1;
  selectedItems.value = [];
  checkedItems.value = [];
  checkedSearchRows.value = [];
  Object.assign(bulkForm, { quantity: 1, seqLen: 4 });
  Object.assign(codeMode, { traceEnabled: true, itemEnabled: false, tracePrefix: 'SY' });
  await getSkuList();
  await nextTick();
  searchTableRef.value?.clearSelection();
}

async function getSkuList() {
  skuLoading.value = true;
  try {
    const res: any = await pageQrcodeSku({ ...query, keyword: keyword.value || undefined });
    skuList.value = (res.rows || []).map((row: any) => ({
      ...row,
      barcodeId: Number(row.barcodeId ?? row.barcode_id),
      skuId: Number(row.skuId ?? row.sku_id),
      productId: Number(row.productId ?? row.product_id),
      productCode: row.productCode ?? row.product_code,
      productName: row.productName ?? row.product_name,
      colorName: row.colorName ?? row.color_name,
      sizeName: row.sizeName ?? row.size_name,
      retailPrice: row.retailPrice ?? row.retail_price
    }));
    skuTotal.value = res.total || 0;
  } finally {
    skuLoading.value = false;
  }
}

function handleSearch() {
  query.pageNum = 1;
  getSkuList();
}

function handleSearchSelectionChange(rows: any[]) {
  checkedSearchRows.value = rows;
}

function handleSelectedSelectionChange(rows: any[]) {
  checkedItems.value = rows;
}

function canSelectBarcode(row: any) {
  return !!row.barcodeId;
}

function isAdded(row: any) {
  return selectedItems.value.some((item) => item.barcodeId === row.barcodeId);
}

function addSelected() {
  let added = 0;
  for (const row of checkedSearchRows.value) {
    if (isAdded(row)) continue;
    selectedItems.value.push({
      ...row,
      quantity: bulkForm.quantity,
      seqLen: bulkForm.seqLen
    });
    added++;
  }
  if (added > 0) ElMessage.success(`已添加 ${added} 个条码`);
  else ElMessage.info('勾选条码均已在清单中');
  searchTableRef.value?.clearSelection();
}

function removeItem(row: any) {
  selectedItems.value = selectedItems.value.filter((item) => item.barcodeId !== row.barcodeId);
}

function applyBulk() {
  if (!Number.isInteger(bulkForm.quantity) || bulkForm.quantity < 1 || bulkForm.quantity > 100000) {
    ElMessage.warning('填充数量须为 1~100000');
    return;
  }
  if (!Number.isInteger(bulkForm.seqLen) || bulkForm.seqLen < 1 || bulkForm.seqLen > 20) {
    ElMessage.warning('序号位数须为 1~20');
    return;
  }
  const targets = checkedItems.value.length > 0 ? checkedItems.value : selectedItems.value;
  if (targets.length === 0) {
    ElMessage.warning('请先添加发码条码');
    return;
  }
  for (const item of targets) {
    item.quantity = bulkForm.quantity;
    item.seqLen = bulkForm.seqLen;
  }
  ElMessage.success(`已填充 ${targets.length} 行`);
}

async function submit() {
  if (!codeMode.traceEnabled && !codeMode.itemEnabled) {
    ElMessage.warning('请至少选择一种码类型');
    return;
  }
  const tracePrefix = codeMode.tracePrefix.trim().toUpperCase().replace(/-+$/, '');
  if (codeMode.traceEnabled && !/^[A-Z0-9_-]{1,32}$/.test(tracePrefix)) {
    ElMessage.warning('溯源前缀须为 1~32 位 ASCII 字母、数字、中划线或下划线');
    return;
  }
  if (selectedItems.value.length === 0) {
    ElMessage.warning('请至少添加一个厂家条码');
    return;
  }
  const seen = new Set<number>();
  for (const item of selectedItems.value) {
    if (!item.barcodeId || !item.skuId) {
      ElMessage.warning('商品条码信息不完整，请重新选择');
      return;
    }
    if (seen.has(item.barcodeId)) {
      ElMessage.warning(`条码 ${item.barcode} 重复，请删除重复行`);
      return;
    }
    seen.add(item.barcodeId);
    if (!Number.isInteger(item.quantity) || item.quantity < 1 || item.quantity > 100000) {
      ElMessage.warning(`${item.productCode} ${item.barcode} 的数量须为 1~100000`);
      return;
    }
    if (!Number.isInteger(item.seqLen) || item.seqLen < 1 || item.seqLen > 20) {
      ElMessage.warning(`请检查条码 ${item.barcode} 的序号位数`);
      return;
    }
  }
  if (totalQuantity.value > 200000) {
    ElMessage.warning('单次发码总数量不能超过 200000 枚');
    return;
  }

  submitting.value = true;
  try {
    const res: any = await generateQrcodeBatch({
      activityId: props.activityId,
      batchName: props.activityName,
      traceEnabled: codeMode.traceEnabled,
      itemEnabled: codeMode.itemEnabled,
      tracePrefix: codeMode.traceEnabled ? tracePrefix : undefined,
      items: selectedItems.value.map((item) => ({
        barcodeId: item.barcodeId,
        skuId: item.skuId,
        quantity: item.quantity,
        seqLen: item.seqLen
      }))
    });
    ElMessage.success(`已为 ${totalQuantity.value} 件商品生成码，同一商品的两种码保存在同一记录`);
    visible.value = false;
    emit('success', Number(res.data ?? 0));
  } finally {
    submitting.value = false;
  }
}
</script>

<style scoped>
.bulk-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
  padding: 10px 12px;
  background: #f5f7fa;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
}

.code-mode-bar {
  display: flex;
  align-items: center;
  gap: 18px;
  margin-bottom: 12px;
  padding: 10px 12px;
  border: 1px solid #d9ecff;
  border-radius: 6px;
  background: #ecf5ff;
}

.mode-title {
  color: #303133;
  font-size: 13px;
  font-weight: 600;
}

.prefix-field {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: #606266;
  font-size: 12px;
}

.mode-tip,
.batch-name-tip {
  color: #909399;
  font-size: 12px;
}

.batch-name-tip {
  flex: 1;
}

.bulk-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}

.bulk-field {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #606266;
}

.bulk-name {
  flex: 1;
  min-width: 180px;
}

.bulk-activity {
  margin-left: auto;
  max-width: 220px;
  overflow: hidden;
  color: #909399;
  font-size: 12px;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.section-title {
  margin-bottom: 8px;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

.barcode-text {
  margin-top: 2px;
  color: #409eff;
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 11px;
}

.total-bar {
  display: flex;
  justify-content: space-between;
  margin-top: 10px;
  padding: 10px 12px;
  background: #f5f7fa;
  border-radius: 4px;
  color: #606266;
}
</style>
