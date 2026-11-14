<template>
  <view class="page">
    <view class="bar">营业员管理</view>
    <view class="add">
      <input class="input" v-model="name" placeholder="输入营业员姓名" />
      <button class="addbtn" @tap="add">添加</button>
    </view>
    <view v-for="sp in list" :key="sp.id" class="row">
      <view class="info">
        <text class="t">{{ sp.name }}<text v-if="sp.is_default == 1" class="badge">默认</text></text>
        <text class="d">{{ sp.status == 1 ? '启用中' : '已停用' }}</text>
      </view>
      <button class="tgl" @tap="toggle(sp)">{{ sp.status == 1 ? '停用' : '启用' }}</button>
    </view>
    <view v-if="list.length === 0" class="empty">暂无营业员</view>
  </view>
</template>
<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { request } from '../../utils/request'

const list = ref([])
const name = ref('')

async function load() {
  try { list.value = await request('/api/salesperson_list.php') } catch (e) {}
}
onShow(load)

async function add() {
  if (!name.value.trim()) { uni.showToast({ title: '请输入姓名', icon: 'none' }); return }
  try {
    await request('/api/salesperson_save.php', { method: 'POST', data: { action: 'add', name: name.value.trim() } })
    name.value = ''
    load()
  } catch (e) { uni.showToast({ title: e.message, icon: 'none' }) }
}
async function toggle(sp) {
  const action = sp.status == 1 ? 'disable' : 'enable'
  try {
    await request('/api/salesperson_save.php', { method: 'POST', data: { action, id: sp.id } })
    load()
  } catch (e) { uni.showToast({ title: e.message, icon: 'none' }) }
}
</script>
<style>
.page { padding: 20rpx; }
.bar { font-weight: bold; font-size: 32rpx; margin-bottom: 16rpx; }
.add { display: flex; gap: 12rpx; margin-bottom: 18rpx; }
.input { flex: 1; border: 1px solid #e5e7eb; border-radius: 12rpx; padding: 18rpx 20rpx; background: #fff; }
.addbtn { background: #4f46e5; color: #fff; border-radius: 12rpx; font-size: 26rpx; padding: 0 28rpx; }
.row { background: #fff; border-radius: 14rpx; padding: 22rpx; margin-bottom: 14rpx; display: flex; justify-content: space-between; align-items: center; }
.info .t { font-size: 28rpx; font-weight: bold; }
.info .d { display: block; font-size: 20rpx; color: #6b7280; margin-top: 4rpx; }
.badge { font-size: 18rpx; color: #fff; background: #10b981; border-radius: 6rpx; padding: 2rpx 10rpx; margin-left: 10rpx; }
.tgl { background: #fff; color: #4f46e5; border: 1px solid #c7d2fe; border-radius: 12rpx; font-size: 24rpx; padding: 0 22rpx; }
.empty { text-align: center; color: #9ca3af; padding: 80rpx 0; }
</style>
