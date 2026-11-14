<template>
  <view class="page">
    <view class="bar">报销售（扫码）</view>

    <view v-if="lines.length === 0" class="empty">扫码或手动输入条码，自动加入清单</view>
    <view v-for="(it, i) in lines" :key="i" class="row">
      <view class="info">
        <text class="t">条码 {{ it.barcode }}</text>
        <text class="d">提交时自动匹配商品 · 重复添加自动累加</text>
      </view>
      <view class="step">
        <text class="sbtn" @tap="dec(i)">−</text>
        <text class="q">{{ it.qty }}</text>
        <text class="sbtn" @tap="inc(i)">+</text>
        <text class="del" @tap="del(i)">删除</text>
      </view>
    </view>

    <!-- #ifdef H5 -->
    <view class="manual">
      <input class="minput" v-model="manualCode" placeholder="手动输入条码（H5 测试用）" />
      <button class="mbtn" @tap="addManual">添加</button>
    </view>
    <!-- #endif -->

    <!-- #ifndef H5 -->
    <view class="scan" @tap="scan">📷 微信扫一扫（直读条码值）</view>
    <!-- #endif -->

    <view class="footer">
      <text class="sum">共 {{ totalQty }} 件</text>
      <button class="submit" @tap="submit">提交（即时上传）</button>
    </view>
  </view>
</template>
<script setup>
import { ref, computed } from 'vue'
import { request } from '../../utils/request'

const lines = ref([])
const manualCode = ref('')
const totalQty = computed(() => lines.value.reduce((s, l) => s + l.qty, 0))

function genRequestId() {
  return Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 10)
}

function addLine(barcode) {
  if (!barcode) return
  const found = lines.value.find(l => l.barcode === barcode)
  if (found) found.qty += 1
  else lines.value.push({ barcode, qty: 1 })
}

function addManual() {
  addLine(manualCode.value.trim())
  manualCode.value = ''
}

async function scan() {
  try {
    // #ifndef H5
    const res = await uni.scanCode({ scanType: ['barCode'] })
    addLine(res.result)
    // #endif
  } catch (e) {
    // 用户取消扫码
  }
}

function inc(i) { lines.value[i].qty += 1 }
function dec(i) { const l = lines.value[i]; if (l.qty > 1) l.qty -= 1; else lines.value.splice(i, 1) }
function del(i) { lines.value.splice(i, 1) }

async function submit() {
  if (lines.value.length === 0) {
    uni.showToast({ title: '请先扫码加入商品', icon: 'none' })
    return
  }
  try {
    const items = lines.value.map(l => ({ barcode: l.barcode, qty: l.qty }))
    const request_id = genRequestId()
    const data = await request('/api/sale_submit.php', { method: 'POST', data: { request_id, items, salesperson_ids: [] } })
    uni.showToast({ title: '已上报 ' + data.total_qty + ' 件' })
    lines.value = []
  } catch (e) {
    uni.showToast({ title: e.message, icon: 'none' })
  }
}
</script>
<style>
.page { padding: 20rpx; }
.bar { font-weight: bold; font-size: 32rpx; margin-bottom: 16rpx; }
.empty { text-align: center; color: #9ca3af; padding: 60rpx 0; }
.row { background: #fff; border-radius: 16rpx; padding: 20rpx; margin-bottom: 16rpx; display: flex; justify-content: space-between; align-items: center; }
.info .t { font-size: 28rpx; font-weight: bold; }
.info .d { display: block; font-size: 20rpx; color: #6b7280; margin-top: 4rpx; }
.step { display: flex; gap: 12rpx; align-items: center; }
.sbtn { width: 52rpx; height: 52rpx; text-align: center; line-height: 52rpx; background: #f3f4f6; border-radius: 12rpx; font-weight: bold; }
.q { font-weight: bold; }
.del { color: #ef4444; font-size: 22rpx; margin-left: 4rpx; }
.manual { display: flex; gap: 12rpx; margin: 20rpx 0; }
.minput { flex: 1; border: 1px solid #e5e7eb; border-radius: 12rpx; padding: 18rpx 20rpx; background: #fff; }
.mbtn { background: #4f46e5; color: #fff; border-radius: 12rpx; font-size: 26rpx; padding: 0 28rpx; }
.scan { margin: 20rpx 0; text-align: center; color: #4f46e5; background: #eef2ff; border: 2rpx dashed #c7d2fe; border-radius: 16rpx; padding: 30rpx; }
.footer { position: sticky; bottom: 0; background: #fff; padding: 20rpx; }
.sum { font-weight: bold; }
.submit { margin-top: 12rpx; background: #4f46e5; color: #fff; }
</style>
