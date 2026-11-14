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
      <template #header>平台配置（计费默认值 / 阈值可调范围）</template>
      <el-table v-loading="loading" :data="configs" stripe size="small">
        <el-table-column prop="configKey" label="配置键" min-width="220" />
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
import { ElMessage } from 'element-plus';
import { getPlatformConfig, savePlatformConfig } from '@/api/fawrs/platform';

const configs = ref<any[]>([]);
const integrations = ref<Record<string, any>>({});
const loading = ref(false);
const dialog = ref(false);
const saving = ref(false);
const current = ref<any>(null);
const editValue = ref('');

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

onMounted(load);
</script>
