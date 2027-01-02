<template>
  <view class="sp-page" :style="rootStyle">
    <view v-if="!isStore" class="empty">仅门店账号可管理营业员</view>

    <block v-else>
      <button class="add-btn" @click="openAdd">＋ 新增营业员</button>

      <view v-if="!list.length" class="empty">暂无营业员，点击上方按钮新增</view>

      <view v-for="sp in list" :key="sp.id" class="sp-card">
        <view class="sp-main">
          <view class="sp-name-row">
            <text class="sp-name">{{ sp.name }}</text>
            <text v-if="sp.isDefault === '1'" class="badge badge-default">默认</text>
            <text class="badge" :class="sp.status === '0' ? 'badge-on' : 'badge-off'">{{ sp.status === '0' ? '在岗' : '已停用' }}</text>
          </view>
          <view class="sp-time">{{ sp.createTime || '' }}</view>
        </view>
        <view class="sp-ops">
          <text v-if="sp.status === '0' && sp.isDefault !== '1'" class="op" @click="handleSetDefault(sp)">设默认</text>
          <text class="op" @click="openReset(sp)">重置密码</text>
          <text v-if="sp.status === '0' && sp.isDefault !== '1'" class="op danger" @click="handleToggle(sp, '1')">停用</text>
          <text v-if="sp.status !== '0'" class="op" @click="handleToggle(sp, '0')">启用</text>
        </view>
      </view>
    </block>

    <view v-if="dialog.show" class="mask" @click="closeDialog">
      <view class="dialog" @click.stop>
        <view class="dialog-title">{{ dialog.mode === 'add' ? '新增营业员' : `重置「${dialog.targetName}」密码` }}</view>
        <input v-if="dialog.mode === 'add'" v-model="dialog.name" class="dialog-input" placeholder="营业员姓名" />
        <input v-model="dialog.password" class="dialog-input" type="password" placeholder="登录密码（至少6位）" />
        <view class="dialog-btns">
          <button class="dialog-btn" @click="closeDialog">取消</button>
          <button class="dialog-btn primary" :disabled="dialog.saving" :loading="dialog.saving" @click="confirmDialog">确定</button>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';
import { onShow } from '@dcloudio/uni-app';
import { ref } from 'vue';
import {
  addSalesperson,
  changeSalespersonStatus,
  listSalespersons,
  resetSalespersonPassword,
  setDefaultSalesperson
} from '@/api/org';
import type { Salesperson } from '@/api/types';
import { getUser } from '@/store/user';
import { ensurePageAccess } from '@/access/routeGuard';

const { rootStyle } = useTheme();

const list = ref<Salesperson[]>([]);
const isStore = ref(false);
const dialog = ref({
  show: false,
  mode: 'add' as 'add' | 'reset',
  targetId: 0,
  targetName: '',
  name: '',
  password: '',
  saving: false
});

function loadList() {
  listSalespersons()
    .then((data) => (list.value = data || []))
    .catch(() => {});
}

function openAdd() {
  dialog.value = { show: true, mode: 'add', targetId: 0, targetName: '', name: '', password: '', saving: false };
}

function openReset(sp: Salesperson) {
  dialog.value = { show: true, mode: 'reset', targetId: sp.id, targetName: sp.name, name: '', password: '', saving: false };
}

function closeDialog() {
  dialog.value.show = false;
}

function confirmDialog() {
  const current = dialog.value;
  const password = current.password.trim();
  if (current.mode === 'add' && !current.name.trim()) {
    uni.showToast({ title: '请填写姓名', icon: 'none' });
    return;
  }
  if (password.length < 6) {
    uni.showToast({ title: '密码至少6位', icon: 'none' });
    return;
  }
  current.saving = true;
  const action =
    current.mode === 'add'
      ? addSalesperson(current.name.trim(), password)
      : resetSalespersonPassword(current.targetId, password);
  action
    .then(() => {
      uni.showToast({ title: current.mode === 'add' ? '已新增' : '密码已重置', icon: 'success' });
      closeDialog();
      loadList();
    })
    .catch(() => {})
    .finally(() => (current.saving = false));
}

function handleSetDefault(sp: Salesperson) {
  uni.showModal({
    title: '设为默认营业员',
    content: `报单时将默认带出「${sp.name}」，确认设置？`,
    success: (res) => {
      if (!res.confirm) return;
      setDefaultSalesperson(sp.id)
        .then(() => {
          uni.showToast({ title: '已设置', icon: 'success' });
          loadList();
        })
        .catch(() => {});
    }
  });
}

function handleToggle(sp: Salesperson, status: '0' | '1') {
  const label = status === '1' ? '停用' : '启用';
  uni.showModal({
    title: `${label}营业员`,
    content: status === '1' ? `停用后「${sp.name}」无法登录与报单，确认停用？` : `确认重新启用「${sp.name}」？`,
    success: (res) => {
      if (!res.confirm) return;
      changeSalespersonStatus(sp.id, status)
        .then(() => {
          uni.showToast({ title: `已${label}`, icon: 'success' });
          loadList();
        })
        .catch(() => {});
    }
  });
}

onShow(() => {
  if (!ensurePageAccess('pages/org/salesperson')) return;
  isStore.value = getUser()?.identity === 'store';
  if (isStore.value) {
    loadList();
  }
});
</script>

<style scoped>
.sp-page {
  min-height: 100vh;
  background: var(--f-bg);
  padding: 24rpx;
  box-sizing: border-box;
}
.add-btn {
  height: 88rpx;
  line-height: 88rpx;
  background: var(--f-primary);
  color: var(--f-primary-contrast);
  font-size: 30rpx;
  font-weight: 600;
  border-radius: 16rpx;
  margin-bottom: 24rpx;
}
.empty {
  text-align: center;
  color: var(--f-muted);
  font-size: 26rpx;
  padding: 96rpx 0;
}
.sp-card {
  background: var(--f-surface);
  border-radius: 20rpx;
  padding: 28rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 6rpx 24rpx rgba(31, 35, 41, 0.06);
}
.sp-name-row {
  display: flex;
  align-items: center;
  gap: 12rpx;
}
.sp-name {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--f-text);
}
.badge {
  font-size: 20rpx;
  padding: 4rpx 14rpx;
  border-radius: 8rpx;
}
.badge-default {
  background: var(--f-primary-soft);
  color: var(--f-primary);
}
.badge-on {
  background: var(--f-success-soft);
  color: var(--f-success);
}
.badge-off {
  background: var(--f-danger-soft);
  color: var(--f-danger);
}
.sp-time {
  margin-top: 10rpx;
  font-size: 22rpx;
  color: var(--f-muted);
}
.sp-ops {
  display: flex;
  gap: 28rpx;
  margin-top: 20rpx;
  padding-top: 20rpx;
  border-top: 1rpx solid var(--f-line);
}
.op {
  font-size: 26rpx;
  color: var(--f-primary);
}
.op.danger {
  color: var(--f-danger);
}
.mask {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.45);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 99;
}
.dialog {
  width: 600rpx;
  background: var(--f-surface);
  border-radius: 20rpx;
  padding: 36rpx 32rpx;
}
.dialog-title {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--f-text);
  margin-bottom: 24rpx;
}
.dialog-input {
  height: 80rpx;
  background: var(--f-bg);
  border-radius: 12rpx;
  padding: 0 24rpx;
  font-size: 28rpx;
  margin-bottom: 20rpx;
}
.dialog-btns {
  display: flex;
  gap: 20rpx;
  margin-top: 12rpx;
}
.dialog-btn {
  flex: 1;
  height: 80rpx;
  line-height: 80rpx;
  background: var(--f-line);
  color: var(--f-text-2);
  font-size: 28rpx;
  border-radius: 12rpx;
}
.dialog-btn.primary {
  background: var(--f-primary);
  color: var(--f-primary-contrast);
}
</style>
