<template>
  <div class="prize-pool-editor">
    <el-form-item label="份数模式">
      <el-radio-group :model-value="quantityMode" @update:model-value="updateQuantityMode">
        <el-radio value="auto">自动保底份数</el-radio>
        <el-radio value="manual">手工配置份数</el-radio>
      </el-radio-group>
      <div class="el-upload__tip">
        {{
          quantityMode === 'auto'
            ? '保底份数 = 当前溯源码总量 − 普通奖项总份数；生成新码后自动重算。'
            : '所有奖项份数由运营填写；启用时总份数不能超过当前溯源码总量。'
        }}
      </div>
    </el-form-item>

    <el-table :data="prizes" border size="small" class="prize-table">
      <el-table-column label="奖项名称" min-width="145">
        <template #default="{ row }">
          <el-input v-model="row.name" maxlength="64" placeholder="如：199元大奖 / 保底奖" />
        </template>
      </el-table-column>
      <el-table-column label="金额方式" width="105">
        <template #default="{ row }">
          <el-select v-model="row.amountType" style="width: 100%">
            <el-option label="固定" value="fixed" />
            <el-option label="随机" value="random" />
          </el-select>
        </template>
      </el-table-column>
      <el-table-column label="金额（元）" min-width="190">
        <template #default="{ row }">
          <template v-if="row.amountType === 'fixed'">
            <el-input-number
              :model-value="toYuan(row.amountFen)"
              :min="minRedpackYuan"
              :precision="2"
              :step="0.1"
              controls-position="right"
              style="width: 125px"
              @update:model-value="row.amountFen = toFen($event)"
            />
          </template>
          <template v-else>
            <el-input-number
              :model-value="toYuan(row.minFen)"
              :min="minRedpackYuan"
              :precision="2"
              controls-position="right"
              style="width: 82px"
              @update:model-value="row.minFen = toFen($event)"
            />
            <span class="mx-1">~</span>
            <el-input-number
              :model-value="toYuan(row.maxFen)"
              :min="minRedpackYuan"
              :precision="2"
              controls-position="right"
              style="width: 82px"
              @update:model-value="row.maxFen = toFen($event)"
            />
          </template>
        </template>
      </el-table-column>
      <el-table-column label="中奖概率" width="125" align="center">
        <template #default="{ row }">
          <span v-if="row.isFallback === '1'" class="fallback-probability">剩余概率</span>
          <el-input-number
            v-else
            :model-value="toPercent(row.probabilityBp)"
            :min="0"
            :max="100"
            :precision="2"
            :step="1"
            controls-position="right"
            style="width: 105px"
            @update:model-value="row.probabilityBp = toBp($event)"
          />
        </template>
      </el-table-column>
      <el-table-column label="总份数" width="120">
        <template #default="{ row }">
          <el-input-number
            v-model="row.totalQty"
            :min="row.occupiedQty || 0"
            :max="999999999"
            :disabled="quantityMode === 'auto' && row.isFallback === '1'"
            controls-position="right"
            style="width: 100%"
          />
        </template>
      </el-table-column>
      <el-table-column label="已占 / 剩余" width="100" align="center">
        <template #default="{ row }">
          <div>{{ row.occupiedQty || 0 }} / {{ remaining(row) }}</div>
          <div class="record-subtext">成功+处理中</div>
        </template>
      </el-table-column>
      <el-table-column label="保底" width="76" align="center">
        <template #default="{ $index, row }">
          <el-button v-if="row.isFallback !== '1'" link type="primary" @click="setFallback($index)">设为保底</el-button>
          <el-tag v-else type="warning" size="small">保底</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="启用" width="70" align="center">
        <template #default="{ row }">
          <el-switch :model-value="row.status !== '1'" :disabled="row.isFallback === '1'" @update:model-value="row.status = $event ? '0' : '1'" />
        </template>
      </el-table-column>
      <el-table-column label="操作" width="70" align="center">
        <template #default="{ $index, row }">
          <el-button link type="danger" :disabled="(row.occupiedQty || 0) > 0" title="已有发放占用的奖项不能删除，可停用" @click="removePrize($index)"
            >删除</el-button
          >
        </template>
      </el-table-column>
    </el-table>

    <div class="pool-actions">
      <el-button plain icon="Plus" @click="addPrize(false)">添加普通奖项</el-button>
      <el-button plain icon="Plus" @click="addPrize(true)">添加保底奖项</el-button>
    </div>

    <el-descriptions :column="4" border size="small" class="pool-summary">
      <el-descriptions-item label="普通概率合计">{{ percentText(probabilityTotal) }}</el-descriptions-item>
      <el-descriptions-item label="保底承接概率">{{ percentText(10000 - probabilityTotal) }}</el-descriptions-item>
      <el-descriptions-item label="溯源码总量">{{ codeTotal }}</el-descriptions-item>
      <el-descriptions-item label="配置总份数">{{ configuredTotal }}</el-descriptions-item>
    </el-descriptions>
    <el-alert
      v-if="quantityMode === 'manual' && codeTotal > 0"
      :type="quantityDifference < 0 ? 'error' : 'success'"
      :closable="false"
      class="mt-2"
      :title="
        quantityDifference >= 0
          ? `码量充足，剩余 ${quantityDifference} 枚溯源码未配置奖项。`
          : `配置总份数比当前溯源码多 ${-quantityDifference} 份，请调低后再启用。`
      "
    />
    <el-alert
      v-else-if="quantityMode === 'auto' && normalQuantityTotal > codeTotal"
      type="error"
      :closable="false"
      class="mt-2"
      title="普通奖项总份数已超过当前溯源码总量，请调低。"
    />
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { QrcodePrize, QrcodePrizeQuantityMode } from '@/api/fawrs/qrcode';

const props = defineProps<{
  modelValue: QrcodePrize[];
  quantityMode: QrcodePrizeQuantityMode;
  codeTotal?: number;
  minRedpackFen: number;
}>();

const emit = defineEmits<{
  'update:modelValue': [value: QrcodePrize[]];
  'update:quantityMode': [value: QrcodePrizeQuantityMode];
}>();

const prizes = computed(() => props.modelValue || []);
const codeTotal = computed(() => props.codeTotal || 0);
const minRedpackYuan = computed(() => props.minRedpackFen / 100);
const probabilityTotal = computed(() =>
  prizes.value.filter((prize) => prize.isFallback !== '1').reduce((sum, prize) => sum + (prize.probabilityBp || 0), 0)
);
const normalQuantityTotal = computed(() =>
  prizes.value.filter((prize) => prize.isFallback !== '1').reduce((sum, prize) => sum + (prize.totalQty || 0), 0)
);
const fallbackQuantity = computed(() => {
  const fallback = prizes.value.find((prize) => prize.isFallback === '1');
  if (!fallback) return 0;
  if (props.quantityMode === 'auto') return Math.max(0, codeTotal.value - normalQuantityTotal.value);
  return fallback.totalQty || 0;
});
const configuredTotal = computed(() => normalQuantityTotal.value + fallbackQuantity.value);
const quantityDifference = computed(() => codeTotal.value - configuredTotal.value);

function updateQuantityMode(value: string | number | boolean) {
  if (value === 'auto' || value === 'manual') {
    emit('update:quantityMode', value);
  }
}

function toYuan(fen?: number | null) {
  return (fen || 0) / 100;
}

function toFen(yuan?: number | null) {
  return Math.round((yuan || 0) * 100);
}

function toPercent(bp?: number) {
  return (bp || 0) / 100;
}

function toBp(percent?: number) {
  return Math.round((percent || 0) * 100);
}

function percentText(bp: number) {
  return `${(Math.max(0, bp) / 100).toFixed(2)}%`;
}

function remaining(prize: QrcodePrize) {
  return Math.max(0, (prize.totalQty || 0) - (prize.occupiedQty || 0));
}

function addPrize(fallback: boolean) {
  if (fallback) {
    prizes.value.forEach((prize) => {
      prize.isFallback = '0';
    });
  }
  const next: QrcodePrize = {
    name: fallback ? '保底奖' : '普通奖项',
    amountType: 'fixed',
    amountFen: props.minRedpackFen,
    minFen: props.minRedpackFen,
    maxFen: props.minRedpackFen * 2,
    probabilityBp: fallback ? 0 : 0,
    totalQty: 0,
    occupiedQty: 0,
    isFallback: fallback ? '1' : '0',
    status: '0',
    sortNo: prizes.value.length
  };
  emit('update:modelValue', [...prizes.value, next]);
}

function removePrize(index: number) {
  const next = [...prizes.value];
  next.splice(index, 1);
  emit('update:modelValue', next);
}

function setFallback(index: number) {
  prizes.value.forEach((prize, prizeIndex) => {
    prize.isFallback = prizeIndex === index ? '1' : '0';
    if (prizeIndex === index) prize.probabilityBp = 0;
  });
}
</script>

<style scoped>
.prize-table {
  width: 100%;
}

.pool-actions {
  margin-top: 10px;
}

.pool-summary {
  margin-top: 12px;
}

.fallback-probability {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.record-subtext {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
