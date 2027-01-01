<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>
        <div class="card-header">
          <span>企微凭证（活码领奖链路）</span>
          <el-tag v-if="form.msgReady && form.redpackReady" type="success">基础通信与红包配置已保存</el-tag>
          <el-tag v-else-if="form.msgReady" type="success">基础通信已保存，红包待配置</el-tag>
          <el-tag v-else-if="form.provider !== 'mock'" type="warning">企微或转账材料未配置完整</el-tag>
          <el-tag v-else type="info">Mock 模拟通道</el-tag>
        </div>
      </template>

      <el-alert type="info" :closable="false" class="mb-4">
        <template #title>
          平台「配置中心」的支付、短信、OCR、OSS 不用于本活动。本页配置属于当前企业：红包/转账资金、商户号、API
          密钥、支付证书以及客户联系均由当前企业承担和维护。 所有密钥与证书均加密保存，输入框留空表示保持原值；切换真实通道后，材料不完整不会自动改用
          Mock 发钱。
        </template>
      </el-alert>
      <el-tabs v-model="activeTab" class="config-tabs">
        <el-tab-pane label="企业微信基础应用" name="basic">
          <el-alert
            :type="form.msgReady ? 'success' : 'info'"
            :closable="false"
            class="mb-4"
            :title="
              form.msgReady
                ? '基础连接材料已保存，可进行连接检测。'
                : '先填写 corpid、应用 secret、agentid 与回调参数；本页可独立保存，不要求先完成商户配置。'
            "
          />
          <el-form :model="form" label-width="180px" style="max-width: 820px">
            <el-form-item label="企业微信 corpid">
              <el-input v-model="form.corpId" placeholder="企业微信管理后台-我的企业-企业ID" />
            </el-form-item>
            <el-form-item label="应用 secret">
              <el-input
                v-model="form.corpSecret"
                type="password"
                show-password
                :placeholder="form.hasCorpSecret ? '已配置（留空保持不变）' : '企业微信应用 Secret'"
              />
            </el-form-item>
            <el-form-item label="微信开放平台 AppID">
              <el-input v-model="form.openPlatformAppid" placeholder="可选；保存顾客 unionid 所属开放平台应用 AppID" maxlength="64" />
              <span class="form-tip">须与员工上报小程序、商城小程序绑定在同一微信开放平台账号；仅用于身份关联，不是支付 AppID。</span>
            </el-form-item>
            <el-form-item label="自建应用 agentid">
              <el-input v-model="form.agentId" placeholder="用于 OAuth 与欢迎语的自建应用 AgentId" />
            </el-form-item>
            <el-form-item label="回调 Token">
              <el-input v-model="form.callbackToken" placeholder="接收消息服务器配置中的 Token" />
            </el-form-item>
            <el-form-item label="回调 EncodingAESKey">
              <el-input
                v-model="form.callbackAesKey"
                type="password"
                show-password
                :placeholder="form.hasCallbackAesKey ? '已配置（留空保持不变）' : '回调 EncodingAESKey（43 位）'"
              />
            </el-form-item>
            <el-form-item label="备注">
              <el-input v-model="form.remark" type="textarea" :rows="2" />
            </el-form-item>
            <el-form-item label="基础连接检测">
              <el-button :loading="testingConnection" @click="handleTestConnection">检测已保存的 corpid/secret</el-button>
              <span class="form-tip">只验证 access_token 与 IP 白名单，不验证客户联系、OpenID 转换、回调或付款权限。</span>
            </el-form-item>
            <el-form-item>
              <el-button
                type="primary"
                :loading="savingSection === 'basic'"
                :disabled="!!savingSection && savingSection !== 'basic'"
                @click="handleSaveSection('basic')"
                >保存基础应用</el-button
              >
            </el-form-item>
          </el-form>
        </el-tab-pane>

        <el-tab-pane label="客户联系与加微意图" name="contact">
          <el-alert
            :type="form.msgReady ? 'success' : 'warning'"
            :closable="false"
            class="mb-4"
            :title="`基础通信：${form.msgReady ? '就绪' : '未就绪'}${missingContactText ? `；缺失：${missingContactText}` : ''}；全局接待池：${contactUseridList.length ? '已配置' : '未配置（仅影响无明确归属员工的场景）'}`"
          />
          <el-form :model="form" label-width="180px" style="max-width: 1180px">
            <el-form-item label="全局接待池">
              <el-select
                v-model="contactUseridList"
                multiple
                filterable
                allow-create
                default-first-option
                placeholder="选择或输入企微成员 userid"
                style="width: 100%"
              >
                <el-option
                  v-for="member in contactMemberOptions"
                  :key="member.userid"
                  :label="formatWeworkMemberLabel(member)"
                  :value="member.userid"
                >
                  <span>{{ formatWeworkMemberLabel(member) }}</span>
                  <span v-if="member.boundSalespersonId" class="member-bound-text">
                    {{ formatWeworkBoundInfo(member) }}
                  </span>
                </el-option>
              </el-select>
              <span class="form-tip">仅用于没有明确领奖归属员工的场景；员工归属活动优先使用店员自己的企微成员。</span>
            </el-form-item>
            <el-form-item label="店员成员映射">
              <WeworkStaffMapping @members-synced="mergeContactMembers" />
            </el-form-item>
            <el-collapse class="legacy-contact">
              <el-collapse-item title="历史/高级固定联系我配置" name="legacy">
                <el-form-item label="「联系我」config_id">
                  <el-input v-model="form.contactConfigId" placeholder="历史固定配置；按码创建临时渠道时由 API 生成" />
                </el-form-item>
                <el-form-item label="固定联系我二维码 URL">
                  <el-input v-model="form.contactQrUrl" placeholder="历史固定码地址，不视为顾客已加微凭证" />
                </el-form-item>
              </el-collapse-item>
            </el-collapse>
            <el-form-item>
              <el-button
                type="primary"
                :loading="savingSection === 'contact'"
                :disabled="!!savingSection && savingSection !== 'contact'"
                @click="handleSaveSection('contact')"
                >保存客户联系配置</el-button
              >
            </el-form-item>
          </el-form>
        </el-tab-pane>

        <el-tab-pane label="企业红包与商户证书" name="payout">
          <el-alert
            v-if="form.provider === 'mock'"
            type="info"
            :closable="false"
            class="mb-4"
            title="当前为 Mock 模拟通道，不会真实出款。切换真实通道后，材料不完整会阻止付款，不会自动降级为 Mock。"
          />
          <el-alert
            v-else
            :type="form.redpackReady ? 'success' : 'warning'"
            :closable="false"
            class="mb-4"
            :title="`红包/转账发放：${form.redpackReady ? '字段已就绪' : '尚未就绪'}${missingText ? `；缺失：${missingText}` : ''}`"
          />
          <el-form :model="form" label-width="180px" style="max-width: 820px">
            <el-form-item label="发放通道">
              <el-radio-group v-model="form.provider">
                <el-radio value="mock">Mock 模拟（开发/演示）</el-radio>
                <el-radio value="wework">旧版企业微信红包</el-radio>
                <el-radio value="wx_transfer">新版微信商家转账</el-radio>
              </el-radio-group>
              <span class="form-tip">未填完的商户材料可先保存为草稿；字段完整不代表微信侧权限、证书或余额已验证。</span>
            </el-form-item>
            <el-form-item label="微信支付商户号">
              <el-input v-model="form.mchId" placeholder="企业微信绑定或商家转账使用的微信支付商户号" />
            </el-form-item>

            <template v-if="form.provider === 'wework'">
              <el-divider content-position="left">旧版企业微信红包</el-divider>
              <el-form-item label="支付应用 agentid">
                <el-input v-model="form.payAgentId" placeholder="企业微信支付应用 AgentId" />
              </el-form-item>
              <el-form-item label="支付应用 secret">
                <el-input
                  v-model="form.paySecret"
                  type="password"
                  show-password
                  :placeholder="form.hasPaySecret ? '已配置（留空保持不变）' : '企业微信支付应用 Secret'"
                />
              </el-form-item>
              <el-form-item label="微信支付 APIv2 密钥">
                <el-input
                  v-model="form.apiV2Key"
                  type="password"
                  show-password
                  :placeholder="form.hasApiV2Key ? '已配置（留空保持不变）' : '企业红包 APIv2 密钥'"
                />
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
                <el-input
                  v-model="form.payCertPassword"
                  type="password"
                  show-password
                  :placeholder="form.hasPayCertPassword ? '已配置（留空保持不变）；替换证书时需重新输入' : '商户证书密码，通常为商户号'"
                />
              </el-form-item>
              <el-form-item>
                <el-button type="warning" plain :loading="certUploading" :disabled="!certFile || !form.payCertPassword" @click="handleUploadCert"
                  >校验并上传证书</el-button
                >
              </el-form-item>
            </template>

            <template v-if="form.provider === 'wx_transfer'">
              <el-divider content-position="left">新版商家转账（APIv3）</el-divider>
              <el-form-item label="转账模式">
                <el-radio-group v-model="form.transferMode">
                  <el-radio value="confirm">逐笔确认收款</el-radio>
                  <el-radio value="auto">首次授权后免确认</el-radio>
                </el-radio-group>
                <div class="form-tip">免确认模式仍需顾客首次完成授权；处理中或未知账单只能查原单，不能换单重发。</div>
              </el-form-item>
              <el-form-item label="收款 AppID">
                <el-input v-model="form.transferAppid" placeholder="openid 所属小程序/公众号 AppID，需与企微 identity 转换结果匹配" />
              </el-form-item>
              <el-form-item label="转账场景 ID">
                <el-input v-model="form.transferSceneId" placeholder="微信商户平台申请的转账场景 ID" />
              </el-form-item>
              <el-form-item label="场景报备 JSON">
                <el-input
                  v-model="form.transferSceneReport"
                  type="textarea"
                  :rows="3"
                  placeholder='可选：[{"info_type":"活动名称","info_content":"扫码领奖"}]'
                />
              </el-form-item>
              <el-form-item label="APIv3 密钥">
                <el-input
                  v-model="form.apiV3Key"
                  type="password"
                  show-password
                  :placeholder="form.hasApiV3Key ? '已配置（留空保持不变）' : '微信支付 APIv3 密钥'"
                />
              </el-form-item>
              <el-form-item label="商户 API 私钥">
                <el-input
                  v-model="form.merchantPrivateKey"
                  type="textarea"
                  :rows="4"
                  :placeholder="form.hasMerchantPrivateKey ? '已配置（留空保持不变）' : '商户 API 证书 apiclient_key.pem 内容'"
                />
              </el-form-item>
              <el-form-item label="商户证书序列号">
                <el-input v-model="form.merchantCertSerial" placeholder="商户 API 证书序列号" />
              </el-form-item>
              <el-form-item label="微信支付公钥 ID">
                <el-input v-model="form.wechatpayPublicKeyId" placeholder="微信支付公钥 ID（或平台证书序列号）" />
              </el-form-item>
              <el-form-item label="微信支付公钥">
                <el-input
                  v-model="form.wechatpayPublicKey"
                  type="textarea"
                  :rows="4"
                  :placeholder="form.hasWechatpayPublicKey ? '已配置（留空保持不变）' : '微信支付公钥 PEM 内容'"
                />
              </el-form-item>
              <el-form-item label="单笔上限（分）">
                <el-input-number v-model="form.transferSingleMaxFen" :min="100" :max="199999" :step="100" />
                <span class="form-tip inline-tip">默认 20000 分；实际额度以微信商户平台为准，单笔达到 200000 分需校验收款人姓名。</span>
              </el-form-item>
              <el-alert
                type="info"
                :closable="false"
                class="mb-4"
                title="回调地址：https://正式域名/fawrs/qrcode/wx-transfer/callback/{租户编号}；请在微信商户平台配置可信域名与回调相关设置。"
              />
            </template>

            <el-form-item>
              <el-button
                type="primary"
                :loading="savingSection === 'payout'"
                :disabled="!!savingSection && savingSection !== 'payout'"
                @click="handleSaveSection('payout')"
                >保存出款配置</el-button
              >
            </el-form-item>
          </el-form>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute } from 'vue-router';
import { ElMessage, UploadFile } from 'element-plus';
import { getWeworkConfig, saveWeworkConfig, testWeworkConnection, uploadWeworkPayCert, WeworkMember } from '@/api/fawrs/weworkConfig';
import { formatWeworkBoundInfo, formatWeworkMemberLabel, mergeWeworkMembers } from '@/utils/wecomMember';
import WeworkStaffMapping from './components/WeworkStaffMapping.vue';
import { mergeContactUserids, splitContactUserids } from './contactOptions';

type ConfigSection = 'basic' | 'contact' | 'payout';

const route = useRoute();
const requestedSection = String(route.query.tab || 'basic');
const activeTab = ref<ConfigSection>(['basic', 'contact', 'payout'].includes(requestedSection) ? (requestedSection as ConfigSection) : 'basic');
const savingSection = ref<ConfigSection>();
const testingConnection = ref(false);
const certUploading = ref(false);
const certFile = ref<File>();
const missingRedpackFields = ref<string[]>([]);
const contactMemberOptions = ref<WeworkMember[]>([]);
const fieldLabels: Record<string, string> = {
  provider: '切换为企业微信通道',
  corpId: 'corpid',
  corpSecret: '应用 secret',
  payAgentId: '支付应用 agentid',
  paySecret: '支付应用 secret',
  mchId: '商户号',
  apiV2Key: 'APIv2 密钥',
  apiV3Key: 'APIv3 密钥',
  transferMode: '转账模式',
  transferAppid: '收款 AppID',
  transferSceneId: '转账场景 ID',
  merchantPrivateKey: '商户 API 私钥',
  merchantCertSerial: '商户证书序列号',
  wechatpayPublicKeyId: '微信支付公钥 ID',
  wechatpayPublicKey: '微信支付公钥',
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
  openPlatformAppid: '',
  corpSecret: '',
  mchId: '',
  apiV3Key: '',
  apiV2Key: '',
  transferMode: 'confirm',
  transferAppid: '',
  transferSceneId: '',
  transferSceneReport: '',
  merchantPrivateKey: '',
  merchantCertSerial: '',
  wechatpayPublicKeyId: '',
  wechatpayPublicKey: '',
  transferSingleMaxFen: 20000,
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
  hasMerchantPrivateKey: false,
  hasWechatpayPublicKey: false,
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

const missingText = computed(() => missingRedpackFields.value.map((field) => fieldLabels[field] || field).join('、'));
const contactUseridList = computed<string[]>({
  get: () => splitContactUserids(form.contactUserids),
  set: (values) => {
    form.contactUserids = mergeContactUserids(values).join(',');
  }
});
const missingContactText = computed(() => {
  const missing: string[] = [];
  if (!form.corpId) missing.push('corpId');
  if (!form.hasCorpSecret) missing.push('corpSecret');
  if (!form.agentId) missing.push('agentId');
  if (!form.callbackToken) missing.push('callbackToken');
  if (!form.hasCallbackAesKey) missing.push('callbackAesKey');
  return missing.map((field) => fieldLabels[field] || field).join('、');
});

function mergeContactMembers(members: WeworkMember[]) {
  contactMemberOptions.value = mergeWeworkMembers(contactMemberOptions.value, members);
}

async function load() {
  const res = await getWeworkConfig();
  const data = res.data || {};
  Object.assign(form, {
    provider: data.provider || 'mock',
    corpId: data.corpId || '',
    openPlatformAppid: data.openPlatformAppid || '',
    mchId: data.mchId || '',
    transferMode: data.transferMode || 'confirm',
    transferAppid: data.transferAppid || '',
    transferSceneId: data.transferSceneId || '',
    transferSceneReport: data.transferSceneReport || '',
    merchantCertSerial: data.merchantCertSerial || '',
    wechatpayPublicKeyId: data.wechatpayPublicKeyId || '',
    transferSingleMaxFen: data.transferSingleMaxFen || 20000,
    contactConfigId: data.contactConfigId || '',
    contactQrUrl: data.contactQrUrl || '',
    contactUserids: data.contactUserids || '',
    remark: data.remark || '',
    agentId: data.agentId || '',
    payAgentId: data.payAgentId || '',
    callbackToken: data.callbackToken || '',
    hasCorpSecret: !!data.hasCorpSecret,
    hasApiV3Key: !!data.hasApiV3Key,
    hasMerchantPrivateKey: !!data.hasMerchantPrivateKey,
    hasWechatpayPublicKey: !!data.hasWechatpayPublicKey,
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
  mergeContactMembers(
    splitContactUserids(form.contactUserids).map((userid) => ({
      userid,
      detailAvailable: false,
      bindingDuplicate: false
    }))
  );
  form.corpSecret = '';
  form.apiV3Key = '';
  form.apiV2Key = '';
  form.merchantPrivateKey = '';
  form.wechatpayPublicKey = '';
  form.paySecret = '';
  form.callbackAesKey = '';
  form.payCertPassword = '';
  certFile.value = undefined;
}

async function handleTestConnection() {
  testingConnection.value = true;
  try {
    const res = await testWeworkConnection();
    ElMessage.success(res.data?.message || '企微基础凭证有效');
  } finally {
    testingConnection.value = false;
  }
}

async function handleSaveSection(section: ConfigSection) {
  const payload: Record<string, any> = {};
  if (section === 'basic') {
    Object.assign(payload, {
      corpId: form.corpId,
      openPlatformAppid: form.openPlatformAppid,
      corpSecret: form.corpSecret || undefined,
      agentId: form.agentId,
      callbackToken: form.callbackToken,
      callbackAesKey: form.callbackAesKey || undefined,
      remark: form.remark
    });
  } else if (section === 'contact') {
    Object.assign(payload, {
      contactConfigId: form.contactConfigId,
      contactQrUrl: form.contactQrUrl,
      contactUserids: form.contactUserids
    });
  } else {
    Object.assign(payload, {
      provider: form.provider,
      mchId: form.mchId,
      apiV3Key: form.apiV3Key || undefined,
      apiV2Key: form.apiV2Key || undefined,
      transferMode: form.transferMode || undefined,
      transferAppid: form.transferAppid,
      transferSceneId: form.transferSceneId,
      transferSceneReport: form.transferSceneReport,
      merchantPrivateKey: form.merchantPrivateKey || undefined,
      merchantCertSerial: form.merchantCertSerial,
      wechatpayPublicKeyId: form.wechatpayPublicKeyId,
      wechatpayPublicKey: form.wechatpayPublicKey || undefined,
      transferSingleMaxFen: form.transferSingleMaxFen,
      payAgentId: form.payAgentId,
      paySecret: form.paySecret || undefined,
      payCertPassword: form.payCertPassword || undefined
    });
  }
  savingSection.value = section;
  try {
    await saveWeworkConfig(payload, section);
    ElMessage.success('当前页签配置已保存');
    await load();
  } finally {
    savingSection.value = undefined;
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
.member-bound-text {
  float: right;
  margin-left: 16px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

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

.config-tabs {
  margin-top: 4px;
}

.form-tip {
  width: 100%;
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.inline-tip {
  width: auto;
  margin-left: 12px;
}
</style>
