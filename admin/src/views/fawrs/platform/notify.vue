<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>
        <div class="card-head">
          <span>通知管理</span>
        </div>
      </template>
      <el-tabs v-model="tab">
        <el-tab-pane label="发送记录" name="logs">
          <el-form inline>
            <el-form-item label="租户">
              <el-input v-model="query.tenantId" placeholder="租户编号" clearable style="width: 120px" @change="loadLogs" />
            </el-form-item>
            <el-form-item label="场景">
              <el-select v-model="query.scene" clearable placeholder="全部" style="width: 130px" @change="loadLogs">
                <el-option label="余额不足" value="low_balance" />
                <el-option label="充值成功" value="recharge_success" />
                <el-option label="欠费提醒" value="arrears" />
              </el-select>
            </el-form-item>
            <el-form-item label="通道">
              <el-select v-model="query.channel" clearable placeholder="全部" style="width: 150px" @change="loadLogs">
                <el-option label="公众号模板消息" value="wechat_mp" />
                <el-option label="阿里云短信" value="aliyun_sms" />
              </el-select>
            </el-form-item>
            <el-form-item label="状态">
              <el-select v-model="query.status" clearable placeholder="全部" style="width: 100px" @change="loadLogs">
                <el-option label="成功" value="0" />
                <el-option label="失败" value="1" />
              </el-select>
            </el-form-item>
            <el-form-item>
              <el-button icon="Refresh" circle @click="loadLogs" />
            </el-form-item>
          </el-form>
          <el-table v-loading="loading" :data="rows" stripe size="small">
            <el-table-column prop="createTime" label="时间" width="160" />
            <el-table-column prop="tenantId" label="租户" width="80" />
            <el-table-column label="场景" width="100">
              <template #default="{ row }">{{ sceneName(row.scene) }}</template>
            </el-table-column>
            <el-table-column label="通道" width="130">
              <template #default="{ row }">
                <el-tag size="small" :type="row.channel === 'wechat_mp' ? 'success' : 'warning'">
                  {{ row.channel === 'wechat_mp' ? '公众号' : '短信' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="target" label="触达对象" width="150" show-overflow-tooltip />
            <el-table-column label="状态" width="70">
              <template #default="{ row }">
                <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">{{ row.status === '0' ? '成功' : '失败' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="error" label="失败原因" min-width="160" show-overflow-tooltip />
            <el-table-column prop="retryCount" label="重发" width="60" />
            <el-table-column label="操作" width="90" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" :loading="row._resending" @click="doResend(row)">重发</el-button>
              </template>
            </el-table-column>
          </el-table>
          <pagination v-model:page="query.pageNum" v-model:limit="query.pageSize" :total="total" @pagination="loadLogs" />
        </el-tab-pane>

        <el-tab-pane label="接收人配置" name="receiver">
          <el-alert type="info" :closable="false" style="margin-bottom: 16px"
            title="接收人为通知触达对象：公众号 openid / 短信手机号；未配置时回退租户联系人手机号；两者皆无则发送失败留痕，可补配后重发" />
          <el-form label-width="120px" style="max-width: 560px">
            <el-form-item label="企业租户" required>
              <el-select v-model="receiverTenantId" filterable placeholder="选择租户" style="width: 320px" @change="loadReceiver">
                <el-option v-for="t in tenantOptions" :key="t.tenantId" :label="`${t.companyName}（${t.tenantId}）`" :value="t.tenantId" />
              </el-select>
            </el-form-item>
            <el-form-item label="公众号 openid">
              <el-input v-model="receiverForm.notifyOpenid" placeholder="oXXXX...（平台服务号下用户的 openid；掩码保持不变）" style="width: 360px" />
            </el-form-item>
            <el-form-item label="短信手机号">
              <el-input v-model="receiverForm.notifyPhone" placeholder="13800000000" style="width: 320px" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :disabled="!receiverTenantId" :loading="saving" @click="saveReceiver">保存配置</el-button>
            </el-form-item>
          </el-form>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { getPlatformNotifyPage, platformResendNotify, getPlatformReceiver, savePlatformReceiver } from '@/api/fawrs/notify';
import { getPlatformTenantList } from '@/api/fawrs/platform';

const tab = ref('logs');
const loading = ref(false);
const rows = ref<any[]>([]);
const total = ref(0);
const query = reactive<any>({ pageNum: 1, pageSize: 10, tenantId: '', scene: '', channel: '', status: '' });

const tenantOptions = ref<any[]>([]);
const receiverTenantId = ref('');
const receiverForm = reactive<any>({ notifyOpenid: '', notifyPhone: '' });
const saving = ref(false);

const sceneName = (scene: string) =>
  ({ low_balance: '余额不足', recharge_success: '充值成功', arrears: '欠费提醒' } as any)[scene] || scene;

async function loadLogs() {
  loading.value = true;
  try {
    const res: any = await getPlatformNotifyPage(query);
    rows.value = res.rows || [];
    total.value = res.total || 0;
  } finally {
    loading.value = false;
  }
}

async function doResend(row: any) {
  row._resending = true;
  try {
    await platformResendNotify(row.id);
    ElMessage.success('重发完成');
    await loadLogs();
  } finally {
    row._resending = false;
  }
}

async function loadReceiver() {
  receiverForm.notifyOpenid = '';
  receiverForm.notifyPhone = '';
  if (!receiverTenantId.value) return;
  const res: any = await getPlatformReceiver(receiverTenantId.value);
  if (res.data) {
    receiverForm.notifyOpenid = res.data.notifyOpenid || '';
    receiverForm.notifyPhone = res.data.notifyPhone || '';
  }
}

async function saveReceiver() {
  saving.value = true;
  try {
    await savePlatformReceiver(receiverTenantId.value, { ...receiverForm });
    ElMessage.success('接收人已保存');
  } finally {
    saving.value = false;
  }
}

onMounted(async () => {
  await loadLogs();
  const res: any = await getPlatformTenantList();
  tenantOptions.value = (res.data || []).filter((t: any) => t.tenantId !== '000000');
});
</script>

<style scoped>
.card-head { display: flex; justify-content: space-between; align-items: center; }
</style>
