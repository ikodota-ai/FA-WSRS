<template>
  <div class="p-2 risk-page">
    <el-tabs v-model="activeTab" class="risk-tabs" @tab-change="handleTabChange">
      <el-tab-pane label="预警处理" name="alerts">
        <el-card shadow="never" class="filter-card">
          <el-form :model="queryParams" :inline="true" @submit.prevent>
            <el-form-item label="风险维度">
              <el-select v-model="queryParams.type" clearable placeholder="全部维度" style="width: 140px">
                <el-option label="溯源码" value="CODE" />
                <el-option label="店员" value="STAFF" />
                <el-option label="门店" value="STORE" />
              </el-select>
            </el-form-item>
            <el-form-item label="状态">
              <el-select v-model="queryParams.status" clearable placeholder="全部状态" style="width: 130px">
                <el-option label="待处理" value="OPEN" />
                <el-option label="已解除" value="RELEASED" />
              </el-select>
            </el-form-item>
            <el-form-item label="对象">
              <el-input v-model="queryParams.keyword" clearable placeholder="码值 / 店员 / 门店" style="width: 190px" @keyup.enter="handleQuery" />
            </el-form-item>
            <el-form-item label="预警时间">
              <el-date-picker
                v-model="dateRange"
                type="daterange"
                value-format="YYYY-MM-DD"
                start-placeholder="开始日期"
                end-placeholder="结束日期"
                style="width: 240px"
              />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
              <el-button icon="Refresh" @click="resetQuery">重置</el-button>
            </el-form-item>
          </el-form>
        </el-card>

        <el-card shadow="never">
          <el-table v-loading="loading" :data="rows" border row-key="id">
            <el-table-column label="风险对象" min-width="190">
              <template #default="{ row }">
                <div class="target-cell">
                  <el-tag :type="typeTag(row.type)" effect="light">{{ riskTypeText(row.type) }}</el-tag>
                  <span class="target-name">{{ row.targetName || `#${row.targetId}` }}</span>
                </div>
                <div class="sub-line">{{ riskActionText(row.actions) }}</div>
              </template>
            </el-table-column>
            <el-table-column label="异常退货 / 阈值" width="130" align="center">
              <template #default="{ row }">
                <span class="count-strong">{{ row.triggerCount }}</span>
                <span class="count-separator">/</span>
                <span>{{ row.thresholdCount }} 次</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="row.status === 'OPEN' ? 'danger' : 'success'" effect="plain">
                  {{ riskStatusText(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="产生时间" prop="createTime" width="170" />
            <el-table-column label="最近通知" width="170">
              <template #default="{ row }">
                <span v-if="row.lastNotifyTime">{{ row.lastNotifyTime }}</span>
                <span v-else class="muted">未发送</span>
              </template>
            </el-table-column>
            <el-table-column label="解除信息" min-width="170" show-overflow-tooltip>
              <template #default="{ row }">
                <span v-if="row.status === 'RELEASED'">
                  {{ row.releaseOperatorName || (row.releaseSource === 'LINK' ? '手机负责人' : '管理员') }}
                  · {{ row.releaseReason || '已解除' }}
                </span>
                <span v-else class="muted">—</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="100" fixed="right" align="center">
              <template #default="{ row }">
                <el-button link type="primary" @click="openDetail(row)">核实详情</el-button>
              </template>
            </el-table-column>
          </el-table>
          <pagination
            v-show="total > 0"
            v-model:page="queryParams.pageNum"
            v-model:limit="queryParams.pageSize"
            :total="total"
            @pagination="getList"
          />
        </el-card>
      </el-tab-pane>

      <el-tab-pane v-if="canConfig" label="风控规则" name="config">
        <el-card v-loading="configLoading" shadow="never">
          <template #header>
            <div class="card-header">
              <div>
                <strong>按风险维度设置阈值和动作</strong>
                <div class="sub-line">同一对象存在待处理预警时持续归并；解除后重新计数。冻结动作不影响正常销售上报。</div>
              </div>
              <div class="header-actions">
                <el-button v-if="canNotify" @click="goNotifyReceivers">管理通知接收人</el-button>
                <el-button type="primary" :loading="configSaving" @click="saveConfig">保存规则</el-button>
              </div>
            </div>
          </template>

          <el-row :gutter="14">
            <el-col v-for="dimension in dimensions" :key="dimension.key" :xs="24" :lg="8">
              <section class="rule-card" :class="{ disabled: config[`${dimension.key}Enabled`] !== '1' }">
                <div class="rule-title">
                  <div>
                    <span class="rule-index">{{ dimension.short }}</span>
                    <strong>{{ dimension.label }}</strong>
                  </div>
                  <el-switch
                    v-model="config[`${dimension.key}Enabled`]"
                    active-value="1"
                    inactive-value="0"
                    inline-prompt
                    active-text="启用"
                    inactive-text="停用"
                  />
                </div>
                <div class="rule-grid">
                  <label>
                    <span>触发次数</span>
                    <el-input-number v-model="config[`${dimension.key}Threshold`]" :min="1" :max="100" :step="1" controls-position="right" />
                  </label>
                  <label>
                    <span>统计窗口（天）</span>
                    <el-input-number v-model="config[`${dimension.key}WindowDays`]" :min="0" :max="365" :step="1" controls-position="right" />
                  </label>
                </div>
                <div class="window-hint">{{ dimension.windowHint }}</div>
                <el-checkbox-group v-model="actionSelections[dimension.key]" class="action-group">
                  <el-checkbox v-for="action in dimension.actions" :key="action.value" :value="action.value">
                    {{ action.label }}
                  </el-checkbox>
                </el-checkbox-group>
              </section>
            </el-col>
          </el-row>

          <el-alert
            class="phase-hint"
            type="info"
            :closable="false"
            show-icon
            title="“冻结店员佣金”会冻结对应店员（或门店内店员）的未支付佣金；解除后，已到账期的佣金自动恢复可结算。冻结动作不影响正常销售上报。"
          />

          <el-divider content-position="left">通知与手机处理链接</el-divider>
          <el-form label-width="190px" class="notify-form">
            <el-form-item label="通知通道">
              <el-checkbox-group v-model="notifyChannels">
                <el-checkbox value="IN_APP" disabled>站内预警（必选）</el-checkbox>
                <el-checkbox value="WECOM">企业微信应用消息</el-checkbox>
                <el-checkbox value="WECHAT_MP">微信公众号模板消息</el-checkbox>
                <el-checkbox value="SMS">短信</el-checkbox>
                <el-checkbox value="MP_SUBSCRIBE">小程序订阅消息</el-checkbox>
                <el-checkbox value="WECOM_BOT">企微群机器人</el-checkbox>
              </el-checkbox-group>
            </el-form-item>
            <el-form-item label="未解除短信升级">
              <el-input-number v-model="config.smsEscalationMinutes" :min="0" :max="1440" :step="5" controls-position="right" />
              <span class="form-hint">分钟；0 表示不升级。首次外部通知后开始计时。</span>
            </el-form-item>
            <el-form-item label="手机链接有效期">
              <el-input-number v-model="config.handleTokenHours" :min="1" :max="168" :step="1" controls-position="right" />
              <span class="form-hint">小时；链接一次性使用，重新生成会使旧链接失效。</span>
            </el-form-item>
          </el-form>
          <div class="form-footer">
            <el-button type="primary" :loading="configSaving" @click="saveConfig">保存规则</el-button>
          </div>
        </el-card>
      </el-tab-pane>

      <el-tab-pane v-if="canRecipient" label="通知负责人" name="recipients">
        <el-card shadow="never">
          <el-alert
            type="info"
            :closable="false"
            class="mb-3"
            title="固定负责人只面向供应商内部系统账号或外部联系人；门店、商家和上报店员仅在风险事件详情中展示，不在此固定指定。"
            description="这里只维护“售后风控”订阅。同一员工还接收余额、充值等通知时，请在通知中心编辑，其他场景会一并保留。"
          />
          <div class="table-toolbar">
            <div>
              <strong>逐人配置通知通道</strong>
              <div class="sub-line">通知只包含风险对象、次数和一次性处理链接，不包含顾客 openid、完整联系方式或支付凭证。</div>
            </div>
            <el-button type="primary" icon="Plus" @click="openRecipient()">新增负责人</el-button>
          </div>
          <el-table v-loading="recipientLoading" :data="recipients" border>
            <el-table-column label="姓名" prop="name" width="130" />
            <el-table-column label="账号类型" width="120">
              <template #default="{ row }">{{ principalTypeLabel(row.principalType) }}</template>
            </el-table-column>
            <el-table-column label="启用通道" min-width="180">
              <template #default="{ row }">
                <el-tag v-for="channel in splitCsv(row.channels)" :key="channel" size="small" effect="plain" class="channel-tag">
                  {{ riskChannelText(channel) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="企微 userid" prop="wecomUserid" min-width="140" show-overflow-tooltip />
            <el-table-column label="公众号 openid" prop="mpOpenid" min-width="170" show-overflow-tooltip />
            <el-table-column label="短信手机号" prop="phone" width="140" />
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag :type="row.status === '0' ? 'success' : 'info'">
                  {{ row.status === '0' ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="140" fixed="right" align="center">
              <template #default="{ row }">
                <el-button link type="primary" @click="openRecipient(row)">编辑</el-button>
                <el-button link type="danger" @click="removeRecipient(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <el-drawer v-model="detailState.visible" title="风险预警核实" size="min(760px, 96vw)" destroy-on-close>
      <div v-loading="detailState.loading">
        <template v-if="detailState.data">
          <div class="detail-banner" :class="detailState.data.alert.status === 'OPEN' ? 'is-open' : 'is-released'">
            <div class="detail-title">
              <el-tag :type="typeTag(detailState.data.alert.type)" effect="dark">
                {{ riskTypeText(detailState.data.alert.type) }}
              </el-tag>
              <strong>{{ detailState.data.alert.targetName || `#${detailState.data.alert.targetId}` }}</strong>
            </div>
            <div>
              {{ riskStatusText(detailState.data.alert.status) }} · 已发生 {{ detailState.data.alert.triggerCount }} 次成功领奖后退货，阈值
              {{ detailState.data.alert.thresholdCount }} 次
            </div>
            <div class="sub-line">{{ riskActionText(detailState.data.alert.actions) }}</div>
          </div>

          <el-alert
            v-if="!detailState.data.canHandle && detailState.data.alert.status === 'OPEN'"
            title="该预警包含其他商家或门店数据，仅全部商家数据权限账号可以解除。"
            type="warning"
            :closable="false"
            class="mb-3"
          />

          <el-descriptions :column="2" border size="small" class="mb-4">
            <el-descriptions-item label="预警产生">{{ detailState.data.alert.createTime || '—' }}</el-descriptions-item>
            <el-descriptions-item label="统计起点">{{ detailState.data.alert.windowStart || '不限历史 / 上次解除后' }}</el-descriptions-item>
            <el-descriptions-item label="最近通知">{{ detailState.data.alert.lastNotifyTime || '尚未发送' }}</el-descriptions-item>
            <el-descriptions-item label="短信升级">{{ detailState.data.alert.smsEscalatedTime || '未升级' }}</el-descriptions-item>
            <el-descriptions-item v-if="detailState.data.alert.releaseTime" label="解除时间">{{
              detailState.data.alert.releaseTime
            }}</el-descriptions-item>
            <el-descriptions-item v-if="detailState.data.alert.releaseOperatorName" label="解除人">{{
              detailState.data.alert.releaseOperatorName
            }}</el-descriptions-item>
            <el-descriptions-item v-if="detailState.data.alert.releaseReason" label="解除原因" :span="2">
              {{ detailState.data.alert.releaseReason }}
            </el-descriptions-item>
          </el-descriptions>

          <h3 class="section-title">关联退货证据</h3>
          <el-table :data="detailState.data.events" size="small" border max-height="330">
            <el-table-column label="退货 / 销售单" min-width="170">
              <template #default="{ row }">
                <div>{{ row.returnNo || '—' }}</div>
                <div class="sub-line">{{ row.orderNo || '—' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="溯源码" prop="uniqueValue" min-width="165" show-overflow-tooltip>
              <template #default="{ row }"
                ><span class="code-value">{{ row.uniqueValue || '—' }}</span></template
              >
            </el-table-column>
            <el-table-column label="门店 / 店员" min-width="150">
              <template #default="{ row }">
                <div>{{ row.storeName || row.merchantName || '—' }}</div>
                <div class="sub-line">{{ row.staffName || '未关联店员' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="奖励" width="90" align="right">
              <template #default="{ row }">{{ formatAmount(row.rewardAmountFen) }}</template>
            </el-table-column>
            <el-table-column label="退货时间" prop="occurredTime" width="165" />
          </el-table>

          <h3 class="section-title">通知投递</h3>
          <el-table :data="detailState.data.deliveries" size="small" border max-height="240">
            <el-table-column label="通道" width="105">
              <template #default="{ row }">{{ riskChannelText(row.channel) }}</template>
            </el-table-column>
            <el-table-column label="接收目标" prop="target" min-width="130" show-overflow-tooltip />
            <el-table-column label="结果" width="90">
              <template #default="{ row }">
                <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">
                  {{ row.status === '0' ? '成功' : '失败' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="升级" width="70" align="center">
              <template #default="{ row }">{{ row.escalation === '1' ? '短信' : '—' }}</template>
            </el-table-column>
            <el-table-column label="说明" prop="error" min-width="150" show-overflow-tooltip />
            <el-table-column label="时间" prop="createTime" width="165" />
          </el-table>
          <el-empty v-if="!detailState.data.deliveries?.length" description="暂无外部通知投递；站内预警已保留" :image-size="60" />

          <h3 class="section-title">操作审计</h3>
          <el-timeline class="audit-timeline">
            <el-timeline-item v-for="action in detailState.data.actions" :key="action.id" :timestamp="action.createTime" placement="top">
              <strong>{{ auditActionText(action.action) }}</strong>
              <span class="audit-operator">{{ action.operatorName || action.operatorType || '系统' }}</span>
              <div v-if="action.detail" class="sub-line">{{ action.detail }}</div>
            </el-timeline-item>
          </el-timeline>
        </template>
      </div>
      <template #footer>
        <div v-if="detailState.data?.alert.status === 'OPEN'" class="drawer-footer">
          <el-button v-if="canHandle && detailState.data.canHandle" v-hasPermi="['fawrs:risk:handle']" @click="generateLink(detailState.data.alert)">
            生成手机处理链接
          </el-button>
          <el-button
            type="danger"
            :disabled="!canHandle || !detailState.data.canHandle"
            v-hasPermi="['fawrs:risk:handle']"
            @click="openRelease(detailState.data.alert)"
          >
            解除预警
          </el-button>
        </div>
      </template>
    </el-drawer>

    <el-dialog v-model="releaseState.visible" title="解除风险预警" width="480px">
      <el-alert title="解除后会恢复该预警产生的拦截，但不会修改退货、支付和历史领奖记录。" type="warning" :closable="false" class="mb-3" />
      <el-form label-width="80px">
        <el-form-item label="解除原因" required>
          <el-input v-model="releaseState.reason" type="textarea" :rows="4" maxlength="500" show-word-limit placeholder="请填写核实结果和解除依据" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="releaseState.visible = false">取消</el-button>
        <el-button type="danger" :loading="releaseState.submitting" @click="submitRelease">确认解除</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="linkDialog.visible" title="手机处理链接" width="560px">
      <el-alert
        title="链接包含一次性处理凭证。发送给负责人后，任何拿到链接的人都可填写原因并解除本次预警，请勿公开传播。"
        type="warning"
        :closable="false"
        class="mb-3"
      />
      <el-input v-model="linkDialog.url" readonly />
      <template #footer>
        <el-button @click="linkDialog.visible = false">关闭</el-button>
        <el-button type="primary" @click="copyLink">复制链接</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="recipientDialog.visible" :title="recipientDialog.form.id ? '编辑负责人' : '新增负责人'" width="560px">
      <el-form :model="recipientDialog.form" label-width="120px">
        <el-alert
          v-if="legacyPrincipalBinding"
          type="warning"
          :closable="false"
          class="mb-3"
          title="历史门店/商家/店员绑定不能继续作为固定风控接收人。请清空绑定，改为内部账号或外部负责人后保存。"
        />
        <el-form-item label="内部账号">
          <el-select
            v-model="recipientDialog.principalValue"
            filterable
            remote
            clearable
            :remote-method="searchPrincipals"
            placeholder="搜索企业内部账号；不绑定则手工填写外部负责人"
            style="width: 100%"
            @change="handlePrincipalChange"
          >
            <el-option label="外部负责人（不绑定账号）" value="" />
            <el-option-group v-for="group in principalGroups" :key="group.type" :label="group.label">
              <el-option
                v-for="item in group.options"
                :key="`${item.type}:${item.id}`"
                :value="`${item.type}:${item.id}`"
                :label="`${item.name}${item.subtitle ? ' · ' + item.subtitle : ''}`"
              />
            </el-option-group>
          </el-select>
        </el-form-item>
        <el-form-item label="姓名" required>
          <el-input v-model="recipientDialog.form.name" maxlength="64" placeholder="选择账号后自动带出，可修改为风控值班显示名" />
        </el-form-item>
        <el-form-item label="通知通道" required>
          <el-checkbox-group v-model="recipientDialog.channels">
            <el-checkbox value="WECOM">企业微信</el-checkbox>
            <el-checkbox value="WECHAT_MP">公众号</el-checkbox>
            <el-checkbox value="SMS">短信</el-checkbox>
            <el-checkbox value="IN_APP">站内消息</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item v-if="recipientDialog.channels.includes('WECOM')" label="企微成员 userid" required>
          <el-input v-model="recipientDialog.form.wecomUserid" placeholder="企业微信通讯录中的成员账号" />
        </el-form-item>
        <el-form-item v-if="recipientDialog.channels.includes('WECHAT_MP')" label="公众号 openid" required>
          <el-input v-model="recipientDialog.form.mpOpenid" placeholder="负责人的公众号 openid" />
        </el-form-item>
        <el-form-item v-if="recipientDialog.channels.includes('SMS')" label="短信手机号" required>
          <el-input v-model="recipientDialog.form.phone" maxlength="32" placeholder="接收升级短信的手机号" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="recipientDialog.form.status" active-value="0" inactive-value="1" active-text="启用" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="recipientDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="recipientDialog.saving" @click="saveRecipient">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsRisk" lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { checkPermi } from '@/utils/permission';
import {
  createRiskHandleLink,
  deleteRiskRecipient,
  getRiskAlert,
  getRiskConfig,
  listRiskAlerts,
  listRiskPrincipals,
  listRiskRecipients,
  releaseRiskAlert,
  saveRiskConfig,
  saveRiskRecipient,
  type RiskAlertDetail,
  type RiskAlertVO,
  type RiskConfigVO,
  type RiskRecipientVO
} from '@/api/fawrs/risk';
import { buildRiskQuery, riskActionText, riskChannelText, riskStatusText, riskTypeText, splitCsv, validateRiskConfig } from './riskUtils';
import { groupPrincipalOptions, principalSelectionPatch, principalTypeLabel } from '@/views/fawrs/notify/notifyUtils';

const canConfig = checkPermi(['fawrs:risk:config']);
const canRecipient = checkPermi(['fawrs:risk:recipient']);
const canHandle = checkPermi(['fawrs:risk:handle']);
const canNotify = checkPermi(['fawrs:notify:list']);
const router = useRouter();

const activeTab = ref('alerts');
const loading = ref(false);
const rows = ref<RiskAlertVO[]>([]);
const total = ref(0);
const dateRange = ref<[string, string] | null>(null);
const queryParams = reactive({
  pageNum: 1,
  pageSize: 10,
  type: '',
  status: 'OPEN',
  keyword: ''
});

const dimensions = [
  {
    key: 'code',
    short: '码',
    label: '溯源码风险',
    windowHint: '默认从上次解除后重新累计；未解除时按全部历史计算。',
    actions: [
      { value: 'NOTIFY', label: '通知负责人' },
      { value: 'FREEZE_CODE_CLAIM', label: '暂停该码领奖' }
    ]
  },
  {
    key: 'staff',
    short: '人',
    label: '店员风险',
    windowHint: '按统计窗口归并同一店员；新周期拦截只作用于预警后上报的销售。',
    actions: [
      { value: 'NOTIFY', label: '通知负责人' },
      { value: 'FREEZE_STAFF_COMMISSION', label: '冻结店员佣金' },
      { value: 'BLOCK_NEW_CLAIMS', label: '拦截新周期领奖' }
    ]
  },
  {
    key: 'store',
    short: '店',
    label: '门店风险',
    windowHint: '默认关闭，适合汇总异常退货较多的门店；不影响顾客正常溯源。',
    actions: [
      { value: 'NOTIFY', label: '通知负责人' },
      { value: 'FREEZE_STAFF_COMMISSION', label: '冻结店员佣金' }
    ]
  }
] as const;

const configLoading = ref(false);
const configSaving = ref(false);
const configLoaded = ref(false);
const config = reactive<RiskConfigVO>({
  codeEnabled: '1',
  codeThreshold: 2,
  codeWindowDays: 0,
  codeActions: 'NOTIFY,FREEZE_CODE_CLAIM',
  staffEnabled: '1',
  staffThreshold: 2,
  staffWindowDays: 30,
  staffActions: 'NOTIFY,FREEZE_STAFF_COMMISSION',
  storeEnabled: '0',
  storeThreshold: 5,
  storeWindowDays: 30,
  storeActions: 'NOTIFY',
  notifyChannels: 'IN_APP,WECOM',
  smsEscalationMinutes: 30,
  handleTokenHours: 24
});
const actionSelections = reactive<Record<string, string[]>>({ code: [], staff: [], store: [] });
const notifyChannels = ref<string[]>(['IN_APP', 'WECOM']);

const recipientLoading = ref(false);
const recipients = ref<RiskRecipientVO[]>([]);
const recipientLoaded = ref(false);
const recipientDialog = reactive({
  visible: false,
  saving: false,
  principalValue: '',
  channels: [] as string[],
  form: emptyRecipient()
});
const principalOptions = ref<any[]>([]);
const principalGroups = computed(() => groupPrincipalOptions(principalOptions.value));
const legacyPrincipalBinding = computed(() => {
  const type = recipientDialog.principalValue.split(':')[0];
  return Boolean(type) && type !== 'SYS_USER';
});

const detailState = reactive<{ visible: boolean; loading: boolean; data: RiskAlertDetail | null }>({
  visible: false,
  loading: false,
  data: null
});
const releaseState = reactive({ visible: false, submitting: false, alert: null as RiskAlertVO | null, reason: '' });
const linkDialog = reactive({ visible: false, url: '' });

function emptyRecipient(): RiskRecipientVO {
  return { name: '', phone: '', mpOpenid: '', wecomUserid: '', channels: '', status: '0' };
}

async function getList() {
  loading.value = true;
  try {
    const params = buildRiskQuery({
      ...queryParams,
      startDate: dateRange.value?.[0],
      endDate: dateRange.value?.[1]
    });
    const res: any = await listRiskAlerts(params);
    rows.value = res.rows || [];
    total.value = res.total || 0;
  } finally {
    loading.value = false;
  }
}

function handleQuery() {
  queryParams.pageNum = 1;
  getList();
}

function resetQuery() {
  queryParams.type = '';
  queryParams.status = 'OPEN';
  queryParams.keyword = '';
  dateRange.value = null;
  handleQuery();
}

function typeTag(type: string): 'danger' | 'warning' | 'info' {
  if (type === 'CODE') return 'danger';
  if (type === 'STAFF') return 'warning';
  return 'info';
}

async function openDetail(row: RiskAlertVO) {
  detailState.visible = true;
  detailState.loading = true;
  detailState.data = null;
  try {
    const res: any = await getRiskAlert(row.id);
    detailState.data = res.data;
  } finally {
    detailState.loading = false;
  }
}

function openRelease(alert: RiskAlertVO) {
  releaseState.alert = alert;
  releaseState.reason = '';
  releaseState.visible = true;
}

async function submitRelease() {
  const reason = releaseState.reason.trim();
  if (!reason) {
    ElMessage.warning('请填写解除原因');
    return;
  }
  if (!releaseState.alert) return;
  releaseState.submitting = true;
  try {
    await releaseRiskAlert(releaseState.alert.id, reason);
    ElMessage.success('预警已解除');
    releaseState.visible = false;
    await getList();
    if (detailState.visible && detailState.data?.alert.id === releaseState.alert.id) {
      const res: any = await getRiskAlert(releaseState.alert.id);
      detailState.data = res.data;
    }
  } finally {
    releaseState.submitting = false;
  }
}

async function generateLink(alert: RiskAlertVO) {
  const res: any = await createRiskHandleLink(alert.id);
  linkDialog.url = absoluteApiUrl(res.data?.path || '');
  linkDialog.visible = true;
}

function absoluteApiUrl(path: string): string {
  if (!path) return '';
  const baseApi = import.meta.env.VITE_APP_BASE_API || '';
  const base = /^https?:\/\//i.test(baseApi)
    ? baseApi.replace(/\/$/, '')
    : new URL(baseApi || '/', window.location.origin).toString().replace(/\/$/, '');
  return base + path;
}

async function copyLink() {
  try {
    await navigator.clipboard.writeText(linkDialog.url);
    ElMessage.success('链接已复制');
  } catch {
    window.prompt('手动复制链接', linkDialog.url);
  }
}

function formatAmount(fen?: number): string {
  if (fen === null || fen === undefined) return '—';
  return `¥${(fen / 100).toFixed(2)}`;
}

function auditActionText(action: string): string {
  const labels: Record<string, string> = {
    CREATE: '创建预警',
    APPEND: '追加退货证据',
    NOTIFY: '发送通知',
    RELEASE: '解除预警',
    LINK: '生成手机处理链接',
    VIEW: '查看预警'
  };
  return labels[action] || action;
}

async function loadConfig() {
  configLoading.value = true;
  try {
    const res: any = await getRiskConfig();
    Object.assign(config, res.data || {});
    actionSelections.code = splitCsv(config.codeActions);
    actionSelections.staff = splitCsv(config.staffActions);
    actionSelections.store = splitCsv(config.storeActions);
    notifyChannels.value = splitCsv(config.notifyChannels);
    if (!notifyChannels.value.includes('IN_APP')) notifyChannels.value.unshift('IN_APP');
    configLoaded.value = true;
  } finally {
    configLoading.value = false;
  }
}

async function saveConfig() {
  const payload: RiskConfigVO = {
    ...config,
    codeActions: actionSelections.code.join(','),
    staffActions: actionSelections.staff.join(','),
    storeActions: actionSelections.store.join(','),
    notifyChannels: notifyChannels.value.join(',')
  };
  const error = validateRiskConfig(payload);
  if (error) {
    ElMessage.warning(error);
    return;
  }
  configSaving.value = true;
  try {
    const res: any = await saveRiskConfig(payload);
    Object.assign(config, res.data || payload);
    ElMessage.success('风控规则已保存');
  } finally {
    configSaving.value = false;
  }
}

async function loadRecipients() {
  recipientLoading.value = true;
  try {
    const res: any = await listRiskRecipients();
    recipients.value = res.data || [];
    recipientLoaded.value = true;
  } finally {
    recipientLoading.value = false;
  }
}

function openRecipient(row?: RiskRecipientVO) {
  recipientDialog.form = row ? { ...row } : emptyRecipient();
  recipientDialog.principalValue = row?.principalType && row?.principalId ? `${row.principalType}:${row.principalId}` : '';
  recipientDialog.channels = splitCsv(row?.channels);
  principalOptions.value =
    row?.principalType && row?.principalId ? [{ type: row.principalType, id: row.principalId, name: row.name, subtitle: row.principalType }] : [];
  recipientDialog.visible = true;
  searchPrincipals();
}

async function searchPrincipals(keyword = '') {
  const res: any = await listRiskPrincipals(keyword);
  const options = res.data || [];
  const selectedValue = recipientDialog.principalValue;
  const selected = principalOptions.value.find((item) => `${item.type}:${item.id}` === selectedValue);
  if (selected && !options.some((item: any) => `${item.type}:${item.id}` === selectedValue)) {
    options.unshift(selected);
  }
  principalOptions.value = options;
}

function handlePrincipalChange(value: string) {
  Object.assign(recipientDialog.form, principalSelectionPatch(principalOptions.value, value));
}

async function saveRecipient() {
  const form = recipientDialog.form;
  if (!form.name?.trim()) {
    ElMessage.warning('请填写负责人姓名');
    return;
  }
  if (legacyPrincipalBinding.value) {
    ElMessage.warning('请先清空历史门店/商家/店员绑定，或改选企业内部账号');
    return;
  }
  if (!recipientDialog.channels.length) {
    ElMessage.warning('请至少选择一种通知通道');
    return;
  }
  const required: Array<[string, string, keyof RiskRecipientVO]> = [
    ['WECOM', '企微成员 userid', 'wecomUserid'],
    ['WECHAT_MP', '公众号 openid', 'mpOpenid'],
    ['SMS', '短信手机号', 'phone']
  ];
  for (const [channel, label, key] of required) {
    if (recipientDialog.channels.includes(channel) && !String(form[key] || '').trim()) {
      ElMessage.warning(`选择${riskChannelText(channel)}时必须填写${label}`);
      return;
    }
  }
  const [principalType, principalId] = recipientDialog.principalValue.split(':');
  form.principalType = principalType || undefined;
  form.principalId = principalId ? Number(principalId) : undefined;
  form.channels = recipientDialog.channels.join(',');
  recipientDialog.saving = true;
  try {
    await saveRiskRecipient(form);
    ElMessage.success('负责人已保存');
    recipientDialog.visible = false;
    await loadRecipients();
  } finally {
    recipientDialog.saving = false;
  }
}

async function removeRecipient(row: RiskRecipientVO) {
  if (!row.id) return;
  await ElMessageBox.confirm(`确认删除负责人“${row.name}”？历史投递记录会保留。`, '删除负责人', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消'
  });
  await deleteRiskRecipient(row.id);
  ElMessage.success('已删除');
  await loadRecipients();
}

function handleTabChange(name: string | number) {
  if (name === 'config' && canConfig && !configLoaded.value) loadConfig();
  if (name === 'recipients' && canRecipient && !recipientLoaded.value) loadRecipients();
}

function goNotifyReceivers() {
  router.push('/fawrs/notify?tab=receivers&scene=risk_alert');
}

onMounted(getList);
</script>

<style scoped>
.risk-page {
  --risk-ink: #17212b;
  --risk-muted: #667085;
  --risk-line: #e4e9ee;
}
.risk-tabs :deep(.el-tabs__header) {
  margin-bottom: 12px;
}
.filter-card {
  margin-bottom: 12px;
}
.filter-card :deep(.el-card__body) {
  padding-bottom: 2px;
}
.target-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}
.target-name {
  font-weight: 650;
  color: var(--risk-ink);
  word-break: break-all;
}
.sub-line {
  color: var(--risk-muted);
  font-size: 12px;
  line-height: 1.6;
  margin-top: 4px;
}
.muted {
  color: #98a2b3;
}
.count-strong {
  font-size: 18px;
  font-weight: 700;
  color: #b42318;
  font-variant-numeric: tabular-nums;
}
.count-separator {
  margin: 0 4px;
  color: #98a2b3;
}
.card-header,
.table-toolbar {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}
.header-actions {
  display: flex;
  gap: 8px;
}
.mb-3 {
  margin-bottom: 12px;
}
.table-toolbar {
  margin-bottom: 14px;
}
.rule-card {
  height: 100%;
  border: 1px solid var(--risk-line);
  border-radius: 12px;
  padding: 16px;
  background: #fff;
  transition:
    opacity 0.2s,
    border-color 0.2s;
}
.rule-card.disabled {
  background: #f8fafc;
}
.rule-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 16px;
}
.rule-title > div {
  display: flex;
  align-items: center;
  gap: 8px;
}
.rule-title strong {
  font-size: 15px;
}
.rule-index {
  display: inline-grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border-radius: 8px;
  background: #eef4ff;
  color: #175cd3;
  font-size: 12px;
  font-weight: 700;
}
.rule-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}
.rule-grid label > span {
  display: block;
  color: var(--risk-muted);
  font-size: 12px;
  margin-bottom: 6px;
}
.rule-grid :deep(.el-input-number) {
  width: 100%;
}
.window-hint {
  min-height: 38px;
  color: var(--risk-muted);
  font-size: 12px;
  line-height: 1.55;
  margin: 9px 0 10px;
}
.action-group {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}
.action-group :deep(.el-checkbox) {
  margin-right: 0;
  height: 28px;
}
.notify-form {
  max-width: 820px;
}
.form-hint {
  margin-left: 12px;
  color: var(--risk-muted);
  font-size: 12px;
}
.form-footer {
  display: flex;
  justify-content: flex-end;
}
.channel-tag {
  margin-right: 6px;
  margin-bottom: 4px;
}
.detail-banner {
  padding: 16px;
  border-radius: 12px;
  margin-bottom: 14px;
  line-height: 1.7;
}
.detail-banner.is-open {
  background: #fff4f2;
  border-left: 4px solid #b42318;
}
.detail-banner.is-released {
  background: #ecfdf3;
  border-left: 4px solid #067647;
}
.detail-title {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 6px;
}
.detail-title strong {
  font-size: 18px;
  word-break: break-all;
}
.section-title {
  margin: 20px 0 10px;
  font-size: 15px;
}
.code-value,
.audit-operator {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}
.audit-operator {
  margin-left: 8px;
  color: var(--risk-muted);
}
.audit-timeline {
  padding-left: 4px;
}
.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
@media (max-width: 768px) {
  .card-header,
  .table-toolbar {
    flex-direction: column;
  }
  .rule-card {
    margin-bottom: 12px;
  }
  .notify-form :deep(.el-form-item__label) {
    width: 120px !important;
  }
  .form-hint {
    display: block;
    margin: 6px 0 0;
  }
}
</style>
