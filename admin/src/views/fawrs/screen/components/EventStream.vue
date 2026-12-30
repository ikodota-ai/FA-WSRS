<template>
  <div
    class="event-stream"
    @mouseenter="$emit('pause-change', true)"
    @mouseleave="$emit('pause-change', false)"
  >
    <div class="event-tabs" role="tablist" aria-label="事件方向筛选">
      <button
        v-for="tab in tabs"
        :key="tab.value"
        type="button"
        :class="{ active: direction === tab.value }"
        @click="direction = tab.value"
      >{{ tab.label }}</button>
    </div>
    <div class="event-list">
      <article
        v-for="event in visibleEvents"
        :key="event.eventKey"
        class="event-row"
        :class="{ flash: event.eventKey === flashKey }"
      >
        <div class="event-line">
          <span class="event-type" :style="{ color: EVENT_COLORS[event.eventType] || '#93A79E' }">
            {{ eventTypeLabel(event.eventType) }}
          </span>
          <time>{{ timeText(event.createTime) }}</time>
        </div>
        <div class="event-org" :title="orgText(event)">{{ orgText(event) }}</div>
        <div class="event-product" :title="event.productSummary || ''">
          {{ event.productSummary || '未记录商品摘要' }}
        </div>
        <div class="event-foot">
          <span class="event-order" :title="orderText(event)">{{ orderText(event) }}</span>
          <strong :style="{ color: EVENT_COLORS[event.eventType] || '#EDF4EF' }">
            {{ formatEventQty(event.qty, event.direction) }}
          </strong>
          <span v-if="event.totalAmount !== null" class="event-amount">¥{{ formatAmount(event.totalAmount) }}</span>
        </div>
      </article>
      <div v-if="!visibleEvents.length" class="event-empty">
        {{ direction === 'ALL' ? '暂无业务事件' : `暂无${activeLabel}事件` }}
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import type { ScreenDirection, ScreenEvent } from '@/api/fawrs/screen';
import { EVENT_COLORS, eventTypeLabel, filterEvents, formatAmount, formatEventQty } from '../screenUtils';

const props = defineProps<{ events: ScreenEvent[]; flashKey: string }>();
defineEmits<{ (event: 'pause-change', value: boolean): void }>();

const tabs: { value: ScreenDirection; label: string }[] = [
  { value: 'ALL', label: '全部' },
  { value: 'SALE', label: '销售' },
  { value: 'RETURN', label: '退货' },
  { value: 'IMPORT', label: '导入' }
];
const direction = ref<ScreenDirection>('ALL');
const visibleEvents = computed(() => filterEvents(props.events, direction.value));
const activeLabel = computed(() => tabs.find((tab) => tab.value === direction.value)?.label || '');

function timeText(value: string): string {
  return value ? value.slice(11, 19) : '--:--:--';
}

function orgText(event: ScreenEvent): string {
  const warehouse = event.warehouseName ? ` · ${event.warehouseName}` : '';
  const operator = event.operatorName ? ` · ${event.operatorName}` : '';
  return `${event.orgName || '未知组织'}${warehouse}${operator}`;
}

function orderText(event: ScreenEvent): string {
  if (event.direction === 'RETURN') {
    return `退货 ${event.returnNo || '-'} / 原单 ${event.orderNo || '-'}`;
  }
  if (event.direction === 'IMPORT') {
    return `外部单 ${event.externalOrderNo || event.orderNo || '-'}`;
  }
  return event.externalOrderNo ? `${event.orderNo || '-'} / ${event.externalOrderNo}` : (event.orderNo || '-');
}
</script>

<style scoped>
.event-stream { height: 100%; min-height: 0; display: flex; flex-direction: column; gap: 8px; }
.event-tabs { display: flex; gap: 4px; flex: 0 0 26px; }
.event-tabs button {
  border: 1px solid transparent;
  background: transparent;
  color: #6f857b;
  padding: 3px 12px;
  font-size: 12px;
  cursor: pointer;
}
.event-tabs button.active { color: #87e8d0; border-color: rgba(135, 232, 208, 0.25); background: rgba(135, 232, 208, 0.07); }
.event-list { flex: 1; min-height: 0; overflow-y: auto; scrollbar-width: thin; scrollbar-color: rgba(135, 232, 208, 0.2) transparent; }
.event-row { padding: 8px 4px 9px; border-bottom: 1px solid rgba(151, 224, 203, 0.08); }
.event-row.flash { animation: event-flash 2.4s ease-out; }
.event-line, .event-foot { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.event-type { font-size: 12px; font-weight: 600; }
.event-line time { color: #61766d; font-size: 11px; font-family: 'Roboto Mono', monospace; }
.event-org { margin-top: 4px; color: #dce8e1; font-size: 13px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.event-product { margin-top: 2px; color: #7f958b; font-size: 11px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.event-foot { margin-top: 5px; }
.event-order { flex: 1; min-width: 0; color: #61766d; font-size: 10px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.event-foot strong { font-size: 15px; font-family: 'Bahnschrift', 'Roboto Mono', monospace; }
.event-amount { min-width: 66px; text-align: right; color: #93a79e; font-size: 11px; font-family: 'Roboto Mono', monospace; }
.event-empty { padding-top: 70px; text-align: center; color: #61766d; font-size: 13px; }
@keyframes event-flash { 0% { background: rgba(135, 232, 208, 0.18); } 100% { background: transparent; } }
@media (prefers-reduced-motion: reduce) { .event-row.flash { animation: none; } }
</style>
