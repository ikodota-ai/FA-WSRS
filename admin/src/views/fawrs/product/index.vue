<template>
  <div class="p-2">
    <el-card shadow="hover" class="mb-[10px]">
      <el-form :model="queryParams" :inline="true">
        <el-form-item label="关键词">
          <el-input v-model="queryParams.keyword" placeholder="货号/款名" clearable @keyup.enter="handleQuery" />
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
            <el-button type="primary" plain icon="Plus" @click="handleAdd">新建商品</el-button>
          </el-col>
          <el-col :span="1.5">
            <el-button plain icon="Download" @click="handleDownloadTemplate">下载模板</el-button>
          </el-col>
          <el-col :span="1.5">
            <el-button type="success" plain icon="Upload" @click="handleImport">新增导入</el-button>
          </el-col>
        </el-row>
      </template>
      <el-table v-loading="loading" :data="productList">
        <el-table-column label="货号" prop="code" width="120" />
        <el-table-column label="款名" prop="name" :show-overflow-tooltip="true" />
        <el-table-column label="大类" prop="category" width="100" />
        <el-table-column label="小类" prop="subcategory" width="100" />
        <el-table-column label="品牌" prop="brand" width="110" />
        <el-table-column label="年份" prop="year" width="80" align="center" />
        <el-table-column label="季节" prop="season" width="80" align="center" />
        <el-table-column label="系列" prop="series" width="110" />
        <el-table-column label="波段" prop="wave" width="110" />
        <el-table-column label="零售价" prop="retailPrice" width="100" align="right" />
        <el-table-column label="状态" prop="status" width="90" align="center">
          <template #default="scope">
            <el-tag :type="scope.row.status === '0' ? 'success' : 'danger'">
              {{ scope.row.status === '0' ? '正常' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" prop="createTime" width="170" />
        <el-table-column label="操作" width="180" align="center" fixed="right">
          <template #default="scope">
            <el-button link type="primary" icon="Edit" @click="handleUpdate(scope.row)">编辑</el-button>
            <el-button v-if="scope.row.status === '0'" link type="danger" icon="CircleClose" @click="handleStatus(scope.row, '1')"> 停用 </el-button>
            <el-button v-else link type="success" icon="CircleCheck" @click="handleStatus(scope.row, '0')">启用</el-button>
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

    <el-dialog v-model="dialog.visible" :title="dialog.title" width="780px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="货号" prop="code">
              <el-input v-model="form.code" :disabled="!!form.id" maxlength="64" placeholder="同一品牌内唯一" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="款名" prop="name">
              <el-input v-model="form.name" maxlength="128" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="零售价" prop="retailPrice">
              <el-input v-model="form.retailPrice" placeholder="0.00" maxlength="12" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="大类" prop="category">
              <el-input v-model="form.category" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="小类" prop="subcategory">
              <el-input v-model="form.subcategory" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="品牌" prop="brand">
              <el-input v-model="form.brand" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="供应商" prop="supplier">
              <el-input v-model="form.supplier" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="年份" prop="year">
              <el-input v-model="form.year" maxlength="16" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="季节" prop="season">
              <el-input v-model="form.season" maxlength="16" placeholder="春/夏/秋/冬" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="性别" prop="gender">
              <el-input v-model="form.gender" maxlength="16" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="系列" prop="series">
              <el-input v-model="form.series" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="波段" prop="wave">
              <el-input v-model="form.wave" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="面料" prop="fabric">
              <el-input v-model="form.fabric" maxlength="128" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="备注" prop="remark">
              <el-input v-model="form.remark" type="textarea" maxlength="500" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="SKU 明细">
          <div class="sku-editor">
            <div v-for="(sku, skuIndex) in form.skus" :key="skuIndex" class="sku-block">
              <div class="sku-row">
                <el-input v-model="sku.colorName" placeholder="颜色名称 *" class="sku-field" maxlength="32" />
                <el-input v-model="sku.colorCode" placeholder="颜色编码" class="sku-field" maxlength="32" />
                <el-input v-model="sku.sizeName" placeholder="尺码名称 *" class="sku-field" maxlength="32" />
                <el-input v-model="sku.sizeCode" placeholder="尺码编码" class="sku-field" maxlength="32" />
                <el-button link type="danger" icon="Delete" @click="removeSku(skuIndex)">删除 SKU</el-button>
              </div>
              <div v-for="(barcode, barcodeIndex) in sku.barcodes" :key="barcodeIndex" class="sku-row barcode-row">
                <el-input v-model="barcode.barcode" placeholder="条码 *" class="sku-field" maxlength="64" />
                <el-checkbox v-model="barcode.isPrimary" true-value="1" false-value="0">主条码</el-checkbox>
                <el-button link type="danger" icon="Remove" @click="removeBarcode(skuIndex, barcodeIndex)" />
              </div>
              <el-button link type="primary" icon="Plus" @click="addBarcode(skuIndex)">添加条码</el-button>
            </div>
            <el-button type="primary" plain icon="Plus" @click="addSku">添加 SKU</el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">确定</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="importDialog.visible" title="Excel 新增导入" width="760px" append-to-body>
      <el-alert type="info" :closable="false" class="mb-3">
        <p>仅导入全新商品；已有商品请通过后台编辑维护，不会追加 SKU 或条码。</p>
        <p>必填：品牌、货号、品名、颜色、尺码、条码。条码列请按文本填写，系统不会解析或生成条码。</p>
        <p>同一 SKU 可填写多条码；同组校验失败则整组不导入，其他合法 SKU 不受影响。</p>
      </el-alert>
      <el-upload
        ref="uploadRef"
        :auto-upload="false"
        :limit="1"
        accept=".xlsx,.xls"
        :disabled="importDialog.uploading"
        :on-change="onFileChange"
        :on-exceed="onFileExceed"
      >
        <el-button type="primary" icon="FolderOpened">选择文件</el-button>
        <template #tip>
          <div class="el-upload__tip">仅支持 xlsx/xls，请先使用系统提供的 14 列模板。</div>
        </template>
      </el-upload>
      <template v-if="importDialog.result">
        <el-alert
          class="mt-4"
          :type="importDialog.result.failure > 0 ? 'warning' : 'success'"
          :closable="false"
          :title="`共 ${importDialog.result.total} 行：成功 ${importDialog.result.success}，失败 ${importDialog.result.failure}，跳过 ${importDialog.result.skipped}`"
        />
        <el-table v-if="importDialog.result.errors.length" :data="importDialog.result.errors" max-height="300" class="mt-3">
          <el-table-column label="Excel 行号" prop="rowNumber" width="110" align="center" />
          <el-table-column label="条码" prop="barcode" width="170" :show-overflow-tooltip="true" />
          <el-table-column label="失败原因" prop="message" min-width="280" :show-overflow-tooltip="true" />
        </el-table>
      </template>
      <template #footer>
        <el-button @click="importDialog.visible = false">关闭</el-button>
        <el-button type="primary" :loading="importDialog.uploading" :disabled="!importDialog.file" @click="submitImport">开始导入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsProduct" lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, FormInstance, FormRules, UploadFile, UploadInstance, UploadRawFile, genFileId } from 'element-plus';
import { changeProductStatus, downloadProductImportTemplate, getProductDetail, importProducts, listProduct, saveProduct } from '@/api/fawrs/product';
import { ProductForm, ProductImportResult, ProductQuery, ProductSkuForm, ProductVO, SkuBarcodeForm } from '@/api/fawrs/types';

const loading = ref(false);
const submitting = ref(false);
const productList = ref<ProductVO[]>([]);
const total = ref(0);
const formRef = ref<FormInstance>();
const uploadRef = ref<UploadInstance>();

const queryParams = reactive<ProductQuery>({
  pageNum: 1,
  pageSize: 10,
  keyword: ''
});

const dialog = reactive({ visible: false, title: '' });
const form = ref<ProductForm>(emptyForm());
const importDialog = reactive({
  visible: false,
  uploading: false,
  file: null as File | null,
  result: null as ProductImportResult | null
});

const rules: FormRules = {
  code: [{ required: true, message: '货号不能为空', trigger: 'blur' }],
  name: [{ required: true, message: '款名不能为空', trigger: 'blur' }],
  retailPrice: [
    { required: true, message: '零售价不能为空', trigger: 'blur' },
    { pattern: /^\d+(\.\d{1,2})?$/, message: '零售价格式不正确', trigger: 'blur' }
  ]
};

function emptyForm(): ProductForm {
  return {
    code: '',
    name: '',
    category: '',
    subcategory: '',
    brand: '',
    year: '',
    season: '',
    series: '',
    wave: '',
    gender: '',
    fabric: '',
    supplier: '',
    retailPrice: '',
    remark: '',
    skus: []
  };
}

function emptySku(): ProductSkuForm {
  return { colorCode: '', colorName: '', sizeCode: '', sizeName: '', barcodes: [{ barcode: '', isPrimary: '1' }] };
}

async function getList() {
  loading.value = true;
  try {
    const res = await listProduct(queryParams);
    productList.value = res.rows;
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
  handleQuery();
}

function handleAdd() {
  form.value = emptyForm();
  form.value.skus.push(emptySku());
  dialog.title = '新建商品';
  dialog.visible = true;
}

async function handleUpdate(row: ProductVO) {
  const res = await getProductDetail(row.id);
  const detail = res.data;
  const barcodeMap = new Map<number, SkuBarcodeForm[]>();
  (detail.barcodes || []).forEach((barcode: any) => {
    const list = barcodeMap.get(barcode.skuId) || [];
    list.push({ barcode: barcode.barcode, barcodeType: barcode.barcodeType, isPrimary: barcode.isPrimary || '0' });
    barcodeMap.set(barcode.skuId, list);
  });
  form.value = {
    id: detail.product.id,
    code: detail.product.code,
    name: detail.product.name,
    category: detail.product.category,
    subcategory: detail.product.subcategory,
    brand: detail.product.brand,
    year: detail.product.year,
    season: detail.product.season,
    series: detail.product.series,
    wave: detail.product.wave,
    gender: detail.product.gender,
    fabric: detail.product.fabric,
    supplier: detail.product.supplier,
    retailPrice: detail.product.retailPrice == null ? '' : String(detail.product.retailPrice),
    remark: detail.product.remark,
    skus: (detail.skus || []).map((sku: any) => ({
      id: sku.id,
      colorCode: sku.colorCode,
      colorName: sku.colorName,
      sizeCode: sku.sizeCode,
      sizeName: sku.sizeName,
      barcodes: barcodeMap.get(sku.id)?.length ? barcodeMap.get(sku.id)! : [{ barcode: '', isPrimary: '1' }]
    }))
  };
  if (!form.value.skus.length) {
    form.value.skus.push(emptySku());
  }
  dialog.title = '编辑商品';
  dialog.visible = true;
}

async function handleDownloadTemplate() {
  const response = await downloadProductImportTemplate();
  const url = URL.createObjectURL(new Blob([response.data]));
  const link = document.createElement('a');
  link.href = url;
  link.download = '商品新增导入模板.xlsx';
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

function handleImport() {
  importDialog.file = null;
  importDialog.result = null;
  uploadRef.value?.clearFiles();
  importDialog.visible = true;
}

function onFileChange(uploadFile: UploadFile) {
  importDialog.file = uploadFile.raw as File;
  importDialog.result = null;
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
    const response = await importProducts(importDialog.file);
    importDialog.result = response.data;
    ElMessage.success('导入完成');
    getList();
  } finally {
    importDialog.uploading = false;
  }
}

function addSku() {
  form.value.skus.push(emptySku());
}

function removeSku(skuIndex: number) {
  form.value.skus.splice(skuIndex, 1);
}

function addBarcode(skuIndex: number) {
  form.value.skus[skuIndex].barcodes.push({ barcode: '', isPrimary: '0' });
}

function removeBarcode(skuIndex: number, barcodeIndex: number) {
  form.value.skus[skuIndex].barcodes.splice(barcodeIndex, 1);
}

async function submitForm() {
  await formRef.value?.validate();
  if (!form.value.skus.length) {
    ElMessage.warning('请至少添加一个 SKU');
    return;
  }
  for (const sku of form.value.skus) {
    if (!sku.colorName || !sku.sizeName) {
      ElMessage.warning('SKU 的颜色名称与尺码名称不能为空');
      return;
    }
    const validBarcodes = sku.barcodes.filter((barcode) => barcode.barcode && barcode.barcode.trim());
    if (!validBarcodes.length) {
      ElMessage.warning('每个 SKU 至少需要一个有效条码');
      return;
    }
    sku.barcodes = validBarcodes;
  }
  submitting.value = true;
  try {
    await saveProduct(form.value);
    ElMessage.success('保存成功');
    dialog.visible = false;
    getList();
  } finally {
    submitting.value = false;
  }
}

async function handleStatus(row: ProductVO, status: string) {
  const action = status === '1' ? '停用' : '启用';
  await ElMessageBox.confirm(
    status === '1' ? `停用后该商品条码将无法上报销售。确认停用「${row.name}」？` : `确认启用「${row.name}」？`,
    `${action}确认`,
    { type: 'warning' }
  );
  await changeProductStatus(row.id, status);
  ElMessage.success(`${action}成功`);
  getList();
}

onMounted(getList);
</script>

<style scoped>
.sku-editor {
  width: 100%;
}
.sku-block {
  width: 100%;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  padding: 8px 12px;
  margin-bottom: 8px;
}
.sku-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.barcode-row {
  padding-left: 16px;
}
.sku-field {
  width: 150px;
}
</style>
