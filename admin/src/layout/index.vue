<template>
  <div :class="classObj" class="app-wrapper" :style="{ '--current-color': theme }">
    <div v-if="device === 'mobile' && sidebar.opened" class="drawer-bg" @click="handleClickOutside" />
    <side-bar v-if="!sidebar.hide && !renewalOnly" class="sidebar-container" />
    <div :class="{ hasTagsView: needTagsView, sidebarHide: sidebar.hide }" class="main-container">
      <!-- <el-scrollbar>
        <div :class="{ 'fixed-header': fixedHeader }">
          <navbar ref="navbarRef" @setLayout="setLayout" />
          <tags-view v-if="needTagsView" />
        </div>
        <app-main />
        <settings ref="settingRef" />
      </el-scrollbar> -->
      <div :class="{ 'fixed-header': fixedHeader }">
        <navbar ref="navbarRef" @set-layout="setLayout" />
        <tags-view v-if="needTagsView && !renewalOnly" />
      </div>
      <el-alert
        v-if="impersonation"
        type="warning"
        :closable="false"
        class="demo-banner impersonation-banner"
        show-icon
      >
        <template #default>
          <div class="flex items-center justify-between gap-3">
            <span>平台代操作：{{ impersonation.companyName || impersonation.tenantId }}（{{ impersonation.username || '' }}），所有操作将记录审计。</span>
            <el-button size="small" type="warning" plain :loading="returning" @click="returnToPlatform">退出并返回平台</el-button>
          </div>
        </template>
      </el-alert>
      <el-alert
        v-if="demoInfo.active"
        :title="demoInfo.message"
        :type="demoInfo.mode === 'readonly' ? 'warning' : 'info'"
        :closable="false"
        class="demo-banner"
        show-icon
      />
      <el-alert
        v-if="expiryInfo.remind"
        :title="expiryInfo.message"
        type="error"
        :closable="false"
        class="demo-banner"
        show-icon
      />
      <app-main />
      <settings ref="settingRef" />
    </div>
  </div>
</template>

<script setup lang="ts">
import SideBar from './components/Sidebar/index.vue';
import { AppMain, Navbar, Settings, TagsView } from './components';
import { useAppStore } from '@/store/modules/app';
import { useSettingsStore } from '@/store/modules/settings';
import { NavTypeEnum } from '@/enums/NavTypeEnum';
import { initWebSocket } from '@/utils/websocket';
import request from '@/utils/request';
import { initSSE } from '@/utils/sse';
import { exitImpersonation } from '@/api/fawrs/platform';
import { getImpersonationContext, restorePlatformToken, type ImpersonationContext } from '@/utils/impersonation';
import { ElMessage } from 'element-plus';
import { useRoute, useRouter } from 'vue-router';
import { getCurrentSubscription, getSubscriptionPayConfig } from '@/api/fawrs/subscription';
import { getSubscriptionViewState, subscriptionCopy } from '@/views/fawrs/subscription/subscriptionUtils';

const settingsStore = useSettingsStore();
const theme = computed(() => settingsStore.theme);
const sidebar = computed(() => useAppStore().sidebar);
const device = computed(() => useAppStore().device);
const needTagsView = computed(() => settingsStore.tagsView);
const fixedHeader = computed(() => settingsStore.fixedHeader);
const layout = computed(() => settingsStore.navType);

// 根据布局模式判断是否显示侧边栏
const showSidebar = computed(() => {
  if (sidebar.value.hide) return false;
  return layout.value === NavTypeEnum.LEFT || layout.value === NavTypeEnum.MIX;
});

const classObj = computed(() => ({
  hideSidebar: !sidebar.value.opened,
  openSidebar: sidebar.value.opened,
  withoutAnimation: sidebar.value.withoutAnimation,
  mobile: device.value === 'mobile'
}));

const { width } = useWindowSize();
const WIDTH = 992; // refer to Bootstrap's responsive design

watchEffect(() => {
  if (device.value === 'mobile') {
    useAppStore().closeSideBar({ withoutAnimation: false });
  }
  if (width.value - 1 < WIDTH) {
    useAppStore().toggleDevice('mobile');
    useAppStore().closeSideBar({ withoutAnimation: true });
  } else {
    useAppStore().toggleDevice('desktop');
  }
});

const navbarRef = ref<InstanceType<typeof Navbar>>();

// 演示模式横幅（M13）：当前租户为演示租户且模式开启时显示
const demoInfo = ref<any>({ active: false, mode: 'off', message: '' });
const impersonation = ref<ImpersonationContext | null>(getImpersonationContext());
const returning = ref(false);
const route = useRoute();
const router = useRouter();
const renewalOnly = ref(false);

async function loadSubscriptionState() {
  try {
    const { data } = await getCurrentSubscription();
    let graceDays = 7;
    try {
      const payConfig = await getSubscriptionPayConfig();
      const configuredDays = Number(payConfig.data?.graceDays);
      if (Number.isFinite(configuredDays)) graceDays = configuredDays;
    } catch {
      graceDays = 7;
    }
    const state = getSubscriptionViewState(data || {}, Date.now(), graceDays);
    renewalOnly.value = subscriptionCopy(state).renewalOnly;
    if (renewalOnly.value && route.path !== '/fawrs/subscription') {
      await router.replace('/fawrs/subscription');
    }
  } catch {
    renewalOnly.value = false;
  }
}

watch(
  () => route.path,
  (path) => {
    if (renewalOnly.value && path !== '/fawrs/subscription') {
      router.replace('/fawrs/subscription');
    }
  }
);

async function returnToPlatform() {
  if (!impersonation.value) return;
  returning.value = true;
  try {
    await exitImpersonation();
    const returnTo = impersonation.value.returnTo || '/';
    restorePlatformToken();
    window.location.replace(returnTo);
  } catch (error) {
    ElMessage.error('返回平台失败，请检查网络或重新登录平台');
  } finally {
    returning.value = false;
  }
}
onMounted(async () => {
  loadSubscriptionState();
  try {
    const res: any = await request({ url: '/fawrs/demo/info', method: 'get' });
    demoInfo.value = res.data || { active: false };
  } catch {
    demoInfo.value = { active: false };
  }
});

// 租户到期横幅（M14.1）：企业到期前 N 天提醒（平台租户/无到期时间不显示）
const expiryInfo = ref<any>({ remind: false, message: '' });
onMounted(async () => {
  try {
    const res: any = await request({ url: '/fawrs/workbench/notice', method: 'get' });
    expiryInfo.value = res.data || { remind: false };
  } catch {
    expiryInfo.value = { remind: false };
  }
});
const settingRef = ref<InstanceType<typeof Settings>>();

onMounted(() => {
  nextTick(() => {
    navbarRef.value?.initTenantList();
  });
});

onMounted(() => {
  const protocol = window.location.protocol === 'https:' ? 'wss://' : 'ws://';
  initWebSocket(protocol + window.location.host + import.meta.env.VITE_APP_BASE_API + '/resource/websocket');
});

onMounted(() => {
  initSSE(import.meta.env.VITE_APP_BASE_API + '/resource/sse');
});

const handleClickOutside = () => {
  useAppStore().closeSideBar({ withoutAnimation: false });
};

const setLayout = () => {
  settingRef.value?.openSetting();
};
</script>

<style lang="scss" scoped>
@use '@/assets/styles/mixin.scss';
@use '@/assets/styles/variables.module.scss' as *;

.app-wrapper {
  @include mixin.clearfix;
  position: relative;
  height: 100%;
  width: 100%;

  &.mobile.openSidebar {
    position: fixed;
    top: 0;
  }
}

.drawer-bg {
  background: #000;
  opacity: 0.3;
  width: 100%;
  top: 0;
  height: 100%;
  position: absolute;
  z-index: 999;
}

.fixed-header {
  position: fixed;
  top: 0;
  right: 0;
  z-index: 9;
  width: calc(100% - #{$base-sidebar-width});
  transition: width 0.28s;
  background: $fixed-header-bg;
  box-shadow: 0 2px 8px rgba(0, 21, 41, 0.10);
}

.hideSidebar .fixed-header {
  width: calc(100% - 54px);
}

.sidebarHide .fixed-header {
  width: 100%;
}

.mobile .fixed-header {
  width: 100%;
}
</style>

<style scoped>
.demo-banner {
  border-radius: 0;
}
</style>
