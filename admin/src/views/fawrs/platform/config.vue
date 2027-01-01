<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>第三方集成状态（凭证留空开发，Mock 降级；切换 provider 后重启生效）</template>
      <el-table :data="integrationRows" stripe size="small">
        <el-table-column prop="domain" label="集成域" width="140" />
        <el-table-column prop="provider" label="当前 provider" width="140" />
        <el-table-column prop="available" label="可用" width="90">
          <template #default="{ row }">
            <el-tag :type="row.available ? 'success' : 'danger'" size="small">{{ row.available ? '可用' : '不可用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="impl" label="实现类" min-width="200" />
      </el-table>
    </el-card>

    <el-card shadow="hover" class="mt-2">
      <template #header>
        <div class="config-head">
          <span>平台配置（计费默认值 / 阈值可调范围）</span>
          <el-button v-hasPermi="['fawrs:platform:demoReset']" type="warning" plain size="small" :loading="resetting" @click="resetDemo"
            >立即重置 990424 演示数据</el-button
          >
        </div>
      </template>
      <el-alert
        type="info"
        :closable="false"
        class="config-tip"
        title="这里维护数据库中的通知文案、模板 ID/编码、计费默认值和领奖参数。公众号/短信 AK、开放平台等服务器凭证请改 /opt/fawrs/.env 并重启后端，不在这里填写。"
      />
      <el-radio-group v-model="activeConfigGroup" class="config-group-tabs">
        <el-radio-button v-for="group in PLATFORM_CONFIG_GROUPS" :key="group.value" :value="group.value">
          {{ group.label }}（{{ configCount(group.value) }}）
        </el-radio-button>
      </el-radio-group>
      <el-table v-loading="loading" :data="filteredConfigs" stripe size="small">
        <el-table-column label="配置项" min-width="280">
          <template #default="{ row }">
            <div class="config-name">{{ configDisplayName(row.configKey) }}</div>
            <div class="config-key">{{ row.configKey }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="configValue" label="配置值" width="130" />
        <el-table-column prop="remark" label="说明" min-width="220" show-overflow-tooltip />
        <el-table-column prop="updateTime" label="更新时间" width="165" />
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEdit(row)">修改</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialog" title="修改配置" width="440px">
      <el-form label-width="90px">
        <el-form-item label="配置键">
          <span>{{ current?.configKey }}</span>
        </el-form-item>
        <el-form-item label="配置值" required>
          <el-input v-model="editValue" />
        </el-form-item>
        <el-form-item label="说明">
          <span>{{ current?.remark }}</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsPlatformConfig" lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { getPlatformConfig, resetDemoData, savePlatformConfig } from '@/api/fawrs/platform';
import { PLATFORM_CONFIG_GROUPS, configDisplayName, configGroup, type PlatformConfigGroup } from './platformConfigUtils';

const route = useRoute();
const configs = ref<any[]>([]);
const integrations = ref<Record<string, any>>({});
const loading = ref(false);
const dialog = ref(false);
const saving = ref(false);
const resetting = ref(false);
const current = ref<any>(null);
const editValue = ref('');
const requestedGroup = route.query.group ? String(route.query.group) : 'notify';
const activeConfigGroup = ref<PlatformConfigGroup>(
  PLATFORM_CONFIG_GROUPS.some((item) => item.value === requestedGroup) ? (requestedGroup as PlatformConfigGroup) : 'notify'
);

const domainNames: Record<string, string> = {
  ocr: 'OCR 识别',
  sms: '短信',
  pay: '微信支付',
  mp: '公众号/第三方平台',
  erp: 'ERP 网关',
  storage: '文件存储'
};

const integrationRows = computed(() =>
  Object.entries(integrations.value).map(([key, value]: [string, any]) => ({
    domain: domainNames[key] || key,
    provider: value.provider,
    available: value.available,
    impl: value.impl
  }))
);

const filteredConfigs = computed(() => configs.value.filter((item) => configGroup(item.configKey) === activeConfigGroup.value));

function configCount(group: PlatformConfigGroup): number {
  return configs.value.filter((item) => configGroup(item.configKey) === group).length;
}

async function load() {
  loading.value = true;
  try {
    const { data } = await getPlatformConfig();
    configs.value = data.configs;
    integrations.value = data.integrations;
  } finally {
    loading.value = false;
  }
}

function openEdit(row: any) {
  current.value = row;
  editValue.value = row.configValue;
  dialog.value = true;
}

async function save() {
  saving.value = true;
  try {
    await savePlatformConfig(current.value.configKey, editValue.value);
    ElMessage.success('已保存');
    dialog.value = false;
    load();
  } finally {
    saving.value = false;
  }
}

async function resetDemo() {
  await ElMessageBox.confirm(
    '将清空并重建 990424 的销售、溯源、领取、退货、佣金、商城和通知演示数据；真实凭证与 admin_demo 密码保留。若存在真实资金流水，系统会中止重置。是否继续？',
    '重置演示数据',
    { type: 'warning', confirmButtonText: '确认重置', cancelButtonText: '取消' }
  );
  resetting.value = true;
  try {
    await resetDemoData();
    ElMessage.success('990424 演示数据已重置');
    await load();
  } finally {
    resetting.value = false;
  }
}

onMounted(load);
</script>

<style scoped>
.config-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
.config-tip {
  margin-bottom: 12px;
}
.config-group-tabs {
  margin-bottom: 12px;
}
.config-name {
  color: #303133;
  font-weight: 600;
}
.config-key {
  margin-top: 3px;
  color: #909399;
  font-size: 12px;
  word-break: break-all;
}
</style>
