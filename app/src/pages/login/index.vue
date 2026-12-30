<template>
  <view class="login-page">
    <view class="brand">
      <image v-if="brand.logo" class="brand-logo" :src="brand.logo" mode="aspectFit" />
      <view v-else class="brand-logo brand-logo-text">博翔</view>
      <text class="brand-name">{{ brand.platformName || '博翔零售快速报销售系统' }}</text>
      <text class="brand-sub">门店 / 仓库端</text>
    </view>

    <view class="card">
      <view class="identity-tabs">
        <view
          v-for="item in identities"
          :key="item.value"
          class="identity-tab"
          :class="{ active: form.identity === item.value }"
          @click="switchIdentity(item.value)"
        >
          {{ item.label }}
        </view>
      </view>

      <view class="field">
        <text class="field-label">{{ codeLabel }}</text>
        <input
          v-model="form.code"
          class="field-input"
          :placeholder="codePlaceholder"
          :maxlength="form.identity === 'employee' ? 64 : 32"
        />
      </view>
      <view v-if="form.identity === 'staff'" class="field">
        <text class="field-label">店员姓名</text>
        <input v-model="form.staffName" class="field-input" placeholder="请输入店员姓名" maxlength="32" />
      </view>
      <view class="field">
        <text class="field-label">密码</text>
        <input v-model="form.password" class="field-input" placeholder="请输入密码" password maxlength="32" />
      </view>

      <button class="submit-btn" :disabled="submitting" :loading="submitting" @click="handleLogin">
        {{ submitting ? '登录中…' : '登 录' }}
      </button>

      <view v-if="form.identity === 'employee'" class="demo-tip">请输入企业子账号完整登录名，例如 warehouse@952446</view>
      <view v-else class="demo-tip">演示：门店 S001 / 123456 · 店员 S001 + 王小花 / 123456</view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app';
import { computed, reactive, ref } from 'vue';
import { login } from '@/api/auth';
import { loadBrand } from '@/store/brand';
import type { BrandInfo, StoreIdentity } from '@/api/types';
import { isLoggedIn, saveLogin } from '@/store/user';

const identities: { label: string; value: StoreIdentity }[] = [
  { label: '商家', value: 'merchant' },
  { label: '门店', value: 'store' },
  { label: '店员', value: 'staff' },
  { label: '企业员工', value: 'employee' }
];

const brand = ref<BrandInfo>({ platformName: '', logo: '', servicePhone: '' });
const submitting = ref(false);
const form = reactive({
  identity: 'store' as StoreIdentity,
  code: '',
  staffName: '',
  password: ''
});

const codeLabel = computed(() => {
  if (form.identity === 'merchant') return '商家账号';
  if (form.identity === 'employee') return '企业子账号';
  return '门店编码';
});

const codePlaceholder = computed(() => {
  if (form.identity === 'merchant') return '前缀@商家编号（老账号用原编码）';
  if (form.identity === 'employee') return '账号前缀@企业编号';
  return '请输入门店编码';
});

function switchIdentity(identity: StoreIdentity) {
  form.identity = identity;
}

async function handleLogin() {
  if (!form.code.trim()) {
    uni.showToast({ title: '请输入编码', icon: 'none' });
    return;
  }
  if (form.identity === 'staff' && !form.staffName.trim()) {
    uni.showToast({ title: '请输入店员姓名', icon: 'none' });
    return;
  }
  if (!form.password) {
    uni.showToast({ title: '请输入密码', icon: 'none' });
    return;
  }
  submitting.value = true;
  try {
    const result = await login(form.identity, form.code.trim(), form.password, form.staffName.trim() || undefined);
    saveLogin(result);
    uni.showToast({ title: '登录成功', icon: 'success' });
    setTimeout(() => uni.switchTab({ url: '/pages/index/index' }), 400);
  } catch (e) {
    // request 层已提示
  } finally {
    submitting.value = false;
  }
}

onShow(() => {
  if (isLoggedIn()) {
    uni.switchTab({ url: '/pages/index/index' });
    return;
  }
  loadBrand().then((data) => (brand.value = data));
});
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  background: linear-gradient(180deg, var(--brand-color, #2b6cb0) 0%, #4a90d9 320rpx, #f5f6fa 640rpx);
  padding: 120rpx 48rpx 48rpx;
  box-sizing: border-box;
}
.brand {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin-bottom: 56rpx;
}
.brand-logo {
  width: 128rpx;
  height: 128rpx;
  border-radius: 28rpx;
}
.brand-logo-text {
  background: #ffffff;
  color: #2b6cb0;
  font-size: 44rpx;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}
.brand-name {
  margin-top: 24rpx;
  font-size: 36rpx;
  font-weight: 600;
  color: #ffffff;
}
.brand-sub {
  margin-top: 8rpx;
  font-size: 24rpx;
  color: rgba(255, 255, 255, 0.85);
  letter-spacing: 8rpx;
}
.card {
  background: #ffffff;
  border-radius: 24rpx;
  padding: 40rpx 32rpx;
  box-shadow: 0 12rpx 40rpx rgba(43, 108, 176, 0.12);
}
.identity-tabs {
  display: flex;
  background: #f2f3f7;
  border-radius: 16rpx;
  padding: 8rpx;
  margin-bottom: 36rpx;
}
.identity-tab {
  flex: 1;
  text-align: center;
  padding: 16rpx 0;
  font-size: 28rpx;
  color: #606266;
  border-radius: 12rpx;
}
.identity-tab.active {
  background: #ffffff;
  color: #2b6cb0;
  font-weight: 600;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.08);
}
.field {
  margin-bottom: 28rpx;
}
.field-label {
  display: block;
  font-size: 26rpx;
  color: #606266;
  margin-bottom: 12rpx;
}
.field-input {
  height: 88rpx;
  background: #f7f8fa;
  border-radius: 12rpx;
  padding: 0 24rpx;
  font-size: 30rpx;
}
.submit-btn {
  margin-top: 16rpx;
  height: 92rpx;
  line-height: 92rpx;
  background: #2b6cb0;
  color: #ffffff;
  font-size: 32rpx;
  font-weight: 600;
  border-radius: 46rpx;
}
.submit-btn[disabled] {
  background: #9db8d2;
  color: #ffffff;
}
.demo-tip {
  margin-top: 28rpx;
  text-align: center;
  font-size: 22rpx;
  color: #a0a4ab;
}
</style>
