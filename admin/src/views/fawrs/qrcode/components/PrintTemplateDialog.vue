<template>
  <el-dialog v-model="visible" title="溯源标签设计" width="1320px" top="4vh" append-to-body :close-on-click-modal="false" @open="loadTemplates">
    <div class="template-layout">
      <aside class="template-side">
        <div class="section-heading">
          <span>本企业模板</span>
          <el-button type="primary" plain size="small" icon="Plus" @click="startCreate">新建</el-button>
        </div>
        <el-table v-loading="loading" :data="templates" height="588" border highlight-current-row @row-click="editTemplate">
          <el-table-column label="模板名称" prop="name" min-width="126" :show-overflow-tooltip="true" />
          <el-table-column label="尺寸" width="72" align="center">
            <template #default="scope">{{ Number(scope.row.widthMm) }}×{{ Number(scope.row.heightMm) }}</template>
          </el-table-column>
          <el-table-column label="默认" width="48" align="center">
            <template #default="scope">
              <el-tag v-if="scope.row.isDefault === '1'" type="success" size="small">默认</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="" width="44" align="center">
            <template #default="scope">
              <el-button link type="danger" icon="Delete" @click.stop="removeTemplate(scope.row)" />
            </template>
          </el-table-column>
        </el-table>
        <el-button class="mt-3 w-full" :disabled="!form.name" @click="copyCurrent">复制当前模板</el-button>
      </aside>

      <section class="editor-main">
        <div class="template-settings">
          <label class="name-field">
            <span>模板名称</span>
            <el-input v-model="form.name" maxlength="100" placeholder="如：吊牌空白区 40×30" />
          </label>
          <label>
            <span>宽 mm</span>
            <el-input-number v-model="form.widthMm" :min="15" :max="100" :precision="1" @change="fitElementsToLabel" />
          </label>
          <label>
            <span>高 mm</span>
            <el-input-number v-model="form.heightMm" :min="15" :max="100" :precision="1" @change="fitElementsToLabel" />
          </label>
          <label class="default-field">
            <span>设为默认</span>
            <el-switch v-model="form.isDefault" active-value="1" inactive-value="0" />
          </label>
        </div>

        <div class="designer-grid">
          <div class="canvas-column">
            <div class="field-palette">
              <span class="palette-title">添加元素</span>
              <el-button v-for="field in fieldOptions" :key="field.value" size="small" plain @click="addElement(field.value)">
                {{ field.label }}
              </el-button>
            </div>
            <LabelDesignerCanvas
              :width-mm="form.widthMm"
              :height-mm="form.heightMm"
              :scale="canvasScale"
              :elements="elements"
              :selected-id="selectedId"
              :footer-text="form.footerText"
              @select="selectedId = $event"
              @move="moveElement"
              @resize="resizeElement"
            />
          </div>

          <aside class="inspector">
            <template v-if="selectedElement">
              <div class="inspector-title">{{ fieldLabel(selectedElement.type) }}属性</div>
              <div class="position-grid">
                <label
                  ><span>X mm</span
                  ><el-input-number v-model="selectedElement.x" :min="0" :precision="1" :step="1" size="small" @change="normalizeSelected()"
                /></label>
                <label
                  ><span>Y mm</span
                  ><el-input-number v-model="selectedElement.y" :min="0" :precision="1" :step="1" size="small" @change="normalizeSelected()"
                /></label>
                <label
                  ><span>宽 mm</span
                  ><el-input-number v-model="selectedElement.w" :min="1" :precision="1" :step="1" size="small" @change="normalizeSelected('width')"
                /></label>
                <label
                  ><span>高 mm</span
                  ><el-input-number v-model="selectedElement.h" :min="1" :precision="1" :step="1" size="small" @change="normalizeSelected('height')"
                /></label>
              </div>
              <label v-if="selectedElement.type === 'qrcode'" class="inspector-row">
                <span>纠错等级</span>
                <el-select v-model="selectedElement.errorCorrectionLevel" size="small">
                  <el-option label="L · 约 7%" value="L" />
                  <el-option label="M · 约 15%" value="M" />
                  <el-option label="Q · 约 25%" value="Q" />
                  <el-option label="H · 约 30%" value="H" />
                </el-select>
              </label>
              <div v-if="selectedElement.type === 'qrcode'" class="qr-level-hint">普通吊牌建议 M；油污、磨损风险高时可选 Q/H，但码点会更密。</div>
              <label class="inspector-row">
                <span>字号 pt</span>
                <el-input-number v-model="selectedElement.fontSizePt" :min="4" :max="20" :precision="1" :step="0.5" size="small" />
              </label>
              <label class="inspector-row">
                <span>加粗</span>
                <el-switch v-model="selectedElement.bold" />
              </label>
              <label v-if="selectedElement.type !== 'qrcode' && selectedElement.type !== 'itemBarcode'" class="inspector-row">
                <span>显示字段名</span>
                <el-switch v-model="selectedElement.showLabel" />
              </label>
              <div class="inspector-row align-row">
                <span>对齐</span>
                <el-radio-group v-model="selectedElement.align" size="small">
                  <el-radio-button value="left">左</el-radio-button>
                  <el-radio-button value="center">中</el-radio-button>
                  <el-radio-button value="right">右</el-radio-button>
                </el-radio-group>
              </div>
              <el-button type="danger" plain size="small" class="mt-4 w-full" @click="removeSelected">删除该元素</el-button>
            </template>
            <el-empty v-else description="点选画布中的元素以调整位置和样式" :image-size="72" />

            <el-divider />
            <label class="footer-field">
              <span>底部文案</span>
              <el-input v-model="form.footerText" type="textarea" :rows="3" maxlength="200" placeholder="如：正品溯源，扫码核验" />
            </label>
          </aside>
        </div>

        <el-collapse class="legacy-settings">
          <el-collapse-item title="旧版布局兼容设置" name="legacy">
            <div class="legacy-grid">
              <label
                ><span>页边距 mm</span><el-input-number v-model="form.marginMm" :min="0" :max="10" :precision="1" :step="0.5" size="small"
              /></label>
              <label
                ><span>默认 QR mm</span><el-input-number v-model="form.qrSizeMm" :min="5" :max="100" :precision="1" :step="1" size="small"
              /></label>
              <label
                ><span>旧版布局</span>
                <el-radio-group v-model="form.layout" size="small">
                  <el-radio value="qr_left">二维码在左</el-radio>
                  <el-radio value="qr_top">二维码在上</el-radio>
                </el-radio-group>
              </label>
              <label
                ><span>默认字号 pt</span><el-input-number v-model="form.fontSizePt" :min="4" :max="20" :precision="1" :step="0.5" size="small"
              /></label>
            </div>
            <div class="text-xs text-gray-400 mt-2">这些值用于尚未保存可视化布局的旧模板；新打印以画布中的元素位置为准。</div>
          </el-collapse-item>
        </el-collapse>
      </section>
    </div>

    <template #footer>
      <el-button @click="visible = false">关闭</el-button>
      <el-button type="primary" :loading="saving" @click="save">保存模板</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  deletePrintTemplate,
  listPrintTemplates,
  savePrintTemplate,
  QrcodeLabelDesign,
  QrcodeLabelElement,
  QrcodeLabelFieldType,
  QrcodeErrorCorrectionLevel,
  QrcodePrintTemplate
} from '@/api/fawrs/qrcode';
import LabelDesignerCanvas from './LabelDesignerCanvas.vue';
import type { LabelElementGeometry } from './labelDesignGeometry';

const props = defineProps<{ modelValue: boolean }>();
const emit = defineEmits<{ (e: 'update:modelValue', value: boolean): void }>();

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value)
});

const fieldOptions: { value: QrcodeLabelFieldType; label: string }[] = [
  { value: 'qrcode', label: '二维码' },
  { value: 'itemBarcode', label: '单件码 Code128' },
  { value: 'brand', label: '品牌' },
  { value: 'productCode', label: '货号' },
  { value: 'productName', label: '品名' },
  { value: 'colorName', label: '颜色' },
  { value: 'sizeName', label: '尺码' },
  { value: 'retailPrice', label: '吊牌价' },
  { value: 'barcode', label: '条码' },
  { value: 'traceCode', label: '溯源码' },
  { value: 'itemCode', label: '单件码文字' },
  { value: 'footer', label: '底部文案' }
];
const fieldLabels = Object.fromEntries(fieldOptions.map((item) => [item.value, item.label]));
const defaultFields: QrcodeLabelFieldType[] = ['productCode', 'productName', 'colorName', 'sizeName', 'traceCode'];

function fieldLabel(type: QrcodeLabelFieldType) {
  return fieldLabels[type] || type;
}

interface TemplateForm {
  name: string;
  widthMm: number;
  heightMm: number;
  marginMm: number;
  qrSizeMm: number;
  layout: 'qr_left' | 'qr_top';
  fontSizePt: number;
  footerText: string;
  isDefault: '0' | '1';
}

function createDefaultForm(): TemplateForm {
  return {
    name: '',
    widthMm: 40,
    heightMm: 30,
    marginMm: 2,
    qrSizeMm: 18,
    layout: 'qr_left',
    fontSizePt: 7,
    footerText: '正品溯源，扫码核验',
    isDefault: '0'
  };
}

const templates = ref<QrcodePrintTemplate[]>([]);
const loading = ref(false);
const saving = ref(false);
const editingId = ref<number>();
const form = reactive<TemplateForm>(createDefaultForm());
const elements = ref<QrcodeLabelElement[]>([]);
const selectedId = ref('');

const selectedElement = computed(() => elements.value.find((item) => item.id === selectedId.value));
const canvasScale = computed(() => Math.min(8, 430 / form.widthMm, 390 / form.heightMm));

function roundMm(value: number) {
  return Math.round(value * 10) / 10;
}

function makeElement(
  id: string,
  type: QrcodeLabelFieldType,
  x: number,
  y: number,
  w: number,
  h: number,
  fontSizePt: number,
  bold = false,
  showLabel = true
): QrcodeLabelElement {
  return {
    id,
    type,
    x: roundMm(x),
    y: roundMm(y),
    w: roundMm(w),
    h: roundMm(h),
    fontSizePt,
    bold,
    align: 'left',
    showLabel,
    errorCorrectionLevel: type === 'qrcode' ? 'M' : undefined
  };
}

function defaultElements(): QrcodeLabelElement[] {
  return [
    makeElement('qr', 'qrcode', 2, 3, 17, 17, 7, false, false),
    makeElement('productCode', 'productCode', 21, 3, 17, 4, 7, true),
    makeElement('productName', 'productName', 21, 7, 17, 3.4, 6.5),
    makeElement('colorName', 'colorName', 21, 10.6, 17, 3.4, 6.5),
    makeElement('sizeName', 'sizeName', 21, 14.2, 17, 3.4, 6.5),
    makeElement('traceCode', 'traceCode', 2, 21.5, 36, 4, 6, true),
    makeElement('footer', 'footer', 2, 26, 36, 2.5, 5.5, false, false)
  ];
}

function parseFields(raw?: string | null): QrcodeLabelFieldType[] {
  try {
    const parsed = JSON.parse(raw || '[]');
    if (Array.isArray(parsed)) return parsed.map(String).filter((item) => item in fieldLabels) as QrcodeLabelFieldType[];
  } catch (ignored) {
    // 兼容历史逗号配置。
  }
  return (raw || '')
    .split(',')
    .map((item) => item.trim())
    .filter((item) => item in fieldLabels) as QrcodeLabelFieldType[];
}

function legacyElements(row: QrcodePrintTemplate): QrcodeLabelElement[] {
  const width = Number(row.widthMm);
  const height = Number(row.heightMm);
  const margin = Number(row.marginMm ?? 2);
  const qrSize = Number(row.qrSizeMm ?? 18);
  const fontSize = Number(row.fontSizePt ?? 7);
  const qrTop = row.layout === 'qr_top';
  const qrElement = makeElement(
    'qr',
    'qrcode',
    qrTop ? (width - qrSize) / 2 : margin,
    qrTop ? margin : Math.max(margin, (height - qrSize) / 2),
    qrSize,
    qrSize,
    fontSize,
    false,
    false
  );
  qrElement.errorCorrectionLevel = 'L';
  const result: QrcodeLabelElement[] = [qrElement];
  const textX = qrTop ? margin : margin + qrSize + 1.5;
  const textY = qrTop ? margin + qrSize + 1 : margin;
  const textWidth = qrTop ? width - margin * 2 : width - textX - margin;
  const textHeight = height - textY - margin;
  const fields = parseFields(row.showFields);
  if (row.footerText) fields.push('footer');
  const rowHeight = Math.max(2.5, Math.min(4.5, textHeight / Math.max(1, fields.length)));
  fields.forEach((type, index) => {
    const y = textY + index * rowHeight;
    if (y + rowHeight <= height - margin + 0.01) {
      result.push(makeElement(type, type, textX, y, Math.max(1, textWidth), rowHeight, fontSize));
    }
  });
  return result;
}

function normalizeStoredElement(raw: any, index: number): QrcodeLabelElement {
  const type = raw.type as QrcodeLabelFieldType;
  const storedLevel = String(raw.errorCorrectionLevel || 'L').toUpperCase();
  return {
    id: String(raw.id || `${type}-${index + 1}`),
    type,
    x: Number(raw.x ?? 0),
    y: Number(raw.y ?? 0),
    w: Number(raw.w ?? 5),
    h: Number(raw.h ?? 4),
    fontSizePt: Number(raw.fontSizePt ?? form.fontSizePt),
    bold: !!raw.bold,
    align: ['left', 'center', 'right'].includes(raw.align) ? raw.align : 'left',
    showLabel: raw.showLabel !== false,
    errorCorrectionLevel: type === 'qrcode' && ['L', 'M', 'Q', 'H'].includes(storedLevel) ? (storedLevel as QrcodeErrorCorrectionLevel) : undefined
  };
}

async function loadTemplates() {
  loading.value = true;
  try {
    const res: any = await listPrintTemplates();
    templates.value = res.data || [];
    if (templates.value.length > 0) editTemplate(templates.value[0]);
    else startCreate();
  } finally {
    loading.value = false;
  }
}

function startCreate() {
  editingId.value = undefined;
  Object.assign(form, createDefaultForm());
  elements.value = defaultElements();
  selectedId.value = 'qr';
}

function editTemplate(row: QrcodePrintTemplate) {
  editingId.value = row.id;
  Object.assign(form, {
    name: row.name,
    widthMm: Number(row.widthMm),
    heightMm: Number(row.heightMm),
    marginMm: Number(row.marginMm ?? 2),
    qrSizeMm: Number(row.qrSizeMm ?? 18),
    layout: row.layout,
    fontSizePt: Number(row.fontSizePt),
    footerText: row.footerText || '',
    isDefault: row.isDefault || '0'
  });

  if (row.designJson) {
    try {
      const design = JSON.parse(row.designJson) as QrcodeLabelDesign;
      if (design.version === 1 && Array.isArray(design.elements)) {
        elements.value = design.elements.map(normalizeStoredElement);
      } else {
        elements.value = legacyElements(row);
      }
    } catch (ignored) {
      elements.value = legacyElements(row);
    }
  } else {
    elements.value = legacyElements(row);
  }
  selectedId.value = elements.value.find((item) => item.type === 'qrcode')?.id || elements.value[0]?.id || '';
}

function copyCurrent() {
  editingId.value = undefined;
  form.name = `${form.name || '标签模板'}-副本`.slice(0, 100);
  elements.value = elements.value.map((item) => ({ ...item }));
  selectedId.value = elements.value[0]?.id || '';
}

function addElement(type: QrcodeLabelFieldType) {
  const existing = elements.value.find((item) => item.type === type);
  if (existing) {
    selectedId.value = existing.id;
    ElMessage.info('该元素已在画布中，可直接调整');
    return;
  }
  const isQr = type === 'qrcode';
  const isItemBarcode = type === 'itemBarcode';
  const size = isQr ? Math.min(form.qrSizeMm, form.widthMm - 4, form.heightMm - 4) : 4;
  const width = isQr ? size : isItemBarcode ? Math.min(34, form.widthMm - 4) : Math.min(type === 'footer' ? form.widthMm - 4 : 18, form.widthMm - 4);
  const height = isQr ? size : isItemBarcode ? 10 : 4;
  const element = makeElement(
    `${type}-${Date.now().toString(36)}`,
    type,
    2,
    2,
    Math.max(1, width),
    Math.max(isQr ? 5 : isItemBarcode ? 5 : 2.5, height),
    form.fontSizePt,
    type === 'productCode' || type === 'traceCode',
    type !== 'qrcode' && type !== 'itemBarcode' && type !== 'footer'
  );
  elements.value.push(element);
  selectedId.value = element.id;
}

function removeSelected() {
  if (!selectedElement.value) return;
  elements.value = elements.value.filter((item) => item.id !== selectedId.value);
  selectedId.value = '';
}

function moveElement(id: string, x: number, y: number) {
  const element = elements.value.find((item) => item.id === id);
  if (!element) return;
  element.x = x;
  element.y = y;
}

function resizeElement(id: string, geometry: LabelElementGeometry) {
  const element = elements.value.find((item) => item.id === id);
  if (!element) return;
  Object.assign(element, geometry);
  normalizeSelected();
}

function normalizeSelected(sizeSource: 'width' | 'height' = 'width') {
  if (!selectedElement.value) return;
  const element = selectedElement.value;
  element.w = Math.min(form.widthMm, Math.max(1, Number(element.w) || 1));
  element.h = Math.min(form.heightMm, Math.max(1, Number(element.h) || 1));
  if (element.type === 'qrcode') {
    const requestedSize = sizeSource === 'height' ? element.h : element.w;
    const size = Math.min(form.widthMm, form.heightMm, Math.max(5, requestedSize));
    element.w = size;
    element.h = size;
  }
  if (element.type === 'itemBarcode') {
    element.w = Math.min(form.widthMm, Math.max(15, element.w));
    element.h = Math.min(form.heightMm, Math.max(5, element.h));
  }
  element.x = roundMm(Math.min(Math.max(0, element.x), Math.max(0, form.widthMm - element.w)));
  element.y = roundMm(Math.min(Math.max(0, element.y), Math.max(0, form.heightMm - element.h)));
}

function fitElementsToLabel() {
  for (const element of elements.value) {
    element.w = Math.min(element.w, form.widthMm);
    element.h = Math.min(element.h, form.heightMm);
    if (element.type === 'qrcode') {
      const size = Math.min(element.w, element.h);
      element.w = size;
      element.h = size;
    }
    element.x = Math.min(element.x, Math.max(0, form.widthMm - element.w));
    element.y = Math.min(element.y, Math.max(0, form.heightMm - element.h));
  }
  if (form.marginMm * 2 >= Math.min(form.widthMm, form.heightMm)) {
    form.marginMm = Math.max(0, Math.min(form.marginMm, Math.min(form.widthMm, form.heightMm) / 2 - 0.5));
  }
  form.qrSizeMm = Math.min(form.qrSizeMm, form.widthMm - form.marginMm * 2, form.heightMm - form.marginMm * 2);
}

function validate() {
  if (!form.name.trim()) return '请填写模板名称';
  if (form.widthMm < 15 || form.widthMm > 100 || form.heightMm < 15 || form.heightMm > 100) {
    return '标签宽高必须在 15~100mm 之间';
  }
  if (form.marginMm < 0 || form.marginMm > 10 || form.marginMm * 2 >= Math.min(form.widthMm, form.heightMm)) {
    return '页边距超出标签可打印区域';
  }
  const availableWidth = form.widthMm - form.marginMm * 2;
  const availableHeight = form.heightMm - form.marginMm * 2;
  if (form.qrSizeMm < 5 || form.qrSizeMm > availableWidth || form.qrSizeMm > availableHeight) {
    return '旧版二维码尺寸超出标签可打印区域';
  }
  if (form.fontSizePt < 4 || form.fontSizePt > 20) return '默认字号必须在 4~20pt 之间';
  if ((form.footerText || '').length > 200) return '底部文案不能超过 200 个字符';
  if (elements.value.length === 0) return '请至少添加一个溯源二维码或单件码条码';
  const ids = new Set<string>();
  let qrCount = 0;
  let itemBarcodeCount = 0;
  for (const element of elements.value) {
    if (!element.id || ids.has(element.id)) return '元素 ID 不能为空或重复';
    ids.add(element.id);
    if (
      element.x < 0 ||
      element.y < 0 ||
      element.w <= 0 ||
      element.h <= 0 ||
      element.x + element.w > form.widthMm + 0.01 ||
      element.y + element.h > form.heightMm + 0.01
    ) {
      return `「${fieldLabels[element.type]}」超出标签范围，请调整`;
    }
    if (element.fontSizePt < 4 || element.fontSizePt > 20) return '元素字号必须在 4~20pt 之间';
    if (element.type === 'qrcode') {
      qrCount++;
      if (Math.abs(element.w - element.h) > 0.01 || element.w < 5) return '二维码必须为不小于 5mm 的正方形';
    }
    if (element.type === 'itemBarcode') {
      itemBarcodeCount++;
      if (element.w < 15 || element.h < 5) return '单件码 Code128 不能小于 15mm × 5mm';
    }
  }
  if (qrCount === 0 && itemBarcodeCount === 0) return '请至少添加一个溯源二维码或单件码条码';
  return '';
}

async function save() {
  const error = validate();
  if (error) {
    ElMessage.warning(error);
    return;
  }
  saving.value = true;
  try {
    const textTypes = [
      ...new Set(
        elements.value.filter((item) => item.type !== 'qrcode' && item.type !== 'itemBarcode' && item.type !== 'footer').map((item) => item.type)
      )
    ];
    const design: QrcodeLabelDesign = {
      version: 1,
      elements: elements.value.map((item) => ({ ...item }))
    };
    const payload: QrcodePrintTemplate = {
      ...form,
      name: form.name.trim(),
      showFields: JSON.stringify(textTypes.length ? textTypes : defaultFields),
      designJson: JSON.stringify(design)
    };
    const res: any = await savePrintTemplate(payload, editingId.value);
    ElMessage.success('模板已保存');
    const savedId = Number(res.data ?? editingId.value);
    await loadTemplates();
    const saved = templates.value.find((item) => Number(item.id) === savedId);
    if (saved) editTemplate(saved);
  } finally {
    saving.value = false;
  }
}

async function removeTemplate(row: QrcodePrintTemplate) {
  await ElMessageBox.confirm(`确认删除模板「${row.name}」？`, '提示', { type: 'warning' });
  await deletePrintTemplate(Number(row.id));
  ElMessage.success('模板已删除');
  if (editingId.value === row.id) startCreate();
  await loadTemplates();
}
</script>

<style scoped>
.template-layout {
  display: grid;
  grid-template-columns: 248px minmax(0, 1fr);
  gap: 18px;
}

.template-side {
  padding-right: 16px;
  border-right: 1px solid #ebeef5;
}

.editor-main {
  min-width: 0;
}

.section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

.template-settings {
  display: flex;
  align-items: flex-end;
  gap: 14px;
  margin-bottom: 14px;
}

.template-settings label,
.legacy-grid label {
  display: flex;
  flex-direction: column;
  gap: 5px;
  color: #606266;
  font-size: 12px;
}

.name-field {
  flex: 1;
}

.default-field {
  padding-bottom: 6px;
}

.designer-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 248px;
  gap: 14px;
}

.canvas-column {
  min-width: 0;
}

.field-palette {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
}

.palette-title {
  margin-right: 4px;
  color: #606266;
  font-size: 12px;
  font-weight: 600;
}

.inspector {
  padding: 14px;
  background: #f8fafc;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
}

.inspector-title {
  margin-bottom: 12px;
  color: #303133;
  font-size: 14px;
  font-weight: 600;
}

.position-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
  margin-bottom: 12px;
}

.position-grid label,
.inspector-row,
.footer-field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  color: #606266;
  font-size: 12px;
}

.inspector-row {
  flex-direction: row;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.inspector-row .el-select {
  width: 150px;
}

.qr-level-hint {
  margin: -4px 0 12px;
  color: #909399;
  font-size: 11px;
  line-height: 1.5;
}

.align-row {
  align-items: flex-start;
  flex-direction: column;
}

.footer-field {
  margin-top: 4px;
}

.legacy-settings {
  margin-top: 12px;
}

.legacy-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.w-full {
  width: 100%;
}

.mt-3 {
  margin-top: 12px;
}

.mt-4 {
  margin-top: 16px;
}

@media (max-width: 1180px) {
  .template-layout {
    grid-template-columns: 210px minmax(0, 1fr);
  }

  .designer-grid {
    grid-template-columns: minmax(0, 1fr) 220px;
  }
}
</style>
