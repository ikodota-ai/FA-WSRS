<template>
  <view class="page">
    <view class="bar">订单详情</view>
    <view v-if="order" class="head">
      <text class="no">{{ order.order_no }}</text>
      <text class="st">{{ statusText(order.status) }}</text>
      <text class="sum">共 {{ order.total_qty }} 件 · ¥{{ order.total_amount }}</text>
    </view>

    <view v-for="(it, i) in items" :key="i" class="row">
      <view class="info">
        <text class="t">条码 {{ it.barcode }}</text>
        <text class="d">{{ it.color_name }} · {{ it.size_name }} · 原 {{ it.qty }} 件 · 已退 {{ it.returned_qty }} 件</text>
      </view>
      <view v-if="it.returnable_qty > 0" class="step">
        <text class="sbtn" @tap="dec(i)">−</text>
        <text class="q">{{ it.ret }}</text>
        <text class="sbtn" @tap="inc(i)">+</text>
      </view>
      <text v-else class="done">无可退</text>
    </view>

    <view class="field"><text class="l">退货原因（选填）</text><input v-model="reason" placeholder="顾客退回 / 录错单等" /></view>

    <view class="btns">
      <button class="btn primary" @tap="submitPartial">确认部分退货</button>
      <button class="btn danger" @tap="submitVoid">整单作废</button>
    </view>
  </view>
</template>
<script setup>
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { request } from '../../utils/request'

const order = ref(null)
const items = ref([])
const reason = ref('')
let orderId = 0

function statusText(s) {
  const m = { submitted: '已提交', partial_return: '部分退货', void: '已作废' }
  return m[s] || s
}
function genRequestId() { return Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 10) }

async function load() {
  try {
    const data = await request('/api/sale_order_detail.php?id=' + orderId)
    order.value = data.order
    items.value = (data.items || []).map(it => ({ ...it, ret: 0 }))
  } catch (e) {
    uni.showToast({ title: e.message, icon: 'none' })
  }
}
onLoad((q) => { orderId = Number(q.id || 0); load() })

function inc(i) { const it = items.value[i]; if (it.ret < it.returnable_qty) it.ret += 1 }
function dec(i) { const it = items.value[i]; if (it.ret > 0) it.ret -= 1 }

async function submitPartial() {
  const picks = items.value.filter(it => it.ret > 0).map(it => ({ order_item_id: it.id, qty: it.ret }))
  if (picks.length === 0) { uni.showToast({ title: '请选择要退的商品', icon: 'none' }); return }
  try {
    const res = await request('/api/sale_return_submit.php', { method: 'POST', data: { request_id: genRequestId(), order_id: orderId, type: 'partial', items: picks, reason: reason.value } })
    uni.showToast({ title: '已退货 ' + res.total_qty + ' 件' })
    load()
  } catch (e) { uni.showToast({ title: e.message, icon: 'none' }) }
}

function submitVoid() {
  uni.showModal({
    title: '整单作废',
    content: '确认作废整张订单？将退回全部件数额度。',
    success: async (r) => {
      if (!r.confirm) return
      try {
        const res = await request('/api/sale_return_submit.php', { method: 'POST', data: { request_id: genRequestId(), order_id: orderId, type: 'void', items: [], reason: reason.value || '整单作废' } })
        uni.showToast({ title: '已作废' })
        load()
      } catch (e) { uni.showToast({ title: e.message, icon: 'none' }) }
    }
  })
}
</script>
<style>
.page { padding: 20rpx; }
.bar { font-weight: bold; font-size: 32rpx; margin-bottom: 16rpx; }
.head { background: #fff; border-radius: 14rpx; padding: 20rpx; margin-bottom: 16rpx; }
.head .no { display: block; font-size: 28rpx; font-weight: bold; }
.head .st { display: inline-block; font-size: 20rpx; color: #4f46e5; margin-top: 6rpx; }
.head .sum { display: block; font-size: 24rpx; color: #6b7280; margin-top: 6rpx; }
.row { background: #fff; border-radius: 14rpx; padding: 20rpx; margin-bottom: 14rpx; display: flex; justify-content: space-between; align-items: center; }
.info .t { font-size: 28rpx; font-weight: bold; }
.info .d { display: block; font-size: 20rpx; color: #6b7280; margin-top: 4rpx; }
.step { display: flex; gap: 12rpx; align-items: center; }
.sbtn { width: 52rpx; height: 52rpx; text-align: center; line-height: 52rpx; background: #f3f4f6; border-radius: 12rpx; font-weight: bold; }
.q { font-weight: bold; min-width: 30rpx; text-align: center; }
.done { font-size: 22rpx; color: #9ca3af; }
.field { background: #fff; border-radius: 14rpx; padding: 16rpx 20rpx; margin-bottom: 16rpx; }
.field .l { display: block; font-size: 22rpx; color: #6b7280; margin-bottom: 6rpx; }
.field input { font-size: 28rpx; }
.btns { display: flex; gap: 16rpx; }
.btn { flex: 1; border-radius: 14rpx; font-size: 28rpx; }
.primary { background: #4f46e5; color: #fff; }
.danger { background: #fff; color: #dc2626; border: 1px solid #fecaca; }
</style>
