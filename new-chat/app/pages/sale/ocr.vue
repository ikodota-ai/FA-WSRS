<template>
  <view class="page">
    <view class="bar">OCR 报销售（拍吊牌）</view>

    <view class="imgbox" @tap="choose">
      <image v-if="imgPath" :src="imgPath" class="img" mode="aspectFit"></image>
      <text v-else class="ph">📸 点击拍照 / 相册选择吊牌</text>
    </view>

    <button v-if="imgPath && !recognized" class="rbtn" @tap="recognize">开始识别</button>

    <view v-if="recognized" class="form">
      <view class="field"><text class="l">条码</text><input v-model="form.barcode" /></view>
      <view class="field"><text class="l">款名</text><input v-model="form.name" /></view>
      <view class="field"><text class="l">颜色</text><input v-model="form.color" /></view>
      <view class="field"><text class="l">尺码</text><input v-model="form.size" /></view>
      <view class="field"><text class="l">吊牌价</text><input v-model="form.retail_price" type="digit" /></view>
      <view class="field"><text class="l">数量</text>
        <view class="step"><text class="sbtn" @tap="dec">−</text><text class="q">{{ qty }}</text><text class="sbtn" @tap="inc">+</text></view>
      </view>
      <button class="sub" @tap="submit">确认并提交（自动建档 + 报销售）</button>
    </view>
  </view>
</template>
<script setup>
import { ref, reactive } from 'vue'
import { request, BASE_URL } from '../../utils/request'

const imgPath = ref('')
const recognized = ref(false)
const qty = ref(1)
const form = reactive({ barcode: '', name: '', color: '', size: '', retail_price: '' })

function genRequestId() { return Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 10) }

function choose() {
  uni.chooseImage({
    count: 1,
    success: (res) => {
      imgPath.value = res.tempFilePaths[0]
      recognized.value = false
    }
  })
}

function recognize() {
  const token = uni.getStorageSync('token')
  uni.uploadFile({
    url: BASE_URL + '/api/ocr_recognize.php',
    filePath: imgPath.value,
    name: 'file',
    header: {
      Authorization: 'Bearer ' + token,
      'X-Tenant-Id': String(uni.getStorageSync('tenantId') || 1)
    },
    success: (res) => {
      try {
        const body = JSON.parse(res.data)
        if (body.code === 0) {
          Object.assign(form, body.data)
          recognized.value = true
        } else {
          uni.showToast({ title: body.msg || '识别失败', icon: 'none' })
        }
      } catch (e) {
        uni.showToast({ title: '识别返回解析失败', icon: 'none' })
      }
    },
    fail: (e) => uni.showToast({ title: e.errMsg || '上传失败', icon: 'none' })
  })
}

function inc() { qty.value += 1 }
function dec() { if (qty.value > 1) qty.value -= 1 }

async function submit() {
  if (!form.barcode || !form.name) { uni.showToast({ title: '条码和款名必填', icon: 'none' }); return }
  try {
    const data = await request('/api/ocr_sale_submit.php', {
      method: 'POST',
      data: { request_id: genRequestId(), barcode: form.barcode, name: form.name, color: form.color, size: form.size, retail_price: form.retail_price, qty: qty.value }
    })
    uni.showToast({ title: '已上报 ' + data.total_qty + ' 件' })
    setTimeout(() => uni.navigateBack(), 800)
  } catch (e) {
    uni.showToast({ title: e.message, icon: 'none' })
  }
}
</script>
<style>
.page { padding: 20rpx; }
.bar { font-weight: bold; font-size: 32rpx; margin-bottom: 16rpx; }
.imgbox { background: #fff; border: 2rpx dashed #c7d2fe; border-radius: 16rpx; height: 380rpx; display: flex; align-items: center; justify-content: center; overflow: hidden; }
.img { width: 100%; height: 100%; }
.ph { color: #6b7280; }
.rbtn { margin-top: 16rpx; background: #4f46e5; color: #fff; }
.form { margin-top: 20rpx; }
.field { background: #fff; border-radius: 14rpx; padding: 16rpx 20rpx; margin-bottom: 14rpx; }
.field .l { display: block; font-size: 22rpx; color: #6b7280; margin-bottom: 6rpx; }
.field input { font-size: 28rpx; }
.step { display: flex; gap: 12rpx; align-items: center; }
.sbtn { width: 56rpx; height: 56rpx; text-align: center; line-height: 56rpx; background: #f3f4f6; border-radius: 12rpx; font-weight: bold; }
.q { font-weight: bold; min-width: 40rpx; text-align: center; }
.sub { margin-top: 20rpx; background: #4f46e5; color: #fff; }
</style>
