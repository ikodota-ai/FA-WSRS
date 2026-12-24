<template>
  <div class="canvas-stage">
    <div class="label-canvas" :style="{ width: `${widthMm * scale}px`, height: `${heightMm * scale}px` }" @pointerdown.self="emit('select', '')">
      <div
        v-for="element in elements"
        :key="element.id"
        class="design-element"
        :class="{ selected: element.id === selectedId, 'is-qr': element.type === 'qrcode' }"
        :style="elementStyle(element)"
        @pointerdown.stop="startDrag($event, element)"
      >
        <span v-if="element.type === 'qrcode'" class="qr-mark">QR</span>
        <span v-else-if="element.type === 'itemBarcode'" class="barcode-mark" />
        <span v-else class="element-text" :style="textStyle(element)">{{ previewText(element) }}</span>
        <template v-if="element.id === selectedId">
          <span
            v-for="handle in resizeHandles(element)"
            :key="handle"
            :class="['resize-handle', `handle-${handle}`]"
            @pointerdown.stop.prevent="startResize($event, element, handle)"
          />
        </template>
      </div>
    </div>
    <div class="canvas-caption">拖动元素定位 · 拖动手柄缩放 · 自动限制在标签内 · 画布 {{ scale.toFixed(1) }}px/mm</div>
  </div>
</template>

<script setup lang="ts">
import type { CSSProperties } from 'vue';
import type { QrcodeLabelElement, QrcodeLabelFieldType } from '@/api/fawrs/qrcode';
import { resizeLabelElement, type ResizeHandle } from './labelDesignGeometry';

const props = defineProps<{
  widthMm: number;
  heightMm: number;
  scale: number;
  elements: QrcodeLabelElement[];
  selectedId?: string;
  footerText?: string;
}>();

const emit = defineEmits<{
  (e: 'select', id: string): void;
  (e: 'move', id: string, x: number, y: number): void;
  (e: 'resize', id: string, geometry: { x: number; y: number; w: number; h: number }): void;
}>();

const allHandles: ResizeHandle[] = ['nw', 'n', 'ne', 'e', 'se', 's', 'sw', 'w'];
const qrHandles: ResizeHandle[] = ['nw', 'ne', 'se', 'sw'];

const samples: Record<QrcodeLabelFieldType, string> = {
  qrcode: '',
  itemBarcode: '',
  brand: '测试品牌',
  productCode: 'KX001',
  productName: '轻量跑鞋',
  colorName: '黑色',
  sizeName: '40码',
  retailPrice: '199.00',
  barcode: '690000000001',
  traceCode: 'SY0001',
  itemCode: '690000000001-00000001',
  footer: '正品溯源，扫码核验'
};

const labels: Partial<Record<QrcodeLabelFieldType, string>> = {
  brand: '品牌',
  productCode: '货号',
  productName: '品名',
  colorName: '颜色',
  sizeName: '尺码',
  retailPrice: '吊牌价',
  barcode: '条码',
  traceCode: '溯源码',
  itemCode: '单件码',
  itemBarcode: '单件码条码'
};

function elementStyle(element: QrcodeLabelElement): CSSProperties {
  return {
    left: `${element.x * props.scale}px`,
    top: `${element.y * props.scale}px`,
    width: `${element.w * props.scale}px`,
    height: `${element.h * props.scale}px`
  };
}

function textStyle(element: QrcodeLabelElement): CSSProperties {
  return {
    fontSize: `${(element.fontSizePt * props.scale * 25.4) / 72}px`,
    fontWeight: element.bold ? 700 : 400,
    textAlign: element.align,
    lineHeight: `${element.h * props.scale}px`
  };
}

function previewText(element: QrcodeLabelElement) {
  const value = element.type === 'footer' ? props.footerText || samples.footer : samples[element.type];
  return element.showLabel && labels[element.type] ? `${labels[element.type]}：${value}` : value;
}

function startDrag(event: PointerEvent, element: QrcodeLabelElement) {
  if (event.button !== 0) return;
  emit('select', element.id);
  const startClientX = event.clientX;
  const startClientY = event.clientY;
  const originX = element.x;
  const originY = element.y;
  const maxX = Math.max(0, props.widthMm - element.w);
  const maxY = Math.max(0, props.heightMm - element.h);

  const onMove = (moveEvent: PointerEvent) => {
    const deltaX = (moveEvent.clientX - startClientX) / props.scale;
    const deltaY = (moveEvent.clientY - startClientY) / props.scale;
    const nextX = Math.min(maxX, Math.max(0, Math.round(originX + deltaX)));
    const nextY = Math.min(maxY, Math.max(0, Math.round(originY + deltaY)));
    emit('move', element.id, nextX, nextY);
  };
  const onUp = () => {
    window.removeEventListener('pointermove', onMove);
    window.removeEventListener('pointerup', onUp);
  };
  window.addEventListener('pointermove', onMove);
  window.addEventListener('pointerup', onUp);
}

function resizeHandles(element: QrcodeLabelElement): ResizeHandle[] {
  return element.type === 'qrcode' ? qrHandles : allHandles;
}

function startResize(event: PointerEvent, element: QrcodeLabelElement, handle: ResizeHandle) {
  if (event.button !== 0) return;
  emit('select', element.id);
  const startClientX = event.clientX;
  const startClientY = event.clientY;
  const origin = {
    type: element.type,
    x: element.x,
    y: element.y,
    w: element.w,
    h: element.h
  };

  const onMove = (moveEvent: PointerEvent) => {
    const deltaX = (moveEvent.clientX - startClientX) / props.scale;
    const deltaY = (moveEvent.clientY - startClientY) / props.scale;
    const geometry = resizeLabelElement(origin, handle, deltaX, deltaY, props.widthMm, props.heightMm);
    emit('resize', element.id, geometry);
  };
  const onUp = () => {
    window.removeEventListener('pointermove', onMove);
    window.removeEventListener('pointerup', onUp);
    window.removeEventListener('pointercancel', onUp);
  };
  window.addEventListener('pointermove', onMove);
  window.addEventListener('pointerup', onUp);
  window.addEventListener('pointercancel', onUp);
}
</script>

<style scoped>
.canvas-stage {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 400px;
  padding: 22px;
  background:
    linear-gradient(45deg, #eef1f4 25%, transparent 25%), linear-gradient(-45deg, #eef1f4 25%, transparent 25%),
    linear-gradient(45deg, transparent 75%, #eef1f4 75%), linear-gradient(-45deg, transparent 75%, #eef1f4 75%);
  background-position:
    0 0,
    0 8px,
    8px -8px,
    -8px 0;
  background-size: 16px 16px;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
}

.label-canvas {
  position: relative;
  flex: none;
  overflow: hidden;
  background: #fff;
  border: 1px solid #cfd6df;
  box-shadow: 0 8px 24px rgb(31 35 41 / 12%);
}

.design-element {
  position: absolute;
  box-sizing: border-box;
  overflow: visible;
  color: #1f2329;
  cursor: move;
  user-select: none;
  border: 1px dashed transparent;
}

.design-element:hover {
  border-color: #a0cfff;
}

.design-element.selected {
  z-index: 2;
  border: 1px solid #409eff;
  box-shadow: 0 0 0 2px rgb(64 158 255 / 14%);
}

.element-text {
  display: block;
  position: absolute;
  inset: 0;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  pointer-events: none;
}

.resize-handle {
  position: absolute;
  z-index: 4;
  width: 8px;
  height: 8px;
  box-sizing: border-box;
  background: #fff;
  border: 1px solid #409eff;
  border-radius: 1px;
}

.handle-nw {
  left: -5px;
  top: -5px;
  cursor: nwse-resize;
}
.handle-n {
  left: 50%;
  top: -5px;
  margin-left: -4px;
  cursor: ns-resize;
}
.handle-ne {
  right: -5px;
  top: -5px;
  cursor: nesw-resize;
}
.handle-e {
  right: -5px;
  top: 50%;
  margin-top: -4px;
  cursor: ew-resize;
}
.handle-se {
  right: -5px;
  bottom: -5px;
  cursor: nwse-resize;
}
.handle-s {
  left: 50%;
  bottom: -5px;
  margin-left: -4px;
  cursor: ns-resize;
}
.handle-sw {
  left: -5px;
  bottom: -5px;
  cursor: nesw-resize;
}
.handle-w {
  left: -5px;
  top: 50%;
  margin-top: -4px;
  cursor: ew-resize;
}

.is-qr {
  display: flex;
  align-items: center;
  justify-content: center;
  background: repeating-linear-gradient(45deg, #20242a 0 3px, #fff 3px 6px);
}

.barcode-mark {
  display: block;
  width: 100%;
  height: 100%;
  background: repeating-linear-gradient(90deg, #20242a 0 1px, #fff 1px 3px, #20242a 3px 4px, #fff 4px 7px);
}

.qr-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34%;
  height: 22%;
  background: #fff;
  color: #20242a;
  font-size: 10px;
  font-weight: 700;
  pointer-events: none;
}

.canvas-caption {
  margin-top: 14px;
  color: #909399;
  font-size: 12px;
}
</style>
