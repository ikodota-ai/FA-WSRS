<template>
  <div class="screen-wrap">
    <div class="screen-stage" :style="stageStyle">
      <header class="screen-header">
        <div class="header-meta">
          <span>{{ nowText }}</span>
          <span>门店 {{ stats.storeCount }} · 仓库 {{ stats.warehouseCount }}</span>
        </div>
        <div class="header-title">
          <span class="title-line"></span>
          <h1>{{ title }}经营指挥舱</h1>
          <span class="title-line"></span>
        </div>
        <div class="header-actions">
          <div class="channel-switch">
            <button
              v-for="option in CHANNEL_OPTIONS"
              :key="option.value"
              type="button"
              :class="{ active: channel === option.value }"
              @click="changeChannel(option.value)"
            >{{ option.label }}</button>
          </div>
          <button type="button" class="icon-button" title="立即刷新" @click="refreshAll">刷新</button>
          <button type="button" class="icon-button" :title="isFullscreen ? '退出全屏' : '进入全屏'" @click="toggleFullscreen">
            {{ isFullscreen ? '退出' : '全屏' }}
          </button>
        </div>
      </header>

      <section class="kpi-row">
        <article class="kpi-card">
          <span class="kpi-index">01</span>
          <div><p>今日净件数</p><strong>{{ stats.today.netQty }}</strong><em>退货已回写原销售单</em></div>
        </article>
        <article class="kpi-card">
          <span class="kpi-index">02</span>
          <div><p>今日销售额</p><strong>¥{{ formatAmount(stats.today.totalAmount) }}</strong><em>吊牌价口径</em></div>
        </article>
        <article class="kpi-card">
          <span class="kpi-index">03</span>
          <div><p>今日销售单数</p><strong>{{ stats.today.orderCount }}</strong><em>{{ channelHint }}</em></div>
        </article>
        <article class="kpi-card">
          <span class="kpi-index">04</span>
          <div><p>累计净销量</p><strong>{{ stats.total.netQty }}</strong><em>累计销售额 ¥{{ formatAmount(stats.total.totalAmount) }} · {{ stats.total.orderCount }} 单</em></div>
        </article>
      </section>

      <div v-if="errorText" class="screen-error" role="status">{{ errorText }}</div>
      <div v-else class="screen-updated">
        {{ loadingStats || loadingEvents ? '正在刷新…' : `更新于 ${lastUpdated}` }}
      </div>

      <main class="screen-body">
        <ScreenPanel title="近 7 日净销量" hint="按销售单日 · 退货回写原单" class="trend-panel">
          <ScreenChart :option="trendOption" :pixel-ratio="pixelRatio" :empty="!stats.trend7d.some((row) => row.netQty)" />
        </ScreenPanel>

        <ScreenPanel title="组织 TOP5" hint="今日净件数" class="org-panel">
          <ScreenChart :option="orgOption" :pixel-ratio="pixelRatio" :empty="!stats.storeTop.length" />
        </ScreenPanel>

        <ScreenPanel title="全国销售分布" hint="今日净件数" class="map-panel">
          <template #extra>
            <button type="button" class="mini-switch" :class="{ active: centerMode === 'MAP' }" @click="centerMode = 'MAP'">地域</button>
            <button type="button" class="mini-switch" :class="{ active: centerMode === 'PRODUCT' }" @click="centerMode = 'PRODUCT'">商品</button>
          </template>
          <ScreenMap v-if="centerMode === 'MAP'" :items="stats.provinceAgg" :pixel-ratio="pixelRatio" :reduce-motion="reduceMotion" />
          <ScreenChart v-else :option="centerProductOption" :pixel-ratio="pixelRatio" :empty="!stats.productTop.length" empty-text="今日暂无商品销售" />
        </ScreenPanel>

        <ScreenPanel title="来源占比" hint="今日净件数" class="source-panel">
          <SourceShare :items="sourceItems" />
        </ScreenPanel>

        <ScreenPanel title="商品 TOP5" hint="今日净件数" class="product-panel">
          <ScreenChart :option="productOption" :pixel-ratio="pixelRatio" :empty="!stats.productTop.length" />
        </ScreenPanel>

        <ScreenPanel title="实时业务事件" hint="销售 / 退货 / 导入" class="event-panel">
          <EventStream :events="events" :flash-key="flashKey" @pause-change="onEventPauseChange" />
        </ScreenPanel>
      </main>
    </div>
  </div>
</template>

<script setup name="FawrsScreen" lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import * as echarts from 'echarts';
import {
  getScreenEvents,
  getScreenStats,
  type ScreenChannel,
  type ScreenEvent,
  type ScreenStats
} from '@/api/fawrs/screen';
import ScreenPanel from './components/ScreenPanel.vue';
import ScreenChart from './components/ScreenChart.vue';
import ScreenMap from './components/ScreenMap.vue';
import SourceShare from './components/SourceShare.vue';
import EventStream from './components/EventStream.vue';
import {
  CHANNEL_OPTIONS,
  channelLabel,
  chartPixelRatio,
  formatAmount,
  stageScale
} from './screenUtils';

const title = import.meta.env.VITE_APP_TITLE;
function emptyStats(): ScreenStats {
  return {
    channel: 'ALL',
    today: { orderCount: 0, netQty: 0, totalAmount: '0.00' },
    total: { orderCount: 0, netQty: 0, totalAmount: '0.00' },
    storeCount: 0,
    warehouseCount: 0,
    provinceAgg: [],
    storeTop: [],
    productTop: [],
    recentOrders: [],
    trend7d: [],
    sourceAgg: [
      { channel: 'STORE', orderCount: 0, netQty: 0, totalAmount: '0.00' },
      { channel: 'WAREHOUSE', orderCount: 0, netQty: 0, totalAmount: '0.00' },
      { channel: 'MALL', orderCount: 0, netQty: 0, totalAmount: '0.00' }
    ]
  };
}

const stats = ref<ScreenStats>(emptyStats());
const events = ref<ScreenEvent[]>([]);
const channel = ref<ScreenChannel>('ALL');
const centerMode = ref<'MAP' | 'PRODUCT'>('MAP');
const nowText = ref('');
const lastUpdated = ref('--:--:--');
const errorText = ref('');
const scale = ref(1);
const pixelRatio = ref(1);
const reduceMotion = ref(false);
const isFullscreen = ref(false);
const flashKey = ref('');
const eventsPaused = ref(false);
const loadingStats = ref(false);
const loadingEvents = ref(false);

let clockTimer: ReturnType<typeof setInterval> | null = null;
let statsTimer: ReturnType<typeof setInterval> | null = null;
let eventTimer: ReturnType<typeof setInterval> | null = null;
let flashTimer: ReturnType<typeof setTimeout> | null = null;
let statsRequestSeq = 0;
let eventRequestSeq = 0;

const stageStyle = computed(() => ({
  transform: `translate(-50%, -50%) scale(${scale.value})`
}));
const sourceItems = computed(() => stats.value.sourceAgg?.length
  ? stats.value.sourceAgg
  : emptyStats().sourceAgg);
const channelHint = computed(() => channelLabel(channel.value));

const AXIS_COLOR = '#7F958B';
const SPLIT_COLOR = 'rgba(151, 224, 203, 0.09)';

function horizontalBarOption(
  rows: { name: string; value: number; color?: string }[],
  defaultColor: string
): echarts.EChartsOption {
  return {
    animation: !reduceMotion.value,
    grid: { left: 6, right: 34, top: 8, bottom: 8, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    xAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: AXIS_COLOR, fontSize: 11 },
      splitLine: { lineStyle: { color: SPLIT_COLOR } },
      axisLine: { show: false },
      axisTick: { show: false }
    },
    yAxis: {
      type: 'category',
      inverse: true,
      data: rows.map((row) => row.name),
      axisLabel: { color: '#B8C8C0', fontSize: 12, width: 118, overflow: 'truncate' },
      axisLine: { show: false },
      axisTick: { show: false }
    },
    series: [{
      type: 'bar',
      barWidth: 11,
      data: rows.map((row) => ({
        value: row.value,
        itemStyle: { color: row.color || defaultColor, borderRadius: [0, 3, 3, 0] }
      })),
      label: { show: true, position: 'right', color: '#DCE8E1', fontSize: 11 }
    }]
  };
}

const trendOption = computed<echarts.EChartsOption>(() => ({
  animation: !reduceMotion.value,
  grid: { left: 12, right: 16, top: 28, bottom: 10, containLabel: true },
  tooltip: {
    trigger: 'axis',
    formatter: (params: any) => {
      const index = params[0]?.dataIndex ?? 0;
      const row = stats.value.trend7d[index];
      return `${row?.bizDate || ''}<br/>净件数：${row?.netQty ?? 0}<br/>销售额：¥${formatAmount(row?.totalAmount)}<br/>单数：${row?.orderCount ?? 0}`;
    }
  },
  xAxis: {
    type: 'category',
    data: stats.value.trend7d.map((row) => row.bizDate.slice(5)),
    axisLabel: { color: AXIS_COLOR, fontSize: 11 },
    axisLine: { lineStyle: { color: SPLIT_COLOR } },
    axisTick: { show: false }
  },
  yAxis: {
    type: 'value',
    minInterval: 1,
    axisLabel: { color: AXIS_COLOR, fontSize: 11 },
    splitLine: { lineStyle: { color: SPLIT_COLOR } }
  },
  series: [{
    type: 'bar',
    barWidth: 18,
    data: stats.value.trend7d.map((row) => row.netQty),
    itemStyle: { color: '#87E8D0', borderRadius: [3, 3, 0, 0] },
    emphasis: { itemStyle: { color: '#B7F5E5' } }
  }]
}));

const orgOption = computed(() => horizontalBarOption(stats.value.storeTop.map((item) => ({
  name: item.storeName,
  value: Number(item.netQty),
  color: item.channel === 'WAREHOUSE' ? '#E8C468' : item.channel === 'MALL' ? '#FF7B72' : '#87E8D0'
})), '#87E8D0'));

const productOption = computed(() => horizontalBarOption(stats.value.productTop.map((item) => ({
  name: item.productName,
  value: Number(item.netQty)
})), '#87E8D0'));

const centerProductOption = computed(() => horizontalBarOption(stats.value.productTop.map((item) => ({
  name: `${item.productName} / ${item.productCode}`,
  value: Number(item.netQty)
})), '#6EA8FE'));

async function loadStats() {
  if (loadingStats.value || document.hidden) return;
  const requestSeq = ++statsRequestSeq;
  const requestChannel = channel.value;
  loadingStats.value = true;
  try {
    const { data } = await getScreenStats(requestChannel);
    if (requestSeq !== statsRequestSeq || requestChannel !== channel.value) return;
    stats.value = data;
    errorText.value = '';
    lastUpdated.value = new Date().toLocaleTimeString('zh-CN', { hour12: false });
  } catch (error) {
    if (requestSeq !== statsRequestSeq || requestChannel !== channel.value) return;
    errorText.value = '统计刷新失败，已保留上次数据';
  } finally {
    if (requestSeq === statsRequestSeq) loadingStats.value = false;
  }
}

async function loadEvents() {
  if (loadingEvents.value || eventsPaused.value || document.hidden) return;
  const requestSeq = ++eventRequestSeq;
  const requestChannel = channel.value;
  loadingEvents.value = true;
  try {
    const { data } = await getScreenEvents({ channel: requestChannel, limit: 40, direction: 'ALL' });
    if (requestSeq !== eventRequestSeq || requestChannel !== channel.value) return;
    const previousKeys = new Set(events.value.map((event) => event.eventKey));
    const newestSale = previousKeys.size
      ? data.find((event) => event.direction === 'SALE' && !previousKeys.has(event.eventKey))
      : undefined;
    if (newestSale) {
      flashKey.value = newestSale.eventKey;
      if (flashTimer) clearTimeout(flashTimer);
      flashTimer = setTimeout(() => { flashKey.value = ''; }, 2500);
    }
    events.value = data;
  } catch (error) {
    if (requestSeq !== eventRequestSeq || requestChannel !== channel.value) return;
    errorText.value = '事件刷新失败，已保留上次列表';
  } finally {
    if (requestSeq === eventRequestSeq) loadingEvents.value = false;
  }
}

function changeChannel(value: ScreenChannel) {
  if (channel.value === value) return;
  channel.value = value;
  events.value = [];
  statsRequestSeq += 1;
  eventRequestSeq += 1;
  loadingStats.value = false;
  loadingEvents.value = false;
  loadStats();
  loadEvents();
}

function refreshAll() {
  loadStats();
  loadEvents();
}

function onEventPauseChange(paused: boolean) {
  eventsPaused.value = paused;
  if (!paused) loadEvents();
}

function updateClock() {
  const now = new Date();
  const pad = (value: number) => String(value).padStart(2, '0');
  nowText.value = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())} ${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}`;
}

function updateViewport() {
  scale.value = stageScale(window.innerWidth, window.innerHeight);
  const nextRatio = chartPixelRatio(window.devicePixelRatio || 1, scale.value);
  if (Math.abs(nextRatio - pixelRatio.value) >= 0.2 || nextRatio === 2) {
    pixelRatio.value = nextRatio;
  }
}

async function toggleFullscreen() {
  if (document.fullscreenElement) {
    await document.exitFullscreen();
  } else {
    await document.documentElement.requestFullscreen();
  }
}

function onVisibilityChange() {
  if (!document.hidden) refreshAll();
}

function onFullscreenChange() {
  isFullscreen.value = Boolean(document.fullscreenElement);
}

onMounted(() => {
  reduceMotion.value = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  updateViewport();
  updateClock();
  clockTimer = setInterval(updateClock, 1000);
  window.addEventListener('resize', updateViewport);
  document.addEventListener('visibilitychange', onVisibilityChange);
  document.addEventListener('fullscreenchange', onFullscreenChange);
  refreshAll();
  statsTimer = setInterval(loadStats, 5000);
  eventTimer = setInterval(loadEvents, 8000);
});

onBeforeUnmount(() => {
  if (clockTimer) clearInterval(clockTimer);
  if (statsTimer) clearInterval(statsTimer);
  if (eventTimer) clearInterval(eventTimer);
  if (flashTimer) clearTimeout(flashTimer);
  window.removeEventListener('resize', updateViewport);
  document.removeEventListener('visibilitychange', onVisibilityChange);
  document.removeEventListener('fullscreenchange', onFullscreenChange);
});
</script>

<style scoped>
.screen-wrap {
  position: fixed;
  inset: 0;
  overflow: hidden;
  background: #08110f;
}
.screen-stage {
  position: absolute;
  left: 50%;
  top: 50%;
  width: 1920px;
  height: 1080px;
  transform-origin: center center;
  box-sizing: border-box;
  padding: 16px 24px 20px;
  display: flex;
  flex-direction: column;
  color: #edf4ef;
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
  background-color: #08110f;
  background-image:
    linear-gradient(rgba(151, 224, 203, 0.025) 1px, transparent 1px),
    linear-gradient(90deg, rgba(151, 224, 203, 0.025) 1px, transparent 1px),
    radial-gradient(ellipse at 50% 42%, rgba(40, 104, 84, 0.2), transparent 58%);
  background-size: 40px 40px, 40px 40px, 100% 100%;
}
.screen-header { height: 58px; flex: 0 0 58px; display: grid; grid-template-columns: 1fr auto 1fr; align-items: center; border-bottom: 1px solid rgba(151, 224, 203, 0.14); }
.header-meta { display: flex; flex-direction: column; gap: 4px; color: #6f857b; font-size: 12px; font-family: 'Roboto Mono', monospace; }
.header-title { display: flex; align-items: center; gap: 16px; }
.header-title h1 { margin: 0; font-size: 28px; font-weight: 600; letter-spacing: 5px; color: #edf4ef; white-space: nowrap; }
.title-line { width: 54px; height: 1px; background: linear-gradient(90deg, transparent, #87e8d0); }
.title-line:last-child { transform: rotate(180deg); }
.header-actions { justify-self: end; display: flex; align-items: center; gap: 8px; }
.channel-switch { display: flex; border: 1px solid rgba(151, 224, 203, 0.14); }
.channel-switch button { border: 0; background: transparent; color: #93a79e; padding: 7px 11px; font-size: 12px; cursor: pointer; }
.channel-switch button.active { color: #08110f; background: #87e8d0; }
.icon-button { border: 1px solid rgba(151, 224, 203, 0.16); background: transparent; color: #93a79e; padding: 7px 10px; font-size: 12px; cursor: pointer; }
.icon-button:hover, .mini-switch.active { color: #87e8d0; border-color: rgba(135, 232, 208, 0.4); }
.kpi-row { height: 94px; flex: 0 0 94px; display: grid; grid-template-columns: repeat(4, 1fr); gap: 14px; padding-top: 14px; }
.kpi-card { position: relative; display: flex; align-items: center; gap: 16px; padding: 10px 20px; border: 1px solid rgba(151, 224, 203, 0.12); background: rgba(16, 27, 24, 0.8); overflow: hidden; }
.kpi-card::after { content: ''; position: absolute; right: -24px; bottom: -38px; width: 110px; height: 110px; border: 1px solid rgba(135, 232, 208, 0.08); transform: rotate(45deg); }
.kpi-index { color: #36584c; font-size: 12px; font-family: 'Roboto Mono', monospace; align-self: flex-start; margin-top: 5px; }
.kpi-card p { margin: 0; color: #93a79e; font-size: 12px; }
.kpi-card strong { display: inline-block; margin-top: 2px; color: #edf4ef; font-size: 30px; line-height: 1.15; font-weight: 600; font-family: 'Bahnschrift', 'DIN Alternate', 'Roboto Mono', monospace; }
.kpi-card em { margin-left: 12px; color: #61766d; font-size: 11px; font-style: normal; }
.screen-error, .screen-updated { height: 22px; flex: 0 0 22px; padding-top: 5px; text-align: right; font-size: 11px; color: #61766d; }
.screen-error { color: #e8c468; }
.screen-body { flex: 1; min-height: 0; display: grid; gap: 14px; grid-template-columns: 390px minmax(0, 1fr) 450px; grid-template-rows: minmax(0, 1.55fr) minmax(210px, 0.85fr); }
.trend-panel { grid-column: 1; grid-row: 1; }
.org-panel { grid-column: 1; grid-row: 2; }
.map-panel { grid-column: 2; grid-row: 1; }
.source-panel { grid-column: 2; grid-row: 2; }
.product-panel { grid-column: 3; grid-row: 1; }
.event-panel { grid-column: 3; grid-row: 2; }
.mini-switch { border: 0; background: transparent; color: #6f857b; font-size: 11px; cursor: pointer; padding: 3px 6px; }
.mini-switch.active { color: #87e8d0; }
@media (prefers-reduced-motion: reduce) {
  .screen-stage *, .screen-stage *::before, .screen-stage *::after { animation-duration: 0.01ms !important; transition-duration: 0.01ms !important; }
}
</style>
