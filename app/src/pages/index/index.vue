<template>
  <view class="f-page home-page" :style="rootStyle">
    <view class="header">
      <view class="header-main">
        <view class="f-eyebrow">{{ brand.platformName || 'FA-WSRS' }} / {{ isEmployee ? 'ENTERPRISE' : 'STORE' }}</view>
        <view class="hello">{{ greeting }}，{{ user?.displayName || '同事' }}</view>
        <view class="sub">{{ user?.storeName || identityLabel(user?.identity) + '工作台' }}<text v-if="user?.storeName"> · {{ identityLabel(user?.identity) }}</text></view>
      </view>
      <view class="notify-entry" @click="goNotify">
        <view class="bell-mark">讯</view>
        <text v-if="unreadCount > 0" class="notify-badge">{{ unreadCount > 99 ? '99+' : unreadCount }}</text>
      </view>
    </view>

    <view class="hero">
      <view class="hero-grid"></view>
      <view class="f-eyebrow hero-kicker">{{ isEmployee ? 'RISK & FULFILLMENT' : 'TRACEABLE SALES' }}</view>
      <view class="hero-title">{{ isEmployee ? '企业协同作业台' : '扫码报销售' }}</view>
      <view class="hero-desc">{{ isEmployee ? '仓库出库、退货核验与风险复核，状态实时同步。' : '溯源码自动匹配商品，上报后顾客即可扫码领奖。' }}</view>
      <view v-if="isEmployee" class="hero-actions">
        <view v-if="canShip" class="hero-btn" @click="goWarehouse('ship')">发货扫码 <text>↗</text></view>
        <view v-else-if="canReturn" class="hero-btn" @click="goWarehouse('return')">退货收货 <text>↗</text></view>
        <view v-else-if="canViewMall" class="hero-btn" @click="goMallOrders">商城拣货 <text>↗</text></view>
        <view v-else-if="riskAvailable || hasRiskPermission" class="hero-btn" @click="goRisk">风险待办 <text>↗</text></view>
        <view v-else class="hero-btn" @click="goNotify">查看消息 <text>↗</text></view>
      </view>
      <view v-else class="hero-btn" @click="goScan">开始扫码 <text>↗</text></view>
      <view class="hero-code">
        <view class="scan-corner tl"></view><view class="scan-corner tr"></view>
        <view class="scan-corner bl"></view><view class="scan-corner br"></view>
        <view class="scan-line"></view>
      </view>
      <view class="hero-perforation"></view>
    </view>

    <view class="metrics">
      <view v-if="!isEmployee" class="metric">
        <view class="metric-label">今日报单</view>
        <view class="metric-value">{{ todayCount === null ? '—' : todayCount }}<small>单</small></view>
      </view>
      <view v-if="isEmployee" class="metric">
        <view class="metric-label">风险待办</view>
        <view class="metric-value">{{ riskTotal }}<small>条</small></view>
      </view>
      <view v-if="user?.identity === 'staff'" class="metric">
        <view class="metric-label">可结算佣金</view>
        <view class="metric-value">{{ availableCommission }}<small>元</small></view>
      </view>
      <view class="metric">
        <view class="metric-label">未读消息</view>
        <view class="metric-value">{{ unreadCount }}<small>条</small></view>
      </view>
    </view>

    <view class="f-section-head">
      <text class="f-section-title">常用作业</text>
      <text class="f-section-link">{{ isEmployee ? '企业权限' : '门店工具' }}</text>
    </view>

    <view class="action-grid">
      <template v-if="!isEmployee">
        <view class="action-card primary" @click="goScan">
          <view class="action-mark">扫</view>
          <view class="action-title">扫码报销售</view>
          <view class="action-desc">即扫即报，同码合并</view>
        </view>
        <view class="action-card" @click="ocrTodo">
          <view class="action-mark">OCR</view>
          <view class="action-title">凭证识别</view>
          <view class="action-desc">拍吊牌辅助录入</view>
        </view>
      </template>
      <template v-else>
        <view v-if="canShip" class="action-card primary" @click="goWarehouse('ship')">
          <view class="action-mark">发</view>
          <view class="action-title">仓库发货</view>
          <view class="action-desc">逐码暂存，确认出库</view>
        </view>
        <view v-if="canReturn" class="action-card" @click="goWarehouse('return')">
          <view class="action-mark">退</view>
          <view class="action-title">退货收货</view>
          <view class="action-desc">定位原销售与追溯周期</view>
        </view>
        <view v-if="canViewMall" class="action-card" @click="goMallOrders">
          <view class="action-mark">单</view>
          <view class="action-title">商城拣货</view>
          <view class="action-desc">按订单核验溯源码</view>
        </view>
        <view v-if="riskAvailable || hasRiskPermission" class="action-card" @click="goRisk">
          <view class="action-mark">控</view>
          <view class="action-title">风险中心</view>
          <view class="action-desc">{{ riskTotal > 0 ? `${riskTotal} 条待复核` : '退货与解除记录' }}</view>
        </view>
      </template>
      <view v-if="user?.identity === 'store'" class="action-card" @click="goSalesperson">
        <view class="action-mark">员</view>
        <view class="action-title">营业员</view>
        <view class="action-desc">维护店员资料</view>
      </view>
      <view v-if="user?.identity === 'staff'" class="action-card" @click="goCommission">
        <view class="action-mark">佣</view>
        <view class="action-title">我的佣金</view>
        <view class="action-desc">账单、结算与收款</view>
      </view>
    </view>

    <view v-if="latestRisk" class="alert-card" @click="goRiskDetail(latestRisk.id)">
      <view class="alert-mark">!</view>
      <view class="alert-main">
        <view class="alert-title">{{ riskTypeText(latestRisk.type) }} · {{ latestRisk.targetName || '待复核对象' }}</view>
        <view class="f-code alert-code">触发 {{ latestRisk.triggerCount || 0 }} 次 · {{ latestRisk.createTime || '' }}</view>
      </view>
      <text class="alert-arrow">›</text>
    </view>

    <view class="quick-list">
      <view v-if="isEmployee && canViewWarehouseRecords" class="quick-row" @click="goWarehouse('orders')">
        <text>仓库发货记录</text><text class="quick-arrow">›</text>
      </view>
      <view v-if="!isEmployee" class="quick-row" @click="goList">
        <text>销售单据与退货记录</text><text class="quick-arrow">›</text>
      </view>
      <view class="quick-row" @click="goNotifySettings">
        <text>通知偏好与订阅提醒</text><text class="quick-arrow">›</text>
      </view>
    </view>

    <view v-if="isEmployee && !canShip && !canReturn" class="notice">
      仓库功能由企业角色和仓库数据范围授权；你仍可处理分配给自己的风险与通知。
    </view>
    <view v-else-if="user?.identity === 'merchant'" class="notice">
      商家可选择名下门店代报；提交前请确认本次领奖归属员工。
    </view>

    <view class="footer">{{ brand.platformName }} · 溯源销售与顾客领奖一体化</view>
  </view>
</template>

<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app';
import { computed, ref } from 'vue';
import { loadBrand } from '@/store/brand';
import { getNotifyUnreadCount } from '@/api/notify';
import { getCommissionSummary } from '@/api/commission';
import { pageSale } from '@/api/sale';
import { pageRiskAlerts, type RiskAlert } from '@/api/risk';
import type { BrandInfo, LoginResult } from '@/api/types';
import { getUser, identityLabel } from '@/store/user';
import { correctWorkspace } from '@/store/workspace';
import { ensurePageAccess } from '@/access/routeGuard';
import { useTheme } from '@/store/theme';

const { rootStyle } = useTheme();
const user = ref<LoginResult | null>(null);
const unreadCount = ref(0);
const todayCount = ref<number | null>(null);
const riskTotal = ref(0);
const riskAvailable = ref(false);
const latestRisk = ref<RiskAlert | null>(null);
const availableCommission = ref('0.00');
const brand = ref<BrandInfo>({ platformName: '', logo: '', servicePhone: '' });

const greeting = computed(() => {
  const hour = new Date().getHours();
  if (hour < 6) return '夜深了';
  if (hour < 12) return '早上好';
  if (hour < 18) return '下午好';
  return '晚上好';
});

const isEmployee = computed(() => user.value?.identity === 'employee');
const canShip = computed(() => hasPermission('fawrs:warehouse:ship'));
const canReturn = computed(() => hasPermission('fawrs:warehouse:return'));
const canViewMall = computed(() => hasPermission('fawrs:mallOrder:list'));
const canViewWarehouseRecords = computed(() => canShip.value || canReturn.value);
const hasRiskPermission = computed(() => hasPermission('fawrs:risk:list') || hasPermission('fawrs:risk:handle'));

function hasPermission(permission: string): boolean {
  const permissions = user.value?.permissions || [];
  return permissions.includes(permission) || permissions.includes('*:*:*');
}

function localDate(): string {
  const now = new Date();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${now.getFullYear()}-${month}-${day}`;
}

function riskTypeText(type?: string): string {
  if (type === 'CODE') return '单码异常';
  if (type === 'STAFF') return '店员风险';
  if (type === 'STORE') return '门店风险';
  return '售后风险';
}

async function loadTodaySales() {
  if (isEmployee.value) return;
  try {
    const today = localDate();
    const page = await pageSale({ pageNum: 1, pageSize: 1, startDate: today, endDate: today });
    todayCount.value = Number(page.total || 0);
  } catch {
    todayCount.value = null;
  }
}

async function loadCommission() {
  if (user.value?.identity !== 'staff') return;
  try {
    const summary = await getCommissionSummary();
    availableCommission.value = (Number(summary.availableFen || 0) / 100).toFixed(2);
  } catch {
    availableCommission.value = '0.00';
  }
}

async function loadRisks() {
  if (!isEmployee.value) return;
  try {
    const page = await pageRiskAlerts({ pageNum: 1, pageSize: 1, status: 'OPEN' }, true);
    riskTotal.value = Number(page.total || 0);
    latestRisk.value = page.rows?.[0] || null;
    riskAvailable.value = true;
  } catch {
    riskAvailable.value = false;
    riskTotal.value = 0;
    latestRisk.value = null;
  }
}

function goWarehouse(page: 'ship' | 'return' | 'orders') {
  uni.navigateTo({ url: `/pages/warehouse/${page}` });
}
function goMallOrders() { uni.navigateTo({ url: '/pages/warehouse/mall-orders' }); }
function goScan() { uni.navigateTo({ url: '/pages/sale/scan' }); }
function ocrTodo() { uni.navigateTo({ url: '/pages/sale/ocr' }); }
function goSalesperson() { uni.navigateTo({ url: '/pages/org/salesperson' }); }
function goCommission() { uni.navigateTo({ url: '/pages/commission/index' }); }
function goNotify() { uni.navigateTo({ url: '/pages/notify/index' }); }
function goNotifySettings() { uni.navigateTo({ url: '/pages/notify/settings' }); }
function goRisk() { uni.navigateTo({ url: '/pages/risk/list' }); }
function goRiskDetail(id: number) { uni.navigateTo({ url: `/pages/risk/detail?id=${id}` }); }
function goList() { uni.switchTab({ url: '/pages/sale/list' }); }

onShow(() => {
  if (!ensurePageAccess('pages/index/index')) return;
  user.value = getUser();
  correctWorkspace(user.value?.identity);
  loadBrand(false, user.value?.tenantId).then((data) => (brand.value = data));
  getNotifyUnreadCount().then((data) => {
    unreadCount.value = Number(data?.unreadCount || 0);
  }).catch(() => {});
  loadTodaySales();
  loadCommission();
  loadRisks();
});
</script>

<style scoped>
.home-page { padding-top: calc(24rpx + env(safe-area-inset-top)); }
.header { display: flex; justify-content: space-between; align-items: flex-start; padding: 18rpx 4rpx 30rpx; }
.header-main { min-width: 0; flex: 1; }
.hello { margin-top: 10rpx; font-size: 42rpx; line-height: 1.18; font-weight: 680; letter-spacing: -1.8rpx; }
.sub { margin-top: 10rpx; color: var(--f-muted); font-size: 23rpx; }
.notify-entry { position: relative; width: 76rpx; height: 76rpx; display: grid; place-items: center; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); }
.bell-mark { font: 650 23rpx/1 ui-monospace, SFMono-Regular, Menlo, monospace; color: var(--f-text); }
.notify-badge { position: absolute; right: -8rpx; top: -8rpx; min-width: 30rpx; height: 30rpx; line-height: 30rpx; padding: 0 7rpx; border-radius: 16rpx; background: var(--f-danger); color: var(--f-primary-contrast); font-size: 18rpx; text-align: center; }
.hero { position: relative; min-height: 300rpx; padding: 34rpx 32rpx; overflow: hidden; border-radius: var(--f-radius-lg); background: var(--f-hero); color: var(--f-hero-text); box-shadow: var(--f-shadow); }
.hero-grid { position: absolute; inset: 0; opacity: .08; background-image: linear-gradient(var(--f-hero-text) 1rpx, transparent 1rpx), linear-gradient(90deg, var(--f-hero-text) 1rpx, transparent 1rpx); background-size: 38rpx 38rpx; }
.hero-kicker { position: relative; color: var(--f-hero-muted); }
.hero-title { position: relative; margin-top: 22rpx; font-size: 44rpx; font-weight: 680; letter-spacing: -2rpx; }
.hero-desc { position: relative; width: 430rpx; margin-top: 12rpx; color: var(--f-hero-muted); font-size: 23rpx; line-height: 1.6; }
.hero-actions { display: flex; gap: 14rpx; }
.hero-btn { position: relative; display: inline-flex; gap: 18rpx; margin-top: 26rpx; padding: 16rpx 22rpx; border-radius: var(--f-radius); background: var(--f-primary); color: var(--f-primary-contrast); font-size: 24rpx; font-weight: 650; }
.hero-code { position: absolute; right: 30rpx; top: 86rpx; width: 126rpx; height: 126rpx; opacity: .32; }
.scan-corner { position: absolute; width: 28rpx; height: 28rpx; border-color: var(--f-hero-muted); border-style: solid; }
.scan-corner.tl { left: 0; top: 0; border-width: 4rpx 0 0 4rpx; }
.scan-corner.tr { right: 0; top: 0; border-width: 4rpx 4rpx 0 0; }
.scan-corner.bl { left: 0; bottom: 0; border-width: 0 0 4rpx 4rpx; }
.scan-corner.br { right: 0; bottom: 0; border-width: 0 4rpx 4rpx 0; }
.scan-line { position: absolute; left: 8rpx; right: 8rpx; top: 60rpx; height: 2rpx; background: var(--f-hero-muted); }
.hero-perforation { position: absolute; left: 0; right: 0; bottom: 0; height: 6rpx; background: repeating-linear-gradient(90deg, var(--f-accent) 0 4rpx, transparent 4rpx 12rpx); opacity: .75; }
.metrics { display: grid; grid-auto-flow: column; grid-auto-columns: 1fr; margin-top: 16rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); overflow: hidden; }
.metric { position: relative; padding: 24rpx; }
.metric + .metric:before { content: ''; position: absolute; left: 0; top: 24rpx; bottom: 24rpx; width: 1rpx; background: var(--f-line); }
.metric-label { color: var(--f-muted); font-size: 21rpx; }
.metric-value { margin-top: 8rpx; color: var(--f-text); font: 680 36rpx/1.1 ui-monospace, SFMono-Regular, Menlo, monospace; letter-spacing: -1rpx; }
.metric-value small { margin-left: 5rpx; color: var(--f-muted); font: 400 20rpx/1 sans-serif; }
.action-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 16rpx; }
.action-grid .action-card:only-child { grid-column: 1 / -1; }
.action-card { min-height: 190rpx; padding: 26rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); box-shadow: var(--f-shadow); }
.action-card.primary { border-color: transparent; background: var(--f-hero); color: var(--f-hero-text); }
.action-mark { width: 54rpx; height: 54rpx; display: grid; place-items: center; border-radius: 10rpx; background: var(--f-surface-2); color: var(--f-text-2); font: 650 21rpx/1 ui-monospace, SFMono-Regular, Menlo, monospace; }
.action-card.primary .action-mark { background: var(--f-primary); color: var(--f-primary-contrast); }
.action-title { margin-top: 22rpx; font-size: 28rpx; font-weight: 650; }
.action-desc { margin-top: 8rpx; color: var(--f-muted); font-size: 21rpx; line-height: 1.45; }
.action-card.primary .action-desc { color: var(--f-hero-muted); }
.alert-card { display: flex; align-items: center; gap: 18rpx; margin-top: 18rpx; padding: 24rpx; border: 1rpx solid color-mix(in srgb, var(--f-warning) 28%, var(--f-line)); border-radius: var(--f-radius); background: color-mix(in srgb, var(--f-warning) 8%, var(--f-surface)); }
.alert-mark { width: 48rpx; height: 48rpx; display: grid; place-items: center; flex: 0 0 48rpx; border-radius: 50%; background: color-mix(in srgb, var(--f-warning) 15%, transparent); color: var(--f-warning); font-weight: 700; }
.alert-main { flex: 1; min-width: 0; }
.alert-title { font-size: 25rpx; font-weight: 650; }
.alert-code { margin-top: 8rpx; color: var(--f-muted); font-size: 19rpx; }
.alert-arrow { color: var(--f-warning); font-size: 38rpx; }
.quick-list { margin-top: 18rpx; border: 1rpx solid var(--f-line); border-radius: var(--f-radius); background: var(--f-surface); overflow: hidden; }
.quick-row { display: flex; justify-content: space-between; align-items: center; padding: 28rpx; color: var(--f-text-2); font-size: 25rpx; }
.quick-row + .quick-row { border-top: 1rpx solid var(--f-line); }
.quick-arrow { color: var(--f-muted); font-size: 34rpx; }
.notice { margin-top: 20rpx; padding: 22rpx 24rpx; border-left: 5rpx solid var(--f-warning); background: color-mix(in srgb, var(--f-warning) 8%, transparent); color: var(--f-warning); font-size: 22rpx; line-height: 1.6; }
.footer { margin-top: 42rpx; text-align: center; color: var(--f-muted); font-size: 19rpx; letter-spacing: .5rpx; }
</style>
