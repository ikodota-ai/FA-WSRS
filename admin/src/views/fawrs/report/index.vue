<template>
  <div class="p-2">
    <el-card shadow="hover">
      <el-form inline>
        <el-form-item label="业务日期">
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            value-format="YYYY-MM-DD"
            style="width: 260px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Search" @click="loadAll">查询</el-button>
          <el-button icon="Refresh" @click="resetRange">重置</el-button>
          <el-button type="success" icon="Download" @click="handleExport">导出销售单</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-row :gutter="12" class="mt-2">
      <el-col :xs="24" :md="14">
        <el-card shadow="hover">
          <template #header>销售趋势（净件数 / 金额）</template>
          <div ref="trendChartRef" class="chart-box"></div>
        </el-card>
      </el-col>
      <el-col :xs="24" :md="10">
        <el-card shadow="hover">
          <template #header>
            <div class="share-head">
              <span>销售占比</span>
              <el-radio-group v-model="shareDimension" size="small" @change="loadShare">
                <el-radio-button value="store">按门店</el-radio-button>
                <el-radio-button value="product">按商品</el-radio-button>
              </el-radio-group>
            </div>
          </template>
          <div ref="shareChartRef" class="chart-box"></div>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="hover" class="mt-2">
      <template #header>
        <div class="share-head">
          <span>销售排行 <span class="rank-note">（门店排行不含企业仓库）</span></span>
          <el-radio-group v-model="rankDimension" size="small" @change="loadRank">
            <el-radio-button value="store">门店</el-radio-button>
            <el-radio-button value="product">商品</el-radio-button>
            <el-radio-button value="salesperson">营业员</el-radio-button>
          </el-radio-group>
        </div>
      </template>
      <el-table v-loading="rankLoading" :data="rankRows" stripe>
        <el-table-column type="index" label="#" width="60" />
        <el-table-column prop="name" label="名称" min-width="200" show-overflow-tooltip />
        <el-table-column prop="orderCount" label="单数" width="100">
          <template #default="{ row }">{{ row.orderCount ?? '-' }}</template>
        </el-table-column>
        <el-table-column prop="netQty" label="净件数" width="100" />
        <el-table-column prop="totalAmount" label="销售金额(元)" width="140">
          <template #default="{ row }">{{ row.totalAmount ?? '-' }}</template>
        </el-table-column>
        <el-table-column prop="percent" label="占比">
          <template #default="{ row }">
            <el-progress :percentage="Number(row.percent)" :stroke-width="14" />
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup name="FawrsReport" lang="ts">
import { getCurrentInstance, nextTick, onBeforeUnmount, onMounted, ref } from 'vue';
import * as echarts from 'echarts';
import { getReportRank, getReportShare, getReportTrend } from '@/api/fawrs/report';

const { proxy } = getCurrentInstance() as any;

const dateRange = ref<[string, string]>();
const rankDimension = ref('store');
const shareDimension = ref('store');
const rankRows = ref<any[]>([]);
const rankLoading = ref(false);

const trendChartRef = ref<HTMLElement>();
const shareChartRef = ref<HTMLElement>();
let trendChart: echarts.ECharts | null = null;
let shareChart: echarts.ECharts | null = null;
let resizeHandler: (() => void) | null = null;

function defaultRange(): [string, string] {
  const end = new Date();
  const start = new Date();
  start.setDate(end.getDate() - 6);
  const fmt = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  return [fmt(start), fmt(end)];
}

function rangeParams() {
  const range = dateRange.value;
  return { startDate: range?.[0], endDate: range?.[1] };
}

async function loadTrend() {
  const { data } = await getReportTrend(rangeParams());
  trendChart?.setOption({
    tooltip: { trigger: 'axis' },
    legend: { data: ['净件数', '销售金额'] },
    grid: { left: 12, right: 16, top: 40, bottom: 12, containLabel: true },
    xAxis: { type: 'category', data: data.map((row) => row.bizDate.slice(5)) },
    yAxis: [{ type: 'value', name: '件' }, { type: 'value', name: '元' }],
    series: [
      {
        name: '净件数',
        type: 'bar',
        data: data.map((row) => Number(row.netQty)),
        itemStyle: { color: '#409eff', borderRadius: [4, 4, 0, 0] },
        barMaxWidth: 26
      },
      {
        name: '销售金额',
        type: 'line',
        yAxisIndex: 1,
        smooth: true,
        data: data.map((row) => Number(row.totalAmount)),
        itemStyle: { color: '#e6a23c' }
      }
    ]
  });
}

async function loadShare() {
  const { data } = await getReportShare({ dimension: shareDimension.value, ...rangeParams() });
  shareChart?.setOption({
    tooltip: { trigger: 'item', formatter: '{b}<br/>净件数：{c}（{d}%）' },
    legend: { bottom: 0 },
    series: [
      {
        type: 'pie',
        radius: ['38%', '62%'],
        center: ['50%', '46%'],
        label: { formatter: '{b}\n{d}%' },
        data: data.map((row) => ({ name: row.name, value: Number(row.netQty) }))
      }
    ]
  });
}

async function loadRank() {
  rankLoading.value = true;
  try {
    const { data } = await getReportRank({ dimension: rankDimension.value, ...rangeParams() });
    rankRows.value = data;
  } finally {
    rankLoading.value = false;
  }
}

function loadAll() {
  loadTrend();
  loadShare();
  loadRank();
}

function resetRange() {
  dateRange.value = defaultRange();
  loadAll();
}

function handleExport() {
  const params = rangeParams();
  proxy?.download('fawrs/report/export', params, `销售单_${params.startDate}_${params.endDate}.xlsx`);
}

onMounted(() => {
  dateRange.value = defaultRange();
  trendChart = echarts.init(trendChartRef.value!);
  shareChart = echarts.init(shareChartRef.value!);
  resizeHandler = () => {
    trendChart?.resize();
    shareChart?.resize();
  };
  window.addEventListener('resize', resizeHandler);
  nextTick(loadAll);
});

onBeforeUnmount(() => {
  if (resizeHandler) window.removeEventListener('resize', resizeHandler);
  trendChart?.dispose();
  shareChart?.dispose();
});
</script>

<style scoped>
.chart-box {
  height: 320px;
}
.share-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.rank-note {
  color: #909399;
  font-size: 12px;
  font-weight: normal;
}
</style>
