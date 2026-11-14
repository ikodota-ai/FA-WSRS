<template>
  <view class="page">
    <view class="head">{{ storeName }}</view>
    <view class="two">
      <view class="big primary" @tap="goScan">📷 扫码报销售</view>
      <view class="big" @tap="goOcr">📄 OCR 报销售</view>
    </view>
    <view class="stats">
      <view class="s"><text class="n">--</text><text class="l">今日件数</text></view>
      <view class="s"><text class="n">--</text><text class="l">今日销售额</text></view>
      <view class="s"><text class="n">--</text><text class="l">今日单数</text></view>
    </view>
    <view class="links">
      <view class="link" @tap="goHistory">📋 历史销售单</view>
      <view class="link" @tap="goHistory">↩️ 退货 / 作废</view>
      <view class="link" @tap="goSalesperson">👥 营业员管理</view>
    </view>
  </view>
</template>
<script setup>
import { ref } from 'vue'

const storeName = ref(uni.getStorageSync('storeName') || '博翔零售快速报销售')

function goScan() { uni.navigateTo({ url: '/pages/sale/scan' }) }
function goOcr() { uni.navigateTo({ url: '/pages/sale/ocr' }) }
function goHistory() { uni.navigateTo({ url: '/pages/sale/history' }) }
function goSalesperson() { uni.navigateTo({ url: '/pages/sale/salesperson' }) }
</script>
<style>
.page { padding: 30rpx; }
.head { font-weight: bold; font-size: 30rpx; margin-bottom: 24rpx; }
.two { display: flex; gap: 20rpx; }
.big { flex: 1; border-radius: 20rpx; padding: 36rpx 20rpx; text-align: center; font-size: 30rpx; background: #eef2ff; color: #4f46e5; }
.big.primary { background: #4f46e5; color: #fff; }
.stats { display: flex; gap: 16rpx; margin-top: 30rpx; }
.s { flex: 1; text-align: center; background: #fff; border-radius: 16rpx; padding: 24rpx 0; }
.n { display: block; font-size: 36rpx; font-weight: bold; }
.l { font-size: 22rpx; color: #6b7280; }
.links { margin-top: 30rpx; }
.link { background: #fff; border-radius: 14rpx; padding: 26rpx 24rpx; margin-bottom: 16rpx; }
</style>
