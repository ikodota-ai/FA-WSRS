<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>
        <div class="card-header">
          <span>企微凭证（活码领奖链路）</span>
          <el-tag v-if="form.ready && form.msgReady" type="success">消息+红包链路就绪</el-tag>
          <el-tag v-else-if="form.msgReady" type="success">消息链路就绪（红包 Mock）</el-tag>
          <el-tag v-else type="info">Mock 模拟通道</el-tag>
        </div>
      </template>
      <el-alert type="info" :closable="false" style="margin-bottom: 16px">
        <template #title>
          凭证为企业自己的微信生态（企业微信 + 企业支付商户号），用于活码领奖：加企微回调、欢迎语推送、红包发放。
          密钥 AES 加密存储，留空表示保持不变；发放通道留 mock 时全程模拟发放，不产生真实资金。
        </template>
      </el-alert>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="170px" style="max-width: 720px">
        <el-form-item label="发放通道" prop="provider">
          <el-radio-group v-model="form.provider">
            <el-radio value="mock">Mock 模拟（开发/演示）</el-radio>
            <el-radio value="wework">企业微信红包</el-radio>
          </el-radio-group>
        </el-form-item>
        <template v-if="form.provider === 'wework'">
          <el-form-item label="企业微信 corpid" prop="corpId">
            <el-input v-model="form.corpId" placeholder="企业微信管理后台-我的企业-企业ID" />
          </el-form-item>
          <el-form-item label="应用 secret" prop="corpSecret">
            <el-input v-model="form.corpSecret" type="password" show-password
              :placeholder="form.hasCorpSecret ? '已配置（留空保持不变）' : '企业微信应用 Secret'" />
          </el-form-item>
          <el-form-item label="企业支付商户号" prop="mchId">
            <el-input v-model="form.mchId" placeholder="企业微信绑定的微信支付商户号" />
          </el-form-item>
          <el-form-item label="APIv3 密钥" prop="apiV3Key">
            <el-input v-model="form.apiV3Key" type="password" show-password
              :placeholder="form.hasApiV3Key ? '已配置（留空保持不变）' : '微信支付商户平台 APIv3 密钥'" />
          </el-form-item>
          <el-form-item label="自建应用 agentid" prop="agentId">
            <el-input v-model="form.agentId" placeholder="企业微信自建应用 AgentId（OAuth 换 external_userid 用）" />
          </el-form-item>
          <el-form-item label="「联系我」config_id">
            <el-input v-model="form.contactConfigId" placeholder="客户联系「联系我」活码 config_id（回调绑定用）" />
          </el-form-item>
          <el-form-item label="「联系我」二维码 URL">
            <el-input v-model="form.contactQrUrl" placeholder="领奖落地页展示的加我企微二维码图片地址" />
          </el-form-item>
          <el-form-item label="回调 Token" prop="callbackToken">
            <el-input v-model="form.callbackToken" placeholder="「联系我」回调配置 Token（自填，验签用）" />
          </el-form-item>
          <el-form-item label="回调 EncodingAESKey" prop="callbackAesKey">
            <el-input v-model="form.callbackAesKey" type="password" show-password
              :placeholder="form.hasCallbackAesKey ? '已配置（留空保持不变）' : '「联系我」回调 EncodingAESKey（43 位）'" />
          </el-form-item>
        </template>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="handleSave">保存</el-button>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { getWeworkConfig, saveWeworkConfig } from '@/api/fawrs/weworkConfig';

const formRef = ref();
const saving = ref(false);
const form = reactive({
  provider: 'mock',
  corpId: '',
  corpSecret: '',
  mchId: '',
  apiV3Key: '',
  contactConfigId: '',
  contactQrUrl: '',
  agentId: '',
  callbackToken: '',
  callbackAesKey: '',
  remark: '',
  hasCorpSecret: false,
  hasApiV3Key: false,
  hasCallbackAesKey: false,
  ready: false,
  msgReady: false
});

const rules = {
  corpId: [{ required: true, message: '企业微信 corpid 不能为空', trigger: 'blur' }],
  mchId: [{ required: true, message: '企业支付商户号不能为空', trigger: 'blur' }]
};

async function load() {
  const res = await getWeworkConfig();
  const data = res.data || {};
  form.provider = data.provider || 'mock';
  form.corpId = data.corpId || '';
  form.mchId = data.mchId || '';
  form.contactConfigId = data.contactConfigId || '';
  form.contactQrUrl = data.contactQrUrl || '';
  form.remark = data.remark || '';
  form.agentId = data.agentId || '';
  form.callbackToken = data.callbackToken || '';
  form.hasCorpSecret = !!data.hasCorpSecret;
  form.hasApiV3Key = !!data.hasApiV3Key;
  form.hasCallbackAesKey = !!data.hasCallbackAesKey;
  form.ready = !!data.ready;
  form.msgReady = !!data.msgReady;
  form.corpSecret = '';
  form.apiV3Key = '';
  form.callbackAesKey = '';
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
      contactConfigId: form.contactConfigId,
      contactQrUrl: form.contactQrUrl,
      agentId: form.agentId,
      callbackToken: form.callbackToken,
      callbackAesKey: form.callbackAesKey || undefined,
      remark: form.remark
    });
    ElMessage.success('保存成功');
    await load();
  } finally {
    saving.value = false;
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
</style>
