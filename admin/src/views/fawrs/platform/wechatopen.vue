<template>
  <div class="p-2">
    <el-card shadow="hover" style="margin-bottom: 12px">
      <template #header>
        <div class="card-head"><span>小程序代发 · 选择企业</span></div>
      </template>
      <el-form inline>
        <el-form-item label="企业">
          <el-select v-model="tenantId" filterable placeholder="选择租户后管理品牌/授权/发布" style="width: 320px" @change="onTenantChange">
            <el-option v-for="t in tenantOptions" :key="t.tenantId" :label="`${t.companyName}（${t.tenantId}）`" :value="t.tenantId" />
          </el-select>
        </el-form-item>
      </el-form>
    </el-card>

    <template v-if="tenantId">
      <el-row :gutter="12">
        <el-col :span="12">
          <el-card shadow="hover" style="margin-bottom: 12px">
            <template #header>
              <div class="card-head">
                <span>① 品牌配置</span>
                <el-button type="primary" size="small" :loading="savingBrand" @click="saveBrand">保存品牌</el-button>
              </div>
            </template>
            <el-form label-width="90px">
              <el-form-item label="品牌名称" required>
                <el-input v-model="brandForm.brandName" placeholder="小程序显示名称" />
              </el-form-item>
              <el-form-item label="Logo URL">
                <el-input v-model="brandForm.logo" placeholder="https://..." />
              </el-form-item>
              <el-form-item label="主题色">
                <el-color-picker v-model="brandForm.themeColor" />
                <span style="margin-left: 8px">{{ brandForm.themeColor }}</span>
              </el-form-item>
              <el-form-item label="移动风格">
                <el-select v-model="brandForm.mobileTemplate" style="width: 260px">
                  <el-option v-for="item in mobileTemplates" :key="item.value" :label="item.label" :value="item.value">
                    <span>{{ item.label }}</span>
                    <span style="float: right; margin-left: 16px; color: var(--el-text-color-secondary); font-size: 12px">{{ item.description }}</span>
                  </el-option>
                </el-select>
              </el-form-item>
            </el-form>
          </el-card>
        </el-col>
        <el-col :span="12">
          <el-card shadow="hover" style="margin-bottom: 12px">
            <template #header>
              <div class="card-head">
                <span>② 授权托管</span>
                <el-tag v-if="authorizer?.authorized" type="success" size="small">已授权</el-tag>
                <el-tag v-else type="info" size="small">未授权</el-tag>
              </div>
            </template>
            <template v-if="authorizer?.authorized">
              <el-descriptions :column="1" border size="small">
                <el-descriptions-item label="小程序 appid">{{ authorizer.authorizerAppid }}</el-descriptions-item>
                <el-descriptions-item label="access_token">{{ authorizer.accessTokenMasked }}</el-descriptions-item>
                <el-descriptions-item label="refresh_token">{{ authorizer.refreshTokenMasked }}</el-descriptions-item>
                <el-descriptions-item label="授权时间">{{ authorizer.authTime }}</el-descriptions-item>
              </el-descriptions>
              <el-button type="danger" plain size="small" style="margin-top: 10px" @click="doUnbind">解除授权</el-button>
            </template>
            <template v-else>
              <el-alert type="info" :closable="false" style="margin-bottom: 10px"
                :title="openMode === 'mock' ? '生成预授权链接发给租户扫码授权；开发期点「模拟授权」一键走完扫码+回调' : '生成预授权链接发给租户，租户在微信内打开并确认授权；完成后系统自动托管（真实通道）'" />
              <el-button type="primary" size="small" :loading="preauthing" @click="doPreAuth">生成预授权链接</el-button>
              <template v-if="preauthInfo">
                <div class="preauth-url">{{ preauthInfo.url }}</div>
                <el-button v-if="openMode === 'mock'" type="success" size="small" :loading="authorizing" @click="doMockAuthorize">模拟授权（Mock）</el-button>
              </template>
            </template>
          </el-card>
        </el-col>
      </el-row>

      <el-card shadow="hover">
        <template #header>
          <div class="card-head">
            <span>③ 发布流水线</span>
            <div>
              <el-button size="small" @click="doPreviewExt">预览 ext.json</el-button>
              <el-button type="primary" size="small" :disabled="!authorizer?.authorized" @click="doCommit">提交草稿</el-button>
              <el-button type="warning" size="small" :disabled="!canAudit" @click="doSubmitAudit">提交审核</el-button>
              <el-button type="success" size="small" :disabled="current?.status !== 'auditing'" @click="doPublish">发布</el-button>
              <el-button type="danger" plain size="small" :disabled="current?.status !== 'auditing'" @click="doUndoAudit">撤销审核</el-button>
              <el-button size="small" :disabled="!authorizer?.authorized" @click="doQrcode">体验码</el-button>
              <el-button size="small" :disabled="current?.status !== 'auditing'" @click="doAuditStatus">审核状态</el-button>
              <el-button size="small" @click="doTemplates">模板库</el-button>
              <el-button v-if="openMode === 'mock'" type="danger" plain size="small" :disabled="current?.status !== 'auditing'" @click="doReject">模拟驳回</el-button>
            </div>
          </div>
        </template>
        <el-steps v-if="current" :active="stepActive" align-center finish-status="success" style="margin-bottom: 16px">
          <el-step title="草稿" :description="`版本 ${current.version}`" />
          <el-step title="审核中" :description="current.auditId || ''" />
          <el-step :title="current.status === 'rejected' ? '已驳回' : '已发布'"
                   :status="current.status === 'rejected' ? 'error' : undefined"
                   :description="current.status === 'rejected' ? current.rejectReason : (current.releaseTime || '')" />
        </el-steps>
        <el-empty v-else description="尚未提交草稿（需先完成品牌配置与授权）" :image-size="60" />
        <el-divider v-if="historyRows.length">发布历史</el-divider>
        <el-table v-if="historyRows.length" :data="historyRows" stripe size="small">
          <el-table-column prop="version" label="版本" width="80" />
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag size="small" :type="statusType(row.status)">{{ statusName(row.status) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="templateId" label="模板" width="130" />
          <el-table-column prop="draftId" label="草稿" width="140" show-overflow-tooltip />
          <el-table-column prop="auditId" label="审核单" width="140" show-overflow-tooltip />
          <el-table-column prop="releaseTime" label="发布时间" width="160" />
          <el-table-column prop="createTime" label="创建时间" width="160" />
        </el-table>
      </el-card>
    </template>

    <el-dialog v-model="extDialog" title="ext.json 预览" width="560px">
      <pre class="ext-pre">{{ extJsonText }}</pre>
    </el-dialog>

    <el-dialog v-model="qrcodeVisible" title="体验版二维码" width="320px">
      <div style="text-align: center">
        <img v-if="qrcodeBase64" :src="'data:image/png;base64,' + qrcodeBase64" style="width: 240px; height: 240px" alt="体验码" />
        <el-empty v-else description="无体验码" :image-size="60" />
        <p style="color: #909399; font-size: 12px">体验成员用微信扫码进入体验版（需先在小程序后台添加体验成员）</p>
      </div>
    </el-dialog>

    <el-dialog v-model="templateVisible" title="平台模板库核对" width="560px">
      <el-descriptions :column="1" border size="small">
        <el-descriptions-item label="代发通道">{{ templateInfo.codemgmtReady ? '真实（templateId 已配）' : (openMode === 'wechat' ? '真实通道未就绪（缺 templateId）' : 'Mock 模拟') }}</el-descriptions-item>
        <el-descriptions-item label="配置的模板 ID">{{ templateInfo.configuredTemplateId || '未配置' }}</el-descriptions-item>
      </el-descriptions>
      <template v-if="templateInfo.codemgmtReady">
        <h4 style="margin: 12px 0 6px">模板库</h4>
        <pre class="ext-pre">{{ JSON.stringify(templateInfo.templateList, null, 2) }}</pre>
        <h4 style="margin: 12px 0 6px">草稿箱</h4>
        <pre class="ext-pre">{{ JSON.stringify(templateInfo.draftList, null, 2) }}</pre>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { getPlatformTenantList } from '@/api/fawrs/platform';
import {
  getTenantBrand, saveTenantBrand, preAuth, mockAuthorize, getAuthorizer, unbindAuthorizer,
  previewExtJson, commitDraft, submitAudit, publishRelease, rejectRelease, currentRelease, releaseHistory, getOpenMode,
  undoAudit, experienceQrcode, auditStatus, templateLib
} from '@/api/fawrs/wechatopen';

const tenantOptions = ref<any[]>([]);
const tenantId = ref('');
const openMode = ref('mock');
const qrcodeVisible = ref(false);
const qrcodeBase64 = ref('');
const templateVisible = ref(false);
const templateInfo = ref<any>({});
const mobileTemplates = [
  { value: 'TAG_WORKSHOP', label: '吊牌工坊', description: '冷灰白 / 信号橙' },
  { value: 'NIGHT_FULFILLMENT', label: '夜间履约舱', description: '深墨绿 / 荧光黄绿' },
  { value: 'SOFT_RETAIL', label: '柔光零售', description: '蓝紫渐变 / 大圆角' }
];
const brandForm = reactive<any>({
  brandName: '', logo: '', themeColor: '#409EFF', mobileTemplate: 'TAG_WORKSHOP'
});
const savingBrand = ref(false);
const authorizer = ref<any>(null);
const preauthInfo = ref<any>(null);
const preauthing = ref(false);
const authorizing = ref(false);
const current = ref<any>(null);
const historyRows = ref<any[]>([]);
const extDialog = ref(false);
const extJsonText = ref('');

const canAudit = computed(() => current.value && ['draft', 'rejected'].includes(current.value.status));
const stepActive = computed(() => {
  if (!current.value) return 0;
  return ({ draft: 1, auditing: 2, rejected: 2, released: 3 } as any)[current.value.status] ?? 0;
});

const statusName = (s: string) => ({ draft: '草稿', auditing: '审核中', rejected: '已驳回', released: '已发布' } as any)[s] || s;
const statusType = (s: string) => ({ draft: 'info', auditing: 'warning', rejected: 'danger', released: 'success' } as any)[s] || 'info';

async function onTenantChange() {
  preauthInfo.value = null;
  await Promise.all([loadBrand(), loadAuthorizer(), loadCurrent(), loadHistory()]);
}

async function loadBrand() {
  const res: any = await getTenantBrand(tenantId.value);
  brandForm.brandName = res.data?.brandName || '';
  brandForm.logo = res.data?.logo || '';
  brandForm.themeColor = res.data?.themeColor || '#409EFF';
  brandForm.mobileTemplate = res.data?.mobileTemplate || 'TAG_WORKSHOP';
}

async function saveBrand() {
  if (!brandForm.brandName) {
    ElMessage.warning('请填写品牌名称');
    return;
  }
  savingBrand.value = true;
  try {
    await saveTenantBrand(tenantId.value, { ...brandForm });
    ElMessage.success('品牌已保存');
  } finally {
    savingBrand.value = false;
  }
}

async function loadAuthorizer() {
  const res: any = await getAuthorizer(tenantId.value);
  authorizer.value = res.data;
}

async function doPreAuth() {
  preauthing.value = true;
  try {
    const res: any = await preAuth(tenantId.value);
    preauthInfo.value = res.data;
  } finally {
    preauthing.value = false;
  }
}

async function doMockAuthorize() {
  authorizing.value = true;
  try {
    await mockAuthorize(tenantId.value, preauthInfo.value.preAuthCode);
    ElMessage.success('授权成功');
    preauthInfo.value = null;
    await loadAuthorizer();
  } finally {
    authorizing.value = false;
  }
}

async function doUnbind() {
  await ElMessageBox.confirm('解除后该租户小程序将无法代发，确认解除授权？', '解除授权', { type: 'warning' });
  await unbindAuthorizer(tenantId.value);
  ElMessage.success('已解除');
  await loadAuthorizer();
}

async function loadCurrent() {
  const res: any = await currentRelease(tenantId.value);
  current.value = res.data;
}

async function loadHistory() {
  const res: any = await releaseHistory(tenantId.value, { pageNum: 1, pageSize: 10 });
  historyRows.value = res.rows || [];
}

async function doPreviewExt() {
  const res: any = await previewExtJson(tenantId.value);
  extJsonText.value = res.data.extJson;
  extDialog.value = true;
}

async function doCommit() {
  await commitDraft(tenantId.value);
  ElMessage.success('草稿已提交');
  await Promise.all([loadCurrent(), loadHistory()]);
}

async function doSubmitAudit() {
  await submitAudit(tenantId.value);
  ElMessage.success('已提交审核');
  await Promise.all([loadCurrent(), loadHistory()]);
}

async function doPublish() {
  await publishRelease(tenantId.value);
  ElMessage.success('已发布');
  await Promise.all([loadCurrent(), loadHistory()]);
}

async function doUndoAudit() {
  await ElMessageBox.confirm('撤销后版本回到草稿（微信限制单个审核单每天/月撤销次数），确认撤销？', '撤销审核', { type: 'warning' });
  await undoAudit(tenantId.value);
  ElMessage.success('已撤销，回到草稿');
  await Promise.all([loadCurrent(), loadHistory()]);
}

async function doQrcode() {
  try {
    const res: any = await experienceQrcode(tenantId.value);
    qrcodeBase64.value = res.data?.pngBase64 || '';
    qrcodeVisible.value = true;
  } catch (e: any) {
    ElMessage.warning(e?.message || '体验码不可用（Mock 模式或未提交代码）');
  }
}

async function doAuditStatus() {
  const res: any = await auditStatus(tenantId.value);
  const statusMap: Record<number, string> = { 0: '审核成功', 1: '审核驳回', 2: '审核中', 3: '队列中', 4: '已撤回' };
  const d = res.data || {};
  ElMessageBox.alert(
    d.mode === 'mock' ? d.message : `微信状态：${statusMap[d.status] ?? d.status}${d.reason ? '；原因：' + d.reason : ''}`,
    '审核状态实时查询'
  );
}

async function doTemplates() {
  const res: any = await templateLib();
  const d = res.data || {};
  templateInfo.value = d;
  templateVisible.value = true;
}

async function doReject() {
  await rejectRelease(tenantId.value, 'Mock 驳回：类目资质待补充');
  ElMessage.warning('已驳回');
  await Promise.all([loadCurrent(), loadHistory()]);
}

onMounted(async () => {
  const res: any = await getPlatformTenantList();
  tenantOptions.value = (res.data || []).filter((t: any) => t.tenantId !== '000000');
  try {
    const mode: any = await getOpenMode();
    openMode.value = mode.data?.provider || 'mock';
  } catch (e) { /* 默认 mock */ }
});
</script>

<style scoped>
.card-head { display: flex; justify-content: space-between; align-items: center; }
.preauth-url { margin: 10px 0; padding: 8px; background: #f5f7fa; border-radius: 4px; font-size: 12px; word-break: break-all; color: #606266; }
.ext-pre { background: #1d1e1f; color: #a6e22e; padding: 14px; border-radius: 6px; font-size: 12px; overflow: auto; max-height: 400px; }
</style>
