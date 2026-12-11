<template>
  <el-dialog v-model="visible" title="打印 / 下载商品标签" width="680px" append-to-body :close-on-click-modal="false" @open="handleOpen">
    <el-descriptions :column="2" border size="small" class="mb-4">
      <el-descriptions-item label="批次">{{ batch?.batchName }}</el-descriptions-item>
      <el-descriptions-item label="码量">{{ batch?.totalQuantity ?? batch?.successRows ?? '-' }}</el-descriptions-item>
    </el-descriptions>

    <el-form label-width="104px">
      <el-form-item label="标签模板">
        <el-select v-model="templateId" placeholder="系统默认 40×30mm" clearable class="w-full">
          <el-option
            v-for="template in templates"
            :key="template.id"
            :label="`${template.name}（${Number(template.widthMm)}×${Number(template.heightMm)}mm）`"
            :value="Number(template.id)"
          />
        </el-select>
        <el-button link type="primary" class="ml-2" @click="emit('manage-templates')">管理模板</el-button>
      </el-form-item>
      <el-form-item label="仅选择 SKU">
        <el-select
          v-model="skuId"
          placeholder="留空 = 批次内全部 SKU"
          clearable
          filterable
          remote
          :remote-method="searchSku"
          :loading="skuLoading"
          class="w-full"
        >
          <el-option v-for="sku in skuOptions" :key="sku.skuId" :value="sku.skuId" :label="skuLabel(sku)" />
        </el-select>
      </el-form-item>
      <el-form-item :label="sequenceLabel">
        <el-input-number
          v-model="seqStart"
          :min="1"
          :precision="0"
          :placeholder="`开始${sequenceLabel}`"
          controls-position="right"
          style="width: 170px"
        />
        <span class="mx-3 text-gray-400">至</span>
        <el-input-number
          v-model="seqEnd"
          :min="1"
          :precision="0"
          :placeholder="`结束${sequenceLabel}`"
          controls-position="right"
          style="width: 170px"
        />
        <div class="form-tip">留空打印全部；起止序号必须属于当前批次。{{ itemOnly ? '当前按企业单件码序号筛选。' : '' }}</div>
      </el-form-item>
      <el-form-item label="预计标签数">
        <span :class="{ 'text-red-500 font-medium': estimatedCount > 2000 }">
          {{ estimatedCount === null ? '以实际匹配结果为准' : `${estimatedCount} 枚` }}
        </span>
        <span class="ml-2 text-xs text-gray-400">单次最多 2,000 枚</span>
      </el-form-item>
    </el-form>

    <el-alert
      :title="rangeError || '标签图 ZIP 用于直接分拣贴标；打印页用于浏览器批量打印。打印时选择实际标签尺寸，边距设为“无”，并关闭页眉页脚。'"
      :type="rangeError ? 'error' : 'info'"
      :closable="false"
    />

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button :disabled="!!rangeError" @click="downloadLabelImages">下载商品标签图 ZIP</el-button>
      <el-button type="primary" :loading="generating" :disabled="!!rangeError" @click="generatePrintPage">生成打印页</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, getCurrentInstance, ref } from 'vue';
import { ElMessage } from 'element-plus';
import {
  getQrcodePrintHtml,
  qrcodeLabelImagesZipUrl,
  listPrintTemplates,
  pageQrcodeSku,
  QrcodePrintTemplate,
  QrcodeSkuOption
} from '@/api/fawrs/qrcode';

const props = defineProps<{
  modelValue: boolean;
  batch: any;
}>();

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void;
  (e: 'manage-templates'): void;
}>();

const { proxy } = getCurrentInstance() as any;

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value)
});

const templates = ref<QrcodePrintTemplate[]>([]);
const templateId = ref<number>();
const skuId = ref<number>();
const skuOptions = ref<QrcodeSkuOption[]>([]);
const skuLoading = ref(false);
const seqStart = ref<number>();
const seqEnd = ref<number>();
const generating = ref(false);

const itemOnly = computed(() => props.batch?.traceEnabled === '0' && props.batch?.itemEnabled === '1');
const sequenceLabel = computed(() => (itemOnly.value ? '单件序号' : '溯源序号'));

const rangeError = computed(() => {
  if (seqStart.value && seqEnd.value) {
    if (seqEnd.value < seqStart.value) return '结束序号不能小于开始序号';
    const count = seqEnd.value - seqStart.value + 1;
    if (count > 2000) return '当前序号范围超过 2,000 枚，请缩小范围';
  }
  return '';
});

const estimatedCount = computed<number | null>(() => {
  if (seqStart.value && seqEnd.value && seqEnd.value >= seqStart.value) {
    return seqEnd.value - seqStart.value + 1;
  }
  if (!skuId.value && props.batch?.totalQuantity) return Number(props.batch.totalQuantity);
  return null;
});

function normalizeSku(row: any): QrcodeSkuOption {
  return {
    ...row,
    skuId: Number(row.skuId ?? row.sku_id),
    productId: Number(row.productId ?? row.product_id),
    productCode: row.productCode ?? row.product_code,
    productName: row.productName ?? row.product_name,
    colorName: row.colorName ?? row.color_name,
    sizeName: row.sizeName ?? row.size_name,
    retailPrice: row.retailPrice ?? row.retail_price
  };
}

function skuLabel(sku: QrcodeSkuOption) {
  return [sku.productCode, sku.productName, sku.colorName, sku.sizeName, sku.barcode].filter(Boolean).join(' / ');
}

async function handleOpen() {
  templateId.value = undefined;
  skuId.value = undefined;
  seqStart.value = undefined;
  seqEnd.value = undefined;
  await Promise.all([loadTemplates(), searchSku('')]);
}

async function loadTemplates() {
  const res: any = await listPrintTemplates();
  templates.value = res.data || [];
  const defaultTemplate = templates.value.find((item) => item.isDefault === '1');
  if (defaultTemplate?.id) templateId.value = Number(defaultTemplate.id);
}

async function searchSku(keyword: string) {
  skuLoading.value = true;
  try {
    const res: any = await pageQrcodeSku({ pageNum: 1, pageSize: 50, keyword: keyword || undefined });
    const bySku = new Map<number, QrcodeSkuOption>();
    for (const row of res.rows || []) {
      const option = normalizeSku(row);
      if (!bySku.has(option.skuId)) bySku.set(option.skuId, option);
    }
    skuOptions.value = [...bySku.values()];
  } finally {
    skuLoading.value = false;
  }
}

async function generatePrintPage() {
  if (!props.batch?.id) return;
  const printWindow = window.open('', '_blank');
  if (!printWindow) {
    ElMessage.warning('浏览器拦截了打印窗口，请允许弹出窗口后重试');
    return;
  }

  generating.value = true;
  try {
    const result: any = await getQrcodePrintHtml(Number(props.batch.id), {
      templateId: templateId.value,
      skuId: skuId.value,
      seqStart: seqStart.value,
      seqEnd: seqEnd.value
    });
    const html = typeof result === 'string' ? result : result?.data;
    if (typeof html !== 'string') throw new Error('打印页生成失败');
    const trimmed = html.trim();
    if (trimmed.startsWith('{')) {
      let message = '打印页生成失败';
      try {
        message = JSON.parse(trimmed).msg || message;
      } catch (ignored) {
        // 保留通用错误提示。
      }
      throw new Error(message);
    }
    if (!trimmed.toLowerCase().includes('<html')) throw new Error('打印页响应格式不正确');

    printWindow.document.open();
    printWindow.document.write(html);
    printWindow.document.close();
    printWindow.focus();
  } catch (error: any) {
    printWindow.close();
    ElMessage.error(error?.message || '打印页生成失败，请缩小范围后重试');
  } finally {
    generating.value = false;
  }
}

function downloadLabelImages() {
  if (!props.batch?.id || rangeError.value) return;
  const params = {
    templateId: templateId.value,
    skuId: skuId.value,
    seqStart: seqStart.value,
    seqEnd: seqEnd.value
  };
  proxy?.$download.zip(qrcodeLabelImagesZipUrl(Number(props.batch.id), params), `商品标签-${props.batch.batchName || props.batch.id}.zip`);
}
</script>

<style scoped>
.w-full {
  width: 100%;
}

.form-tip {
  width: 100%;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.4;
  color: #909399;
}
</style>
