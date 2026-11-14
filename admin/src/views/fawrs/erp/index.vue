<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>
        <div class="card-head">
          <span>ERP 对接</span>
          <el-button icon="Download" @click="downloadDoc">下载接口文档</el-button>
        </div>
      </template>
      <el-steps :active="stepActive" align-center finish-status="success" class="steps">
        <el-step title="① 配置" description="填写适配器与凭证" />
        <el-step title="② 测试" description="商品查询联调通过" />
        <el-step title="③ 启用" description="保存并开启对接" />
      </el-steps>
      <el-form :model="form" label-width="130px" style="max-width: 640px" v-loading="loading">
        <el-form-item label="适配器类型">
          <el-radio-group v-model="form.erpType">
            <el-radio-button value="http">通用 HTTP JSON</el-radio-button>
            <el-radio-button value="gjp">管家婆</el-radio-button>
            <el-radio-button value="yonyou">用友</el-radio-button>
            <el-radio-button value="kingdee">金蝶</el-radio-button>
            <el-radio-button value="demo">Demo 演示厂商</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <template v-if="form.erpType !== 'demo'">
          <el-form-item label="ERP 服务地址" required>
            <el-input v-model="form.baseUrl" :placeholder="form.erpType === 'gjp' ? '管家婆开放接口服务地址，如：http://gjp.example.com' : '如：http://erp.example.com 或 http://127.0.0.1:8090'" />
          </el-form-item>
          <el-form-item label="AppKey" required>
            <el-input v-model="form.appKey" placeholder="ERP 厂商分配" />
          </el-form-item>
          <el-form-item label="AppSecret">
            <el-input v-model="form.appSecret" type="password" show-password
              :placeholder="form.appSecretSet ? '已设置（留空保持不变）' : 'ERP 厂商分配'" />
          </el-form-item>
        </template>
        <el-form-item v-else label="说明">
          <el-alert type="info" :closable="false" title="Demo 演示厂商为系统内置进程内实现，无需凭证，用于流程演练" />
        </el-form-item>
        <el-form-item label="启用状态">
          <el-switch v-model="form.status" active-value="0" inactive-value="1" active-text="启用" inactive-text="停用" />
          <span class="tip">启用后销售单/退货单自动推送，OCR 未知条码优先 ERP 建档</span>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" placeholder="如：管家婆云 ERP 对接（张工 138…）" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="save">保存配置</el-button>
          <span v-if="form.lastTestTime" class="tip">最近测试：{{ form.lastTestTime }}</span>
        </el-form-item>
      </el-form>
      <el-divider content-position="left">② 测试商品查询</el-divider>
      <div class="test-row">
        <el-input v-model="testBarcode" placeholder="输入测试条码，如 ERP000000001" style="width: 280px" />
        <el-button type="primary" plain :loading="testing" @click="doTest">测试查询</el-button>
        <el-tag v-if="testResult" :type="testResult.found ? 'success' : 'warning'">
          {{ testResult.found ? '命中：' + testResult.product.productCode + ' ' + testResult.product.productName : 'ERP 未查到该条码' }}
        </el-tag>
      </div>
    </el-card>

    <el-card shadow="hover" class="mt8">
      <template #header>
        <div class="card-head">
          <span>同步日志</span>
          <div>
            <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="loadLogs">
              <el-option label="待推送" value="pending" />
              <el-option label="成功" value="success" />
              <el-option label="失败" value="error" />
            </el-select>
            <el-select v-model="query.docType" placeholder="全部类型" clearable style="width: 130px; margin-left: 8px" @change="loadLogs">
              <el-option label="销售单" value="sale" />
              <el-option label="退货单" value="return" />
            </el-select>
            <el-button icon="Refresh" style="margin-left: 8px" @click="loadLogs" />
          </div>
        </div>
      </template>
      <el-table v-loading="logsLoading" :data="logRows" stripe size="small">
        <el-table-column prop="createTime" label="时间" width="160" />
        <el-table-column label="类型" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="row.docType === 'sale' ? 'primary' : 'warning'">{{ row.docType === 'sale' ? '销售单' : '退货单' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="docNo" label="单号" min-width="170" show-overflow-tooltip />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'success' ? 'success' : row.status === 'error' ? 'danger' : 'info'">
              {{ row.status === 'success' ? '成功' : row.status === 'error' ? '失败' : '待推送' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="retryCount" label="重试" width="60" />
        <el-table-column prop="erpDocNo" label="ERP 单号" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.erpDocNo || '-' }}</template>
        </el-table-column>
        <el-table-column prop="errorMsg" label="失败原因" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.errorMsg || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status !== 'success'" link type="primary" size="small" @click="rePush(row)">重推</el-button>
          </template>
        </el-table-column>
      </el-table>
      <pagination v-model:page="query.pageNum" v-model:limit="query.pageSize" :total="logTotal" @pagination="loadLogs" />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { getErpConfig, saveErpConfig, testErpQuery, getErpSyncPage, rePushErpSync, downloadErpDoc } from '@/api/fawrs/erp';

const loading = ref(false);
const saving = ref(false);
const testing = ref(false);
const logsLoading = ref(false);
const form = reactive({ erpType: 'http', baseUrl: '', appKey: '', appSecret: '', appSecretSet: false, status: '1', remark: '', lastTestTime: '' });
const testBarcode = ref('ERP000000001');
const testResult = ref<any>(null);
const logRows = ref<any[]>([]);
const logTotal = ref(0);
const query = reactive({ pageNum: 1, pageSize: 10, status: '', docType: '' });
const stepActive = ref(1);

const loadConfig = async () => {
  loading.value = true;
  try {
    const { data } = await getErpConfig();
    Object.assign(form, data, { appSecret: '' });
    stepActive.value = data.status === '0' ? 3 : data.lastTestTime ? 2 : 1;
  } finally {
    loading.value = false;
  }
};

const save = async () => {
  saving.value = true;
  try {
    await saveErpConfig({ erpType: form.erpType, baseUrl: form.baseUrl, appKey: form.appKey, appSecret: form.appSecret, status: form.status, remark: form.remark });
    ElMessage.success('配置已保存');
    await loadConfig();
  } finally {
    saving.value = false;
  }
};

const doTest = async () => {
  testing.value = true;
  testResult.value = null;
  try {
    const { data } = await testErpQuery(testBarcode.value.trim());
    testResult.value = data;
    if (data.found) {
      ElMessage.success('ERP 联调通过');
      stepActive.value = 2;
    }
  } finally {
    testing.value = false;
  }
};

const loadLogs = async () => {
  logsLoading.value = true;
  try {
    const resp = await getErpSyncPage(query);
    logRows.value = resp.rows;
    logTotal.value = resp.total;
  } finally {
    logsLoading.value = false;
  }
};

const rePush = async (row: any) => {
  await rePushErpSync(row.id);
  ElMessage.success('已触发重推，稍后刷新查看结果');
  setTimeout(loadLogs, 1500);
};

const downloadDoc = async () => {
  const resp = await downloadErpDoc();
  const blob = new Blob([resp.data], { type: 'text/markdown;charset=utf-8' });
  const link = document.createElement('a');
  link.href = URL.createObjectURL(blob);
  link.download = 'ERP对接标准接口文档.md';
  link.click();
  URL.revokeObjectURL(link.href);
};

onMounted(() => {
  loadConfig();
  loadLogs();
});
</script>

<style scoped>
.card-head { display: flex; justify-content: space-between; align-items: center; }
.steps { margin-bottom: 24px; }
.tip { margin-left: 12px; color: #909399; font-size: 12px; }
.test-row { display: flex; gap: 12px; align-items: center; }
.mt8 { margin-top: 12px; }
</style>
