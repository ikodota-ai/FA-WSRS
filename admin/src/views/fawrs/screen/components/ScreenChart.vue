<template>
  <div class="chart-shell">
    <div ref="chartRef" class="chart-canvas"></div>
    <div v-if="empty" class="chart-empty">{{ emptyText }}</div>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts';

const props = withDefaults(defineProps<{
  option: echarts.EChartsOption;
  pixelRatio: number;
  empty?: boolean;
  emptyText?: string;
}>(), {
  empty: false,
  emptyText: '暂无数据'
});

const chartRef = ref<HTMLDivElement>();
let chart: echarts.ECharts | null = null;
let observer: ResizeObserver | null = null;

function rebuild() {
  chart?.dispose();
  chart = null;
  if (!chartRef.value) return;
  chart = echarts.init(chartRef.value, undefined, { devicePixelRatio: props.pixelRatio });
  chart.setOption(props.option);
}

onMounted(() => {
  rebuild();
  if (typeof ResizeObserver !== 'undefined' && chartRef.value) {
    observer = new ResizeObserver(() => chart?.resize());
    observer.observe(chartRef.value);
  }
});

watch(() => props.option, (option) => {
  chart?.setOption(option, { notMerge: true });
}, { deep: true });

watch(() => props.pixelRatio, rebuild);

onBeforeUnmount(() => {
  observer?.disconnect();
  observer = null;
  chart?.dispose();
  chart = null;
});
</script>

<style scoped>
.chart-shell { position: relative; width: 100%; height: 100%; min-height: 0; }
.chart-canvas { width: 100%; height: 100%; }
.chart-empty {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  color: #6f857b;
  font-size: 13px;
  pointer-events: none;
}
</style>
