<template>
  <div class="screen-wrap">
    <div class="screen-stage" :style="stageStyle">
      <div class="screen-header">
        <div class="header-side">{{ nowText }}</div>
        <div class="header-title">{{ title }}销售大屏</div>
        <div class="header-side right">在营门店 {{ stats.storeCount }} 家</div>
      </div>
      <div class="screen-body">
        <div class="col left">
          <div class="panel kpi-panel">
            <div class="panel-title">今日实时</div>
            <div class="kpi-row">
              <div class="kpi">
                <div class="kpi-value">{{ stats.today.netQty }}</div>
                <div class="kpi-label">今日净件数</div>
              </div>
              <div class="kpi">
                <div class="kpi-value">¥{{ stats.today.totalAmount }}</div>
                <div class="kpi-label">今日销售额</div>
              </div>
              <div class="kpi">
                <div class="kpi-value">{{ stats.today.orderCount }}</div>
                <div class="kpi-label">今日单数</div>
              </div>
            </div>
            <div class="kpi-total">累计：净件数 {{ stats.total.netQty }} · 销售额 ¥{{ stats.total.totalAmount }} · 单数 {{ stats.total.orderCount }}</div>
          </div>
          <div class="panel grow">
            <div class="panel-title">今日门店 TOP5（净件数）</div>
            <div ref="storeChartRef" class="chart"></div>
          </div>
        </div>
        <div class="col center">
          <div class="panel grow">
            <div class="panel-title">今日省级销售分布</div>
            <div v-if="mapFailed" class="map-fallback">
              <div v-for="item in stats.provinceAgg" :key="item.name" class="province-line">
                <span class="province-name">{{ item.name }}</span>
                <span class="province-bar" :style="{ width: provinceBarWidth(item.value) }"></span>
                <span class="province-value">{{ item.value }}</span>
              </div>
              <div v-if="!stats.provinceAgg.length" class="empty-text">今日暂无销售数据</div>
            </div>
            <div v-else ref="mapChartRef" class="chart map"></div>
          </div>
        </div>
        <div class="col right">
          <div class="panel">
            <div class="panel-title">今日商品 TOP5（净件数）</div>
            <div ref="productChartRef" class="chart"></div>
          </div>
          <div class="panel grow">
            <div class="panel-title">实时销售流水</div>
            <div class="stream-head">
              <span>门店</span>
              <span>件数</span>
              <span>金额</span>
            </div>
            <div class="stream">
              <div v-for="order in stats.recentOrders" :key="order.id" class="stream-row" :class="{ flash: order.id === flashId }">
                <span class="s-store" :title="order.storeName">{{ order.storeName }}</span>
                <span class="s-qty">+{{ order.totalQty }}</span>
                <span class="s-amount">¥{{ order.totalAmount }}</span>
              </div>
              <div v-if="!stats.recentOrders.length" class="empty-text">暂无销售流水</div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
<script setup name="FawrsScreen" lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import * as echarts from 'echarts';
import { getScreenStats, ScreenStats } from '@/api/fawrs/screen';

const title = import.meta.env.VITE_APP_TITLE;
const DESIGN_W = 1920;
const DESIGN_H = 1080;
const POLL_MS = 5000;
const MAP_URL = 'https://geo.datav.aliyun.com/areas_v3/bound/100000_full.json';

const emptyStats: ScreenStats = {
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
  sourceAgg: []
};

const stats = ref<ScreenStats>(emptyStats);
const nowText = ref('');
const flashId = ref(0);
const mapFailed = ref(false);
const mapReady = ref(false);

const storeChartRef = ref<HTMLElement>();
const productChartRef = ref<HTMLElement>();
const mapChartRef = ref<HTMLElement>();

let storeChart: echarts.ECharts | null = null;
let productChart: echarts.ECharts | null = null;
let mapChart: echarts.ECharts | null = null;
let pollTimer: ReturnType<typeof setInterval> | null = null;
let clockTimer: ReturnType<typeof setInterval> | null = null;
let resizeHandler: (() => void) | null = null;

const scale = ref(1);
const stageStyle = computed(() => ({
  transform: `translate(-50%, -50%) scale(${scale.value})`
}));

function updateScale() {
  scale.value = Math.min(window.innerWidth / DESIGN_W, window.innerHeight / DESIGN_H);
}

function updateClock() {
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  nowText.value = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())} ${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}`;
}

const AXIS_COLOR = 'rgba(160, 190, 230, 0.85)';

function barOption(items: { name: string; value: number }[], color: string): echarts.EChartsOption {
  return {
    grid: { left: 8, right: 30, top: 10, bottom: 10, containLabel: true },
    xAxis: {
      type: 'value',
      axisLabel: { color: AXIS_COLOR },
      splitLine: { lineStyle: { color: 'rgba(120, 150, 200, 0.15)' } }
    },
    yAxis: {
      type: 'category',
      inverse: true,
      data: items.map((item) => item.name),
      axisLabel: { color: AXIS_COLOR, fontSize: 13 },
      axisLine: { show: false },
      axisTick: { show: false }
    },
    series: [
      {
        type: 'bar',
        data: items.map((item) => item.value),
        barWidth: 14,
        label: { show: true, position: 'right', color: '#7fd0ff' },
        itemStyle: {
          borderRadius: [0, 7, 7, 0],
          color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [
            { offset: 0, color },
            { offset: 1, color: '#2b6cb0' }
          ])
        }
      }
    ]
  };
}

function renderCharts() {
  storeChart?.setOption(
    barOption(
      stats.value.storeTop.map((item) => ({ name: item.storeName, value: Number(item.netQty) })),
      '#36cfc9'
    )
  );
  productChart?.setOption(
    barOption(
      stats.value.productTop.map((item) => ({ name: item.productName, value: Number(item.netQty) })),
      '#ffa940'
    )
  );
  if (mapChart && mapReady.value) {
    const max = Math.max(1, ...stats.value.provinceAgg.map((item) => Number(item.value)));
    mapChart.setOption({
      tooltip: { trigger: 'item', formatter: (params: any) => `${params.name}<br/>净件数：${params.value || 0}` },
      visualMap: {
        min: 0,
        max,
        left: 10,
        bottom: 10,
        text: ['高', '低'],
        textStyle: { color: AXIS_COLOR },
        inRange: { color: ['#0d2b52', '#1a5fb4', '#36cfc9', '#a0e8e0'] },
        calculable: true
      },
      series: [
        {
          type: 'map',
          map: 'china',
          roam: false,
          zoom: 1.05,
          label: { show: false },
          itemStyle: { areaColor: '#0d2b52', borderColor: 'rgba(100, 160, 220, 0.6)' },
          emphasis: { label: { show: true, color: '#ffffff' }, itemStyle: { areaColor: '#2b6cb0' } },
          data: stats.value.provinceAgg
        }
      ]
    });
  }
}

async function loadStats() {
  try {
    const { data } = await getScreenStats();
    const latest = data.recentOrders?.[0]?.id || 0;
    const prev = stats.value.recentOrders?.[0]?.id || 0;
    stats.value = data;
    if (latest && prev && latest !== prev) {
      flashId.value = latest;
      setTimeout(() => (flashId.value = 0), 2600);
    }
    renderCharts();
  } catch (e) {
    // 静默轮询失败（token 过期由拦截器统一处理）
  }
}

async function initMap() {
  try {
    const resp = await fetch(MAP_URL);
    if (!resp.ok) throw new Error('map ' + resp.status);
    const geoJson = await resp.json();
    echarts.registerMap('china', geoJson as any);
    mapReady.value = true;
    if (mapChartRef.value) {
      mapChart = echarts.init(mapChartRef.value);
      renderCharts();
    }
  } catch (e) {
    mapFailed.value = true;
  }
}

onMounted(() => {
  updateScale();
  updateClock();
  clockTimer = setInterval(updateClock, 1000);
  resizeHandler = () => {
    updateScale();
    storeChart?.resize();
    productChart?.resize();
    mapChart?.resize();
  };
  window.addEventListener('resize', resizeHandler);
  if (storeChartRef.value) storeChart = echarts.init(storeChartRef.value);
  if (productChartRef.value) productChart = echarts.init(productChartRef.value);
  initMap();
  loadStats();
  pollTimer = setInterval(loadStats, POLL_MS);
});

onBeforeUnmount(() => {
  if (pollTimer) clearInterval(pollTimer);
  if (clockTimer) clearInterval(clockTimer);
  if (resizeHandler) window.removeEventListener('resize', resizeHandler);
  storeChart?.dispose();
  productChart?.dispose();
  mapChart?.dispose();
});

function provinceBarWidth(value: number): string {
  const max = Math.max(1, ...stats.value.provinceAgg.map((item) => Number(item.value)));
  return Math.round((Number(value) / max) * 60) + '%';
}
</script>
<style scoped>
.screen-wrap {
  position: fixed;
  inset: 0;
  background: #050d1f;
  overflow: hidden;
}
.screen-stage {
  position: absolute;
  left: 50%;
  top: 50%;
  width: 1920px;
  height: 1080px;
  transform-origin: center center;
  background: radial-gradient(ellipse at center, #0a1f44 0%, #050d1f 75%);
  color: #d7e6ff;
  display: flex;
  flex-direction: column;
  padding: 24px 32px;
  box-sizing: border-box;
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
}
.screen-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 72px;
  border-bottom: 1px solid rgba(90, 140, 210, 0.35);
}
.header-title {
  font-size: 34px;
  font-weight: 700;
  letter-spacing: 8px;
  background: linear-gradient(180deg, #ffffff, #7fd0ff);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}
.header-side {
  font-size: 16px;
  color: rgba(160, 190, 230, 0.85);
  width: 320px;
}
.header-side.right {
  text-align: right;
}
.screen-body {
  flex: 1;
  display: flex;
  gap: 20px;
  padding-top: 20px;
  min-height: 0;
}
.col {
  display: flex;
  flex-direction: column;
  gap: 20px;
  min-height: 0;
}
.col.left,
.col.right {
  width: 480px;
  flex-shrink: 0;
}
.col.center {
  flex: 1;
}
.panel {
  background: rgba(16, 42, 88, 0.35);
  border: 1px solid rgba(90, 140, 210, 0.35);
  border-radius: 8px;
  padding: 16px 20px;
  display: flex;
  flex-direction: column;
}
.panel.grow {
  flex: 1;
  min-height: 0;
}
.panel-title {
  font-size: 17px;
  font-weight: 600;
  color: #9fd1ff;
  margin-bottom: 12px;
  padding-left: 12px;
  border-left: 4px solid #2b6cb0;
}
.kpi-row {
  display: flex;
  justify-content: space-around;
  padding: 8px 0;
}
.kpi {
  text-align: center;
}
.kpi-value {
  font-size: 34px;
  font-weight: 700;
  color: #7fd0ff;
}
.kpi-label {
  margin-top: 6px;
  font-size: 14px;
  color: rgba(160, 190, 230, 0.85);
}
.kpi-total {
  margin-top: 10px;
  padding-top: 12px;
  border-top: 1px dashed rgba(90, 140, 210, 0.35);
  font-size: 13px;
  color: rgba(160, 190, 230, 0.75);
  text-align: center;
}
.chart {
  flex: 1;
  min-height: 200px;
}
.chart.map {
  min-height: 500px;
}
.stream-head,
.stream-row {
  display: grid;
  grid-template-columns: 1fr 70px 110px;
  padding: 8px 10px;
  font-size: 14px;
}
.stream-head {
  color: rgba(160, 190, 230, 0.6);
  border-bottom: 1px solid rgba(90, 140, 210, 0.35);
}
.stream {
  flex: 1;
  overflow: hidden;
}
.stream-row {
  color: #d7e6ff;
  border-bottom: 1px solid rgba(90, 140, 210, 0.15);
}
.s-store {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.s-qty {
  color: #36cfc9;
  text-align: right;
}
.s-amount {
  color: #ffa940;
  text-align: right;
}
.stream-row.flash {
  animation: flash-row 2.6s ease-out;
}
@keyframes flash-row {
  0% {
    background: rgba(54, 207, 201, 0.55);
  }
  100% {
    background: transparent;
  }
}
.empty-text {
  padding: 30px 0;
  text-align: center;
  color: rgba(160, 190, 230, 0.5);
  font-size: 14px;
}
.map-fallback {
  flex: 1;
  padding: 12px 8px;
}
.province-line {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 0;
  font-size: 15px;
}
.province-name {
  width: 90px;
}
.province-bar {
  height: 14px;
  border-radius: 7px;
  background: linear-gradient(90deg, #36cfc9, #2b6cb0);
}
.province-value {
  color: #7fd0ff;
}
</style>
