<template>
  <view class="owner-card">
    <view v-if="identity === 'merchant'" class="picker-row">
      <text class="picker-label">报销售门店 *</text>
      <picker :range="storeNames" :value="storeIndex" @change="onStoreChange">
        <view class="picker-value">{{ selectedStoreName || '请选择门店' }} ›</view>
      </picker>
    </view>

    <view class="picker-row">
      <text class="picker-label">领奖归属</text>
      <view v-if="identity === 'staff'" class="picker-value muted">本人（不可更改）</view>
      <picker v-else :range="ownerNames" :value="ownerIndex" @change="onOwnerChange">
        <view class="picker-value">{{ selectedOwnerName }} ›</view>
      </picker>
    </view>
    <view class="owner-tip">业绩店员可多选；领奖归属用于顾客添加企微和领奖校验，两者互不影响。</view>
  </view>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import type { Salesperson, StoreIdentity, StoreOption } from '@/api/types';

const props = defineProps<{
  identity?: StoreIdentity;
  stores?: StoreOption[];
  staff?: Salesperson[];
  storeId?: number;
  claimSalespersonId?: number;
}>();

const emit = defineEmits<{
  'update:storeId': [value: number | undefined];
  'update:claimSalespersonId': [value: number | undefined];
}>();

const storeNames = computed(() => (props.stores || []).map((store) => `${store.name}（${store.code}）`));
const storeIndex = computed(() => Math.max(0, (props.stores || []).findIndex((store) => store.id === props.storeId)));
const selectedStoreName = computed(() => (props.stores || []).find((store) => store.id === props.storeId)?.name || '');

const ownerOptions = computed(() => {
  const placeholder = props.identity === 'store' ? '使用店长默认归属' : '暂不指定';
  return [{ id: 0, name: placeholder }, ...(props.staff || []).filter((staff) => staff.status === '0')];
});
const ownerNames = computed(() => ownerOptions.value.map((staff) => staff.name));
const ownerIndex = computed(() => {
  const index = ownerOptions.value.findIndex((staff) => staff.id === (props.claimSalespersonId || 0));
  return Math.max(0, index);
});
const selectedOwnerName = computed(() => ownerOptions.value[ownerIndex.value]?.name || '请选择');

function onStoreChange(event: any) {
  const index = Number(event.detail.value);
  emit('update:storeId', props.stores?.[index]?.id);
  emit('update:claimSalespersonId', undefined);
}

function onOwnerChange(event: any) {
  const index = Number(event.detail.value);
  const id = ownerOptions.value[index]?.id || 0;
  emit('update:claimSalespersonId', id || undefined);
}
</script>

<style scoped>
.owner-card {
  margin: 20rpx 0;
  padding: 24rpx 28rpx;
  border-radius: 20rpx;
  background: #ffffff;
}

.picker-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 64rpx;
}

.picker-row + .picker-row {
  margin-top: 12rpx;
}

.picker-label {
  color: #4e5969;
  font-size: 26rpx;
}

.picker-value {
  max-width: 440rpx;
  color: #1f2329;
  font-size: 28rpx;
  font-weight: 600;
  text-align: right;
}

.picker-value.muted {
  color: #86909c;
}

.owner-tip {
  margin-top: 12rpx;
  color: #86909c;
  font-size: 22rpx;
  line-height: 1.5;
}
</style>
