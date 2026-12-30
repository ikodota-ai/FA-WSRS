<template>
  <div class="p-2 notify-page">
    <el-card shadow="never">
      <template #header>
        <div class="card-head">
          <div>
            <strong>统一通知中心</strong>
            <div class="sub-line">我的消息、投递记录、接收人、企微群和小程序订阅模板</div>
          </div>
          <el-button v-if="canSend" type="primary" icon="Promotion" @click="openSend">发送通知</el-button>
        </div>
      </template>

      <el-tabs v-model="activeTab" @tab-change="handleTabChange">
        <el-tab-pane label="我的消息" name="inbox">
          <div class="toolbar">
            <el-checkbox v-model="inbox.unreadOnly" @change="loadInbox">只看未读</el-checkbox>
            <el-button plain :disabled="inbox.unreadCount === 0" @click="readAllInbox">全部已读</el-button>
            <span class="muted">未读 {{ inbox.unreadCount }} 条</span>
          </div>
          <el-table v-loading="inbox.loading" :data="inbox.rows" border>
            <el-table-column label="状态" width="80" align="center">
              <template #default="{ row }">
                <el-tag :type="row.readTime ? 'info' : 'danger'" size="small">{{ row.readTime ? '已读' : '未读' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="标题" min-width="170">
              <template #default="{ row }">
                <span :class="{ unreadTitle: !row.readTime }">{{ row.title || row.scene }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="content" label="正文" min-width="280" show-overflow-tooltip />
            <el-table-column label="场景" width="120">
              <template #default="{ row }">{{ sceneLabel(row.scene) }}</template>
            </el-table-column>
            <el-table-column prop="createTime" label="时间" width="170" />
            <el-table-column label="操作" width="150" fixed="right">
              <template #default="{ row }">
                <el-button v-if="!row.readTime" link type="primary" @click="readInbox(row)">标为已读</el-button>
                <el-button v-if="safeLink(row.link)" link type="primary" @click="openLink(row.link)">查看业务</el-button>
              </template>
            </el-table-column>
          </el-table>
          <pagination v-show="inbox.total > 0" v-model:page="inbox.query.pageNum" v-model:limit="inbox.query.pageSize" :total="inbox.total" @pagination="loadInbox" />
        </el-tab-pane>

        <el-tab-pane label="发送记录" name="logs">
          <el-form inline>
            <el-form-item label="场景">
              <el-select v-model="logs.query.scene" clearable filterable allow-create placeholder="全部" style="width: 150px" @change="loadLogs">
                <el-option v-for="item in sceneOptions" :key="item.value" :label="item.label" :value="item.value" />
              </el-select>
            </el-form-item>
            <el-form-item label="通道">
              <el-select v-model="logs.query.channel" clearable placeholder="全部" style="width: 140px" @change="loadLogs">
                <el-option v-for="item in channelOptions" :key="item.value" :label="item.label" :value="item.value" />
              </el-select>
            </el-form-item>
            <el-form-item label="状态">
              <el-select v-model="logs.query.status" clearable placeholder="全部" style="width: 110px" @change="loadLogs">
                <el-option label="成功" value="0" />
                <el-option label="失败" value="1" />
              </el-select>
            </el-form-item>
            <el-form-item>
              <el-button icon="Refresh" @click="loadLogs">刷新</el-button>
              <el-button @click="openLegacyBind">财务提醒兜底绑定</el-button>
            </el-form-item>
          </el-form>
          <el-table v-loading="logs.loading" :data="logs.rows" border size="small">
            <el-table-column prop="createTime" label="时间" width="165" />
            <el-table-column label="场景" width="120">
              <template #default="{ row }">{{ sceneLabel(row.scene) }}</template>
            </el-table-column>
            <el-table-column label="通道" width="115">
              <template #default="{ row }">{{ channelLabel(row.channel) }}</template>
            </el-table-column>
            <el-table-column prop="recipientName" label="接收人" width="120" show-overflow-tooltip />
            <el-table-column prop="title" label="标题" min-width="150" show-overflow-tooltip />
            <el-table-column prop="target" label="触达对象" width="160" show-overflow-tooltip />
            <el-table-column label="状态" width="75">
              <template #default="{ row }">
                <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">{{ row.status === '0' ? '成功' : '失败' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="error" label="失败原因" min-width="180" show-overflow-tooltip />
            <el-table-column label="操作" width="80" fixed="right">
              <template #default="{ row }">
                <el-button v-if="row.status === '1' && ['WECHAT_MP', 'SMS', 'aliyun_sms'].includes(row.channel)" link type="primary" @click="resend(row)">重发</el-button>
              </template>
            </el-table-column>
          </el-table>
          <pagination v-show="logs.total > 0" v-model:page="logs.query.pageNum" v-model:limit="logs.query.pageSize" :total="logs.total" @pagination="loadLogs" />
        </el-tab-pane>

        <el-tab-pane v-if="canConfig" label="接收人" name="receivers">
          <div class="toolbar">
            <span class="muted">站内和小程序订阅必须绑定系统账号、店员、门店或商家；企微、公众号、短信可补录外部联系人。</span>
            <el-button type="primary" plain icon="Plus" @click="openReceiver()">新增接收人</el-button>
          </div>
          <el-table v-loading="receivers.loading" :data="receivers.rows" border>
            <el-table-column label="主体" width="105">
              <template #default="{ row }">{{ principalTypeLabel(row.principalType) }}</template>
            </el-table-column>
            <el-table-column prop="name" label="姓名/名称" width="130" />
            <el-table-column label="通道" min-width="190">
              <template #default="{ row }">
                <el-tag v-for="channel in splitCsv(row.channels)" :key="channel" size="small" effect="plain" class="tag-gap">{{ channelLabel(channel) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="订阅场景" min-width="180">
              <template #default="{ row }">
                <el-tag v-for="scene in splitCsv(row.scenes)" :key="scene" size="small" type="info" class="tag-gap">{{ sceneLabel(scene) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="wecomUserid" label="企微 userid" width="140" show-overflow-tooltip />
            <el-table-column prop="phone" label="手机号" width="130" />
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.status === '0' ? 'success' : 'info'" size="small">{{ row.status === '0' ? '启用' : '停用' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="120" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openReceiver(row)">编辑</el-button>
                <el-button link type="danger" @click="removeReceiver(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane v-if="canConfig" label="企微群机器人" name="bots">
          <div class="toolbar">
            <span class="muted">仅支持企业微信官方群机器人 Webhook；密钥加密保存，列表不回显完整地址。</span>
            <el-button type="primary" plain icon="Plus" @click="openBot()">新增机器人</el-button>
          </div>
          <el-table v-loading="bots.loading" :data="bots.rows" border>
            <el-table-column prop="name" label="群名称" width="160" />
            <el-table-column prop="webhookMasked" label="Webhook" min-width="200" show-overflow-tooltip />
            <el-table-column label="自动场景" min-width="220">
              <template #default="{ row }">
                <el-tag v-for="scene in splitCsv(row.scenes)" :key="scene" size="small" class="tag-gap">{{ sceneLabel(scene) }}</el-tag>
                <span v-if="!row.scenes" class="muted">仅手动发送</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.status === '0' ? 'success' : 'info'" size="small">{{ row.status === '0' ? '启用' : '停用' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="190" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="testBot(row)">测试</el-button>
                <el-button link type="primary" @click="openBot(row)">编辑</el-button>
                <el-button link type="danger" @click="removeBot(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane v-if="canConfig" label="小程序模板" name="templates">
          <div class="toolbar">
            <span class="muted">模板 ID 和关键词字段需与微信公众平台中的订阅模板保持一致；每次用户授权增加一次可发送配额。</span>
            <el-button type="primary" plain icon="Plus" @click="openTemplate()">新增模板</el-button>
          </div>
          <el-table v-loading="templates.loading" :data="templates.rows" border>
            <el-table-column label="场景" width="140">
              <template #default="{ row }">{{ sceneLabel(row.scene) }}</template>
            </el-table-column>
            <el-table-column prop="templateId" label="模板 ID" min-width="200" show-overflow-tooltip />
            <el-table-column prop="page" label="跳转页面" min-width="180" show-overflow-tooltip />
            <el-table-column label="关键词字段" min-width="200">
              <template #default="{ row }">{{ [row.titleKey, row.contentKey, row.timeKey].filter(Boolean).join(' / ') || '默认 thing1 / thing2 / time3' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.status === '0' ? 'success' : 'info'" size="small">{{ row.status === '0' ? '启用' : '停用' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="80" fixed="right">
              <template #default="{ row }"><el-button link type="primary" @click="openTemplate(row)">编辑</el-button></template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="sendDialog.visible" title="发送通知" width="620px">
      <el-form :model="sendDialog.form" label-width="100px">
        <el-form-item label="接收人">
          <el-select v-model="sendDialog.form.receiverIds" multiple filterable clearable placeholder="选择已配置接收人" style="width: 100%">
            <el-option v-for="item in receivers.rows" :key="item.id" :value="item.id" :label="`${item.name}（${principalTypeLabel(item.principalType)}）`" />
          </el-select>
        </el-form-item>
        <el-form-item label="企微群">
          <el-select v-model="sendDialog.form.botIds" multiple filterable clearable placeholder="可只选群机器人" style="width: 100%">
            <el-option v-for="item in bots.rows" :key="item.id" :value="item.id" :label="item.name" />
          </el-select>
        </el-form-item>
        <el-form-item label="标题" required><el-input v-model="sendDialog.form.title" maxlength="128" show-word-limit /></el-form-item>
        <el-form-item label="正文"><el-input v-model="sendDialog.form.content" type="textarea" :rows="5" maxlength="2000" show-word-limit /></el-form-item>
        <el-form-item label="业务链接">
          <el-input v-model="sendDialog.form.link" placeholder="仅允许站内路径，例如 /fawrs/risk/index" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="sendDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="sendDialog.saving" @click="submitSend">发送</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="receiverDialog.visible" :title="receiverDialog.form.id ? '编辑接收人' : '新增接收人'" width="620px">
      <el-form :model="receiverDialog.form" label-width="120px">
        <el-form-item label="绑定主体">
          <el-select v-model="receiverDialog.principalValue" filterable remote clearable :remote-method="searchPrincipals" placeholder="搜索账号、店员、门店或商家" style="width: 100%">
            <el-option v-for="item in principalOptions" :key="`${item.type}:${item.id}`" :value="`${item.type}:${item.id}`" :label="`${item.name} · ${principalTypeLabel(item.type)}${item.subtitle ? ' · ' + item.subtitle : ''}`" />
          </el-select>
        </el-form-item>
        <el-form-item label="姓名/名称" required><el-input v-model="receiverDialog.form.name" :disabled="Boolean(receiverDialog.principalValue)" maxlength="64" /></el-form-item>
        <el-form-item label="通知通道" required>
          <el-checkbox-group v-model="receiverDialog.channels">
            <el-checkbox value="IN_APP">站内</el-checkbox>
            <el-checkbox value="WECOM">企微应用</el-checkbox>
            <el-checkbox value="WECHAT_MP">公众号</el-checkbox>
            <el-checkbox value="SMS">短信</el-checkbox>
            <el-checkbox value="MP_SUBSCRIBE">小程序订阅</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item label="订阅场景">
          <el-select v-model="receiverDialog.scenes" multiple filterable allow-create default-first-option style="width: 100%">
            <el-option v-for="item in sceneOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="receiverDialog.channels.includes('WECOM')" label="企微 userid" required>
          <el-input v-model="receiverDialog.form.wecomUserid" placeholder="企业微信通讯录成员账号" />
        </el-form-item>
        <el-form-item v-if="receiverDialog.channels.includes('WECHAT_MP')" label="公众号 openid" required>
          <el-input v-model="receiverDialog.form.mpOpenid" placeholder="接收人公众号 openid" />
        </el-form-item>
        <el-form-item v-if="receiverDialog.channels.includes('SMS')" label="手机号" required>
          <el-input v-model="receiverDialog.form.phone" maxlength="32" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="receiverDialog.form.status" active-value="0" inactive-value="1" active-text="启用" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="receiverDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="receiverDialog.saving" @click="saveReceiver">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="botDialog.visible" :title="botDialog.form.id ? '编辑机器人' : '新增机器人'" width="560px">
      <el-form :model="botDialog.form" label-width="110px">
        <el-form-item label="群名称" required><el-input v-model="botDialog.form.name" maxlength="64" /></el-form-item>
        <el-form-item label="Webhook" :required="!botDialog.form.id">
          <el-input v-model="botDialog.form.webhook" type="textarea" :rows="3" :placeholder="botDialog.form.id ? '留空表示保持原 Webhook 不变' : 'https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=...'" />
        </el-form-item>
        <el-form-item label="自动场景">
          <el-select v-model="botDialog.scenes" multiple filterable allow-create default-first-option placeholder="留空则仅手动发送" style="width: 100%">
            <el-option v-for="item in sceneOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态"><el-switch v-model="botDialog.form.status" active-value="0" inactive-value="1" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="botDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="botDialog.saving" @click="saveBot">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="templateDialog.visible" :title="templateDialog.form.id ? '编辑订阅模板' : '新增订阅模板'" width="600px">
      <el-form :model="templateDialog.form" label-width="120px">
        <el-form-item label="场景" required>
          <el-select v-model="templateDialog.form.scene" filterable allow-create style="width: 100%">
            <el-option v-for="item in sceneOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="模板 ID" required><el-input v-model="templateDialog.form.templateId" /></el-form-item>
        <el-form-item label="跳转页面"><el-input v-model="templateDialog.form.page" placeholder="pages/notify/index" /></el-form-item>
        <el-form-item label="标题关键词"><el-input v-model="templateDialog.form.titleKey" placeholder="默认 thing1" /></el-form-item>
        <el-form-item label="正文关键词"><el-input v-model="templateDialog.form.contentKey" placeholder="默认 thing2" /></el-form-item>
        <el-form-item label="时间关键词"><el-input v-model="templateDialog.form.timeKey" placeholder="默认 time3" /></el-form-item>
        <el-form-item label="状态"><el-switch v-model="templateDialog.form.status" active-value="0" inactive-value="1" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="templateDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="templateDialog.saving" @click="saveTemplate">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { checkPermi } from '@/utils/permission';
import { useNoticeStore } from '@/store/modules/notice';
import {
  deleteNotifyBot,
  deleteNotifyReceiver,
  getNotifyBots,
  getNotifyMpTemplates,
  getNotifyPrincipals,
  getNotifyReceivers,
  getNotifyPage,
  getMyNotifyPage,
  getMyUnreadCount,
  readAllMyNotify,
  readMyNotify,
  resendNotify,
  saveNotifyBot,
  saveNotifyMpTemplate,
  saveNotifyReceiver,
  sendNotify,
  testNotifyBot,
  getNotifyReceiver,
  getOauthUrl
} from '@/api/fawrs/notify';
import { channelLabel, principalTypeLabel, safeInternalLink, sceneLabel } from './notifyUtils';

const router = useRouter();
const noticeStore = useNoticeStore();
const canSend = checkPermi(['fawrs:notify:send']);
const canConfig = checkPermi(['fawrs:notify:config']);
const activeTab = ref('inbox');

const sceneOptions = [
  { value: 'manual', label: '手动通知' },
  { value: 'risk_alert', label: '售后风控' },
  { value: 'low_balance', label: '余额不足' },
  { value: 'recharge_success', label: '充值成功' },
  { value: 'arrears', label: '欠费提醒' },
  { value: 'after_sale', label: '售后退货' },
  { value: 'commission', label: '佣金结算' },
  { value: 'warehouse', label: '仓库作业' }
];
const channelOptions = [
  { value: 'IN_APP', label: '站内' },
  { value: 'WECOM', label: '企微应用' },
  { value: 'WECOM_BOT', label: '企微群' },
  { value: 'WECHAT_MP', label: '公众号' },
  { value: 'SMS', label: '短信' },
  { value: 'MP_SUBSCRIBE', label: '小程序订阅' }
];

const inbox = reactive({ loading: false, rows: [] as any[], total: 0, unreadCount: 0, unreadOnly: false, query: { pageNum: 1, pageSize: 10 } });
const logs = reactive({ loading: false, rows: [] as any[], total: 0, query: { pageNum: 1, pageSize: 10, scene: '', channel: '', status: '' } });
const receivers = reactive({ loading: false, rows: [] as any[] });
const bots = reactive({ loading: false, rows: [] as any[] });
const templates = reactive({ loading: false, rows: [] as any[] });
const principalOptions = ref<any[]>([]);

const sendDialog = reactive({ visible: false, saving: false, form: { receiverIds: [] as number[], botIds: [] as number[], title: '', content: '', link: '' } });
const receiverDialog = reactive({
  visible: false,
  saving: false,
  principalValue: '',
  channels: [] as string[],
  scenes: ['risk_alert'] as string[],
  form: emptyReceiver()
});
const botDialog = reactive({ visible: false, saving: false, scenes: [] as string[], form: emptyBot() });
const templateDialog = reactive({ visible: false, saving: false, form: emptyTemplate() });

function emptyReceiver(): any {
  return { id: null, name: '', phone: '', mpOpenid: '', wecomUserid: '', status: '0' };
}
function emptyBot(): any {
  return { id: null, name: '', webhook: '', status: '0' };
}
function emptyTemplate(): any {
  return { id: null, scene: 'risk_alert', templateId: '', page: 'pages/notify/index', titleKey: '', contentKey: '', timeKey: '', status: '0' };
}
function splitCsv(value?: string): string[] {
  return (value || '').split(',').map((item) => item.trim()).filter(Boolean);
}
function safeLink(link?: string): string {
  return safeInternalLink(link);
}
function openLink(link: string) {
  const target = safeInternalLink(link);
  if (target) router.push(target);
}

async function loadInbox() {
  inbox.loading = true;
  try {
    const [pageRes, countRes]: any[] = await Promise.all([
      getMyNotifyPage({ ...inbox.query, unreadOnly: inbox.unreadOnly }),
      getMyUnreadCount()
    ]);
    inbox.rows = pageRes.rows || [];
    inbox.total = pageRes.total || 0;
    inbox.unreadCount = Number(countRes.data?.unreadCount || 0);
    noticeStore.state.unreadCount = inbox.unreadCount;
  } finally {
    inbox.loading = false;
  }
}

async function readInbox(row: any) {
  await readMyNotify(row.id);
  row.readTime = new Date().toISOString();
  inbox.unreadCount = Math.max(0, inbox.unreadCount - 1);
  noticeStore.state.unreadCount = inbox.unreadCount;
}

async function readAllInbox() {
  const res: any = await readAllMyNotify();
  ElMessage.success(`已读 ${res.data?.updated || 0} 条`);
  await loadInbox();
}

async function loadLogs() {
  logs.loading = true;
  try {
    const res: any = await getNotifyPage(logs.query);
    logs.rows = res.rows || [];
    logs.total = res.total || 0;
  } finally {
    logs.loading = false;
  }
}

async function resend(row: any) {
  await resendNotify(row.id);
  ElMessage.success('重发完成');
  await loadLogs();
}

async function loadReceivers() {
  receivers.loading = true;
  try {
    const res: any = await getNotifyReceivers();
    receivers.rows = res.data || [];
  } finally {
    receivers.loading = false;
  }
}

async function searchPrincipals(keyword = '') {
  const res: any = await getNotifyPrincipals({ keyword });
  principalOptions.value = res.data || [];
}

function openReceiver(row?: any) {
  receiverDialog.form = row ? { ...row } : emptyReceiver();
  receiverDialog.principalValue = row?.principalType && row?.principalId ? `${row.principalType}:${row.principalId}` : '';
  receiverDialog.channels = splitCsv(row?.channels);
  receiverDialog.scenes = splitCsv(row?.scenes || 'risk_alert');
  if (row?.principalType && row?.principalId) {
    principalOptions.value = [{ type: row.principalType, id: row.principalId, name: row.name, subtitle: row.principalType }];
  }
  receiverDialog.visible = true;
  searchPrincipals();
}

async function saveReceiver() {
  const [principalType, principalId] = receiverDialog.principalValue.split(':');
  if (!receiverDialog.form.name && !principalType) {
    ElMessage.warning('请填写姓名或选择绑定主体');
    return;
  }
  if (!receiverDialog.channels.length) {
    ElMessage.warning('请至少选择一个通知通道');
    return;
  }
  receiverDialog.form.principalType = principalType || null;
  receiverDialog.form.principalId = principalId ? Number(principalId) : null;
  receiverDialog.form.channels = receiverDialog.channels.join(',');
  receiverDialog.form.scenes = receiverDialog.scenes.join(',');
  receiverDialog.saving = true;
  try {
    await saveNotifyReceiver(receiverDialog.form);
    ElMessage.success('接收人已保存');
    receiverDialog.visible = false;
    await loadReceivers();
  } finally {
    receiverDialog.saving = false;
  }
}

async function removeReceiver(row: any) {
  await ElMessageBox.confirm(`确认删除接收人“${row.name}”？历史投递记录会保留。`, '删除接收人', { type: 'warning' });
  await deleteNotifyReceiver(row.id);
  ElMessage.success('已删除');
  await loadReceivers();
}

async function loadBots() {
  bots.loading = true;
  try {
    const res: any = await getNotifyBots();
    bots.rows = res.data || [];
  } finally {
    bots.loading = false;
  }
}

function openBot(row?: any) {
  botDialog.form = row ? { ...row, webhook: '' } : emptyBot();
  botDialog.scenes = splitCsv(row?.scenes);
  botDialog.visible = true;
}

async function saveBot() {
  if (!botDialog.form.name || (!botDialog.form.id && !botDialog.form.webhook)) {
    ElMessage.warning('请填写群名称和 Webhook');
    return;
  }
  botDialog.form.scenes = botDialog.scenes.join(',');
  botDialog.saving = true;
  try {
    await saveNotifyBot(botDialog.form);
    ElMessage.success('机器人已保存');
    botDialog.visible = false;
    await loadBots();
  } finally {
    botDialog.saving = false;
  }
}

async function testBot(row: any) {
  await testNotifyBot(row.id);
  ElMessage.success('测试消息已提交');
}

async function removeBot(row: any) {
  await ElMessageBox.confirm(`确认删除机器人“${row.name}”？`, '删除机器人', { type: 'warning' });
  await deleteNotifyBot(row.id);
  ElMessage.success('已删除');
  await loadBots();
}

async function loadTemplates() {
  templates.loading = true;
  try {
    const res: any = await getNotifyMpTemplates();
    templates.rows = res.data || [];
  } finally {
    templates.loading = false;
  }
}

function openTemplate(row?: any) {
  templateDialog.form = row ? { ...row } : emptyTemplate();
  templateDialog.visible = true;
}

async function saveTemplate() {
  if (!templateDialog.form.scene || !templateDialog.form.templateId) {
    ElMessage.warning('场景和模板 ID 不能为空');
    return;
  }
  templateDialog.saving = true;
  try {
    await saveNotifyMpTemplate(templateDialog.form);
    ElMessage.success('模板已保存');
    templateDialog.visible = false;
    await loadTemplates();
  } finally {
    templateDialog.saving = false;
  }
}

async function openSend() {
  sendDialog.form = { receiverIds: [], botIds: [], title: '', content: '', link: '' };
  sendDialog.visible = true;
  await Promise.all([loadReceivers(), loadBots()]);
}

async function submitSend() {
  if (!sendDialog.form.receiverIds.length && !sendDialog.form.botIds.length) {
    ElMessage.warning('请至少选择一个接收人或企微群');
    return;
  }
  if (!sendDialog.form.title.trim()) {
    ElMessage.warning('通知标题不能为空');
    return;
  }
  if (sendDialog.form.link && !safeInternalLink(sendDialog.form.link)) {
    ElMessage.warning('业务链接只允许站内相对路径');
    return;
  }
  sendDialog.saving = true;
  try {
    const res: any = await sendNotify(sendDialog.form);
    ElMessage.success(`发送完成：成功 ${res.data?.success || 0}，失败 ${res.data?.failed || 0}`);
    sendDialog.visible = false;
    activeTab.value = 'logs';
    await loadLogs();
  } finally {
    sendDialog.saving = false;
  }
}

async function openLegacyBind() {
  const receiverRes: any = await getNotifyReceiver();
  const receiver = receiverRes.data;
  const oauthRes: any = await getOauthUrl();
  const url = oauthRes.data?.url || '';
  await ElMessageBox.alert(
    `当前财务兜底手机号：${receiver?.notifyPhone || '未配置'}。把绑定链接发给原财务接收人，在微信内打开完成 openid 绑定。`,
    '财务提醒兜底绑定',
    { confirmButtonText: '复制链接', showCancelButton: true, cancelButtonText: '关闭' }
  );
  try {
    await navigator.clipboard.writeText(url);
    ElMessage.success('链接已复制');
  } catch {
    window.prompt('手动复制链接', url);
  }
}

async function handleTabChange(name: string | number) {
  if (name === 'logs') await loadLogs();
  if (name === 'receivers') await loadReceivers();
  if (name === 'bots') await loadBots();
  if (name === 'templates') await loadTemplates();
}

onMounted(loadInbox);
</script>

<style scoped>
.card-head { display: flex; justify-content: space-between; align-items: center; gap: 16px; }
.sub-line, .muted { color: #909399; font-size: 12px; }
.sub-line { margin-top: 6px; }
.toolbar { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 14px; }
.tag-gap { margin-right: 6px; margin-bottom: 4px; }
.unreadTitle { font-weight: 700; color: #303133; }
</style>
