<template>
  <view class="page">
    <text class="logo">{{ brand }}</text>
    <input class="input" v-model="storeCode" placeholder="门店名称 / 编码" />
    <input class="input" v-model="password" password placeholder="请输入门店密码" />
    <button class="btn" @tap="login">登 录</button>
  </view>
</template>
<script setup>
import { ref } from 'vue'
import { request } from '../../utils/request'
import { BRAND_NAME } from '../../config'

const brand = ref(BRAND_NAME)
const storeCode = ref('')
const password = ref('')

async function login() {
  if (!storeCode.value || !password.value) {
    uni.showToast({ title: '请输入门店和密码', icon: 'none' })
    return
  }
  try {
    const data = await request('/api/store_login.php', { method: 'POST', auth: false, data: { store_code: storeCode.value, password: password.value } })
    uni.setStorageSync('token', data.token)
    uni.setStorageSync('tenantId', data.store.tenant_id)
    uni.setStorageSync('storeName', data.store.name)
    uni.reLaunch({ url: '/pages/home/home' })
  } catch (e) {
    uni.showToast({ title: e.message, icon: 'none' })
  }
}
</script>
<style>
.page { padding: 40rpx; display: flex; flex-direction: column; gap: 24rpx; }
.logo { text-align: center; font-size: 44rpx; font-weight: bold; margin: 60rpx 0; }
.input { border: 1px solid #e5e7eb; border-radius: 16rpx; padding: 24rpx; font-size: 30rpx; background: #fff; }
.btn { background: #4f46e5; color: #fff; border-radius: 16rpx; margin-top: 20rpx; }
</style>
