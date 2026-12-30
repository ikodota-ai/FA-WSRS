<template>
  <div class="map-wrap">
    <ScreenMapFallback v-if="mapFailed" :items="items" />
    <div v-else-if="!mapReady" class="map-loading">地图资源加载中，销售统计不受影响</div>
    <ScreenChart v-else :option="mapOption" :pixel-ratio="pixelRatio" :empty="!items.length" empty-text="今日暂无省级销售" />
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import * as echarts from 'echarts';
import type { ScreenProvince } from '@/api/fawrs/screen';
import ScreenChart from './ScreenChart.vue';
import ScreenMapFallback from './ScreenMapFallback.vue';
import { mapProvinceName } from '../screenUtils';

const props = defineProps<{
  items: ScreenProvince[];
  pixelRatio: number;
  reduceMotion: boolean;
}>();

const MAP_URL = 'https://geo.datav.aliyun.com/areas_v3/bound/100000_full.json';
const mapReady = ref(false);
const mapFailed = ref(false);
let controller: AbortController | null = null;

const mapOption = computed<echarts.EChartsOption>(() => {
  const max = Math.max(1, ...props.items.map((item) => Number(item.value) || 0));
  return {
    animation: !props.reduceMotion,
    tooltip: {
      trigger: 'item',
      formatter: (params: any) => `${params.name}<br/>净件数：${Number(params.value || 0)}`
    },
    visualMap: {
      min: 0,
      max,
      left: 12,
      bottom: 12,
      text: ['高', '低'],
      textStyle: { color: '#93A79E' },
      inRange: { color: ['#10251F', '#1E5D4D', '#4EA88F', '#87E8D0'] },
      calculable: true
    },
    series: [{
      type: 'map',
      map: 'china',
      roam: false,
      zoom: 1.08,
      label: { show: false },
      itemStyle: { areaColor: '#10251F', borderColor: 'rgba(135, 232, 208, 0.42)' },
      emphasis: {
        label: { show: true, color: '#EDF4EF' },
        itemStyle: { areaColor: '#2C7C67' }
      },
      data: props.items.map((item) => ({ ...item, name: mapProvinceName(item.name) }))
    }]
  };
});

onMounted(async () => {
  controller = new AbortController();
  try {
    const response = await fetch(MAP_URL, { signal: controller.signal });
    if (!response.ok) throw new Error(`map ${response.status}`);
    const geoJson = await response.json();
    echarts.registerMap('china', geoJson as any);
    mapReady.value = true;
  } catch (error) {
    if ((error as Error).name !== 'AbortError') mapFailed.value = true;
  }
});

onBeforeUnmount(() => {
  controller?.abort();
  controller = null;
});
</script>

<style scoped>
.map-wrap { height: 100%; min-height: 0; }
.map-loading { height: 100%; display: grid; place-items: center; color: #6f857b; font-size: 13px; }
</style>
