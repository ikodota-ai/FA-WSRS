<template>
  <view class="page">
    <view class="bar">历史销售单</view>
    <view v-for="o in list" :key="o.id" class="row" @tap="open(o)">
      <view class="info">
        <text class="t">{{ o.order_no }}</text>
        <text class="d">{{ statusText(o.status) }} · {{ o.created_at }}</text>
      </view>
      <view class="amt">{{ o.total_qty }} 件 · ¥{{ o.total_amount }}</view>
    </view>
    <view v-if="list.length === 0" class="empty">暂无销售单</view>
  </view>
</template>
<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { request } from '../../utils/request'

const list = ref([])

function statusText(s) {
  const m = { submitted: '已提交', partial_return: '部分退货', void: '已作废' }
  return m[s] || s
}
async function load() {
  try { list.value = await request('/api/sale_list.php', { data: { limit: 50 } }) } catch (e) {}
}
onShow(load)
function open(o) { uni.navigateTo({ url: '/pages/sale/order_detail?id=' + o.id }) }
</script>
<style>
.page { padding: 20rpx; }
.bar { font-weight: bold; font-size: 32rpx; margin-bottom: 16rpx; }
.row { background: #fff; border-radius: 14rpx; padding: 22rpx; margin-bottom: 14rpx; display: flex; justify-content: space-between; align-items: center; }
.info .t { font-size: 28rpx; font-weight: bold; }
.info .d { display: block; font-size: 20rpx; color: #6b7280; margin-top: 4rpx; }
.amt { font-size: 24rpx; color: #4f46e5; }
.empty { text-align: center; color: #9ca3af; padding: 80rpx 0; }
</style>
