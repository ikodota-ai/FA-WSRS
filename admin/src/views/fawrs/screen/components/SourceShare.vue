<template>
  <div class="source-share">
    <div class="share-bar" aria-label="今日来源净销量占比">
      <span
        v-for="item in items"
        :key="item.channel"
        :style="{ width: percents[item.channel] + '%', background: colors[item.channel] }"
      ></span>
    </div>
    <div class="share-legend">
      <div v-for="item in items" :key="item.channel" class="legend-item">
        <i :style="{ background: colors[item.channel] }"></i>
        <span>{{ channelLabel(item.channel) }}</span>
        <strong>{{ item.netQty }}</strong>
        <em>{{ percents[item.channel] }}%</em>
      </div>
    </div>
    <div v-if="!hasPositive" class="share-empty">今日暂无可比较的正净销量，实际值仍在上方显示</div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import type { ScreenSourceAgg } from '@/api/fawrs/screen';
import { channelLabel, sourceSharePercents } from '../screenUtils';

const props = defineProps<{ items: ScreenSourceAgg[] }>();
const colors: Record<string, string> = {
  STORE: '#87E8D0',
  WAREHOUSE: '#E8C468',
  MALL: '#FF7B72'
};
const percents = computed(() => sourceSharePercents(props.items));
const hasPositive = computed(() => props.items.some((item) => Number(item.netQty) > 0));
</script>

<style scoped>
.source-share { height: 100%; display: flex; flex-direction: column; justify-content: center; gap: 16px; }
.share-bar { display: flex; height: 10px; gap: 3px; background: rgba(151, 224, 203, 0.06); overflow: hidden; }
.share-bar span { height: 100%; transition: width 0.45s ease; }
.share-legend { display: grid; grid-template-columns: repeat(3, 1fr); gap: 12px; }
.legend-item { display: grid; grid-template-columns: 8px 1fr auto auto; align-items: center; gap: 7px; font-size: 13px; color: #93a79e; }
.legend-item i { width: 7px; height: 7px; border-radius: 50%; }
.legend-item strong { color: #edf4ef; font-family: 'Bahnschrift', 'DIN Alternate', 'Roboto Mono', monospace; font-size: 20px; }
.legend-item em { color: #6f857b; font-style: normal; font-size: 12px; }
.share-empty { color: #6f857b; font-size: 12px; }
@media (prefers-reduced-motion: reduce) { .share-bar span { transition: none; } }
</style>
