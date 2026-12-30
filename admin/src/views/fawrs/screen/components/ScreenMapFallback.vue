<template>
  <div class="map-fallback">
    <div v-for="item in items" :key="item.name" class="province-line">
      <span class="province-name">{{ item.name }}</span>
      <span class="province-track"><i :style="{ width: width(item.value) }"></i></span>
      <strong>{{ item.value }}</strong>
    </div>
    <div v-if="!items.length" class="province-empty">今日暂无省级销售数据</div>
  </div>
</template>

<script setup lang="ts">
import type { ScreenProvince } from '@/api/fawrs/screen';
const props = defineProps<{ items: ScreenProvince[] }>();
function width(value: number): string {
  const max = Math.max(1, ...props.items.map((item) => Number(item.value) || 0));
  return `${Math.max(2, Math.round((Number(value) / max) * 100))}%`;
}
</script>

<style scoped>
.map-fallback { height: 100%; overflow: hidden; padding: 8px 10px; box-sizing: border-box; }
.province-line { display: grid; grid-template-columns: 86px 1fr 42px; align-items: center; gap: 10px; padding: 8px 0; font-size: 13px; }
.province-name { color: #93a79e; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.province-track { height: 8px; background: rgba(151, 224, 203, 0.07); }
.province-track i { display: block; height: 100%; background: #87e8d0; }
.province-line strong { color: #edf4ef; text-align: right; font-family: 'Roboto Mono', monospace; }
.province-empty { padding-top: 80px; text-align: center; color: #6f857b; }
</style>
