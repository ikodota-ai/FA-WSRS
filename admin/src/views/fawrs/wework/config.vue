<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>
        <div class="card-header">
          <span>企微凭证（活码领奖链路）</span>
          <el-tag v-if="form.contactReady && form.redpackReady" type="success">客户联系与红包链路就绪</el-tag>
          <el-tag v-else-if="form.contactReady" type="success">客户联系就绪，红包待配置</el-tag>
          <el-tag v-else-if="form.provider === 'wework'" type="warning">企微材料未配置完整</el-tag>
          <el-tag v-else type="info">Mock 模拟通道</el-tag>
        </div>
      </template>

      <el-alert type="info" :closable="false" class="mb-4">
        <template #title>
          平台「配置中心」的支付、短信、OCR、OSS 不用于本活动。本页配置属于当前企业：红包资金、商户号、APIv2 密钥、支付应用、证书以及客户联系均由当前企业承担和维护。
          所有密钥与证书均加密保存，输入框留空表示保持原值；切换企业微信后，材料不完整不会自动改用 Mock 发钱。
        </template>
      </el-alert>
      <template v-if="form.provider === 'wework'">
        <el-alert :type="form.contactReady ? 'success' : 'warning'" :closable="false" class="mb-4"
          :title="`客户联系：${form.contactReady ? '就绪' : '未就绪'}${missingContactText ? `；缺失：${missingContactText}` : ''}`" />
        <el-alert :type="form.redpackReady ? 'success' : 'warning'" :closable="false" class="mb-4"
          :title="`红包发放：${form.redpackReady ? '就绪' : '未就绪'}${missingText ? `；缺失：${missingText}` : ''}`" />
      </template>

      <el-form ref="formRef" :model="form" :rules="rules" label-width="180px" style="max-width: 780px">
        <el-form-item label="发放通道" prop="provider">
          <el-radio-group v-model="form.provider">
            <el-radio value="mock">Mock 模拟（开发/演示）</el-radio>
            <el-radio value="wework">企业微信红包</el-radio>
          </el-radio-group>
        </el-form-item>

        <template v-if="form.provider === 'wework'">
          <el-divider content-position="left">企业微信基础应用</el-divider>
          <el-form-item label="企业微信 corpid" prop="corpId">
            <el-input v-model="form.corpId" placeholder="企业微信管理后台-我的企业-企业ID" />
          </el-form-item>
          <el-form-item label="应用 secret" prop="corpSecret">
            <el-input v-model="form.corpSecret" type="password" show-password
              :placeholder="form.hasCorpSecret ? '已配置（留空保持不变）' : '企业微信应用 Secret'" />
          </el-form-item>
          <el-form-item label="自建应用 agentid" prop="agentId">
            <el-input v-model="form.agentId" placeholder="用于 OAuth 与欢迎语的自建应用 AgentId" />
          </el-form-item>
          <el-form-item label="回调 Token" prop="callbackToken">
            <el-input v-model="form.callbackToken" placeholder="「联系我」回调配置 Token" />
          </el-form-item>
          <el-form-item label="回调 EncodingAESKey" prop="callbackAesKey">
            <el-input v-model="form.callbackAesKey" type="password" show-password
              :placeholder="form.hasCallbackAesKey ? '已配置（留空保持不变）' : '回调 EncodingAESKey（43 位）'" />
          </el-form-item>

          <el-divider content-position="left">客户联系与加微意图</el-divider>
          <el-form-item label="接待成员 userid">
            <el-input v-model="form.contactUserids" placeholder="多个成员用英文逗号分隔；临时「联系我」将使用这些成员" />
          </el-form-item>
          <el-form-item label="「联系我」config_id">
            <el-input v-model="form.contactConfigId" placeholder="固定联系我配置可选；按码创建临时渠道时由 API 生成" />
          </el-form-item>
          <el-form-item label="固定联系我二维码 URL">
            <el-input v-model="form.contactQrUrl" placeholder="无法使用临时联系我 API 时的兜底展示，不视为已加微凭证" />
          </el-form-item>

          <el-divider content-position="left">企业红包与商户证书</el-divider>
          <el-form-item label="企业支付商户号" prop="mchId">
            <el-input v-model="form.mchId" placeholder="企业微信绑定的微信支付商户号" />
          </el-form-item>
          <el-form-item label="支付应用 agentid">
            <el-input v-model="form.payAgentId" placeholder="企业微信支付应用 AgentId" />
          </el-form-item>
          <el-form-item label="支付应用 secret">
            <el-input v-model="form.paySecret" type="password" show-password
              :placeholder="form.hasPaySecret ? '已配置（留空保持不变）' : '企业微信支付应用 Secret'" />
          </el-form-item>
          <el-form-item label="微信支付 APIv2 密钥">
            <el-input v-model="form.apiV2Key" type="password" show-password
              :placeholder="form.hasApiV2Key ? '已配置（留空保持不变）' : '企业红包 APIv2 密钥'" />
          </el-form-item>
          <el-form-item label="APIv3 密钥（可选）">
            <el-input v-model="form.apiV3Key" type="password" show-password
              :placeholder="form.hasApiV3Key ? '已配置（留空保持不变）' : '商家转账等后续通道使用'" />
          </el-form-item>
          <el-form-item label="PKCS12 商户证书">
            <el-upload :auto-upload="false" :show-file-list="false" :on-change="handleCertChange" accept=".p12,.pfx">
              <el-button icon="Upload">选择 .p12 / .pfx 证书</el-button>
            </el-upload>
            <div class="cert-status">
              {{ form.hasPayCert ? '已配置证书；重新上传会替换原证书。' : '尚未配置证书。' }}
              <span v-if="certFile">已选择：{{ certFile.name }}</span>
            </div>
          </el-form-item>
          <el-form-item label="证书密码">
            <el-input v-model="form.payCertPassword" type="password" show-password
              :placeholder="form.hasPayCertPassword ? '已配置（留空保持不变）；替换证书时需重新输入' : '商户证书密码，通常为商户号'" />
          </el-form-item>
          <el-form-item>
            <el-button type="warning" plain :loading="certUploading" :disabled="!certFile || !form.payCertPassword"
              @click="handleUploadCert">校验并上传证书</el-button>
          </el-form-item>
        </template>

        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="handleSave">保存配置</el-button>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, UploadFile } from 'element-plus';
import { getWeworkConfig, saveWeworkConfig, uploadWeworkPayCert } from '@/api/fawrs/weworkConfig';

const formRef = ref();
const saving = ref(false);
const certUploading = ref(false);
const certFile = ref<File>();
const missingRedpackFields = ref<string[]>([]);
const fieldLabels: Record<string, string> = {
  provider: '切换为企业微信通道',
  corpId: 'corpid',
  corpSecret: '应用 secret',
  payAgentId: '支付应用 agentid',
  paySecret: '支付应用 secret',
  mchId: '商户号',
  apiV2Key: 'APIv2 密钥',
  payCert: 'PKCS12 证书',
  payCertPassword: '证书密码',
  agentId: '自建应用 agentid',
  callbackToken: '回调 Token',
  callbackAesKey: '回调 EncodingAESKey',
  contactUserids: '接待成员 userid'
};
const form = reactive({
  provider: 'mock',
  corpId: '',
  corpSecret: '',
  mchId: '',
  apiV3Key: '',
  apiV2Key: '',
  contactConfigId: '',
  contactQrUrl: '',
  contactUserids: '',
  agentId: '',
  payAgentId: '',
  paySecret: '',
  callbackToken: '',
  callbackAesKey: '',
  payCertPassword: '',
  remark: '',
  hasCorpSecret: false,
  hasApiV3Key: false,
  hasApiV2Key: false,
  hasPaySecret: false,
  hasPayCert: false,
  hasPayCertPassword: false,
  hasCallbackAesKey: false,
  ready: false,
  msgReady: false,
  contactReady: false,
  redpackReady: false
});

const rules = {
  corpId: [{ required: true, message: '企业微信 corpid 不能为空', trigger: 'blur' }],
  mchId: [{ required: true, message: '企业支付商户号不能为空', trigger: 'blur' }]
};

const missingText = computed(() => missingRedpackFields.value.map((field) => fieldLabels[field] || field).join('、'));
const missingContactText = computed(() => {
  const missing: string[] = [];
  if (!form.corpId) missing.push('corpId');
  if (!form.hasCorpSecret) missing.push('corpSecret');
  if (!form.agentId) missing.push('agentId');
  if (!form.callbackToken) missing.push('callbackToken');
  if (!form.hasCallbackAesKey) missing.push('callbackAesKey');
  if (!form.contactUserids) missing.push('contactUserids');
  return missing.map((field) => fieldLabels[field] || field).join('、');
});

async function load() {
  const res = await getWeworkConfig();
  const data = res.data || {};
  Object.assign(form, {
    provider: data.provider || 'mock',
    corpId: data.corpId || '',
    mchId: data.mchId || '',
    contactConfigId: data.contactConfigId || '',
    contactQrUrl: data.contactQrUrl || '',
    contactUserids: data.contactUserids || '',
    remark: data.remark || '',
    agentId: data.agentId || '',
    payAgentId: data.payAgentId || '',
    callbackToken: data.callbackToken || '',
    hasCorpSecret: !!data.hasCorpSecret,
    hasApiV3Key: !!data.hasApiV3Key,
    hasApiV2Key: !!data.hasApiV2Key,
    hasPaySecret: !!data.hasPaySecret,
    hasPayCert: !!data.hasPayCert,
    hasPayCertPassword: !!data.hasPayCertPassword,
    hasCallbackAesKey: !!data.hasCallbackAesKey,
    ready: !!data.ready,
    msgReady: !!data.msgReady,
    contactReady: !!data.contactReady,
    redpackReady: !!data.redpackReady
  });
  missingRedpackFields.value = data.missingRedpackFields || [];
  form.corpSecret = '';
  form.apiV3Key = '';
  form.apiV2Key = '';
  form.paySecret = '';
  form.callbackAesKey = '';
  form.payCertPassword = '';
  certFile.value = undefined;
}

async function handleSave() {
  await formRef.value.validate();
  saving.value = true;
  try {
    await saveWeworkConfig({
      provider: form.provider,
      corpId: form.corpId,
      corpSecret: form.corpSecret || undefined,
      mchId: form.mchId,
      apiV3Key: form.apiV3Key || undefined,
      apiV2Key: form.apiV2Key || undefined,
      contactConfigId: form.contactConfigId,
      contactQrUrl: form.contactQrUrl,
      contactUserids: form.contactUserids,
      agentId: form.agentId,
      payAgentId: form.payAgentId,
      paySecret: form.paySecret || undefined,
      callbackToken: form.callbackToken,
      callbackAesKey: form.callbackAesKey || undefined,
      payCertPassword: form.payCertPassword || undefined,
      remark: form.remark
    });
    ElMessage.success('保存成功');
    await load();
  } finally {
    saving.value = false;
  }
}

function handleCertChange(file: UploadFile) {
  certFile.value = file.raw;
}

async function handleUploadCert() {
  if (!certFile.value || !form.payCertPassword) return;
  certUploading.value = true;
  try {
    await uploadWeworkPayCert(certFile.value, form.payCertPassword);
    ElMessage.success('证书校验通过并已加密保存');
    await load();
  } finally {
    certUploading.value = false;
  }
}

onMounted(load);
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  gap: 12px;
  font-weight: 600;
}

.cert-status {
  margin-top: 6px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.cert-status span {
  margin-left: 8px;
  color: var(--el-color-primary);
}
</style>
