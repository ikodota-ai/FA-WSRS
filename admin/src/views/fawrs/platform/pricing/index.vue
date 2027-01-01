<template>
  <div class="p-2 pricing-page">
    <el-alert
      class="mb-2"
      type="info"
      show-icon
      :closable="false"
      title="按件充值适用于 ITEM（销售扣件、退货返件）；包期价格适用于 PERIOD（包月/包年服务）；NONE 不计件，也不需要在线续费价格。"
    />

    <el-result v-if="tabs.length === 0" icon="warning" title="没有收费项目权限" sub-title="请联系平台管理员分配按件档位或服务价格权限。" />

    <el-tabs v-else v-model="activeTab" type="border-card" @tab-change="handleTabChange">
      <el-tab-pane v-if="hasTab('item')" label="按件充值档位" name="item" lazy>
        <package-panel />
      </el-tab-pane>
      <el-tab-pane v-if="hasTab('period')" label="包期服务价格" name="period" lazy>
        <service-plan-panel />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup name="FawrsPlatformPricing" lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useUserStore } from '@/store/modules/user';
import PackagePanel from '../package.vue';
import ServicePlanPanel from '../servicePlan.vue';
import { pricingTabs, resolveInitialTab, type PricingTab } from '../pricingTabs';

const route = useRoute();
const router = useRouter();
const userStore = useUserStore();
const tabs = computed(() => pricingTabs(userStore.permissions || []));
const activeTab = ref<PricingTab | ''>(resolveInitialTab(route.path, route.query.tab, tabs.value) || '');

function hasTab(tab: PricingTab) {
  return tabs.value.includes(tab);
}

function syncFromRoute() {
  const next = resolveInitialTab(route.path, route.query.tab, tabs.value);
  if (next) {
    activeTab.value = next;
  }
}

function handleTabChange(name: string | number) {
  if (name !== 'item' && name !== 'period') {
    return;
  }
  router.replace({ query: { ...route.query, tab: name } });
}

watch([() => route.path, () => route.query.tab, tabs], syncFromRoute);
</script>

<style scoped>
.pricing-page :deep(.el-tabs__content) {
  padding: 0;
}
</style>
