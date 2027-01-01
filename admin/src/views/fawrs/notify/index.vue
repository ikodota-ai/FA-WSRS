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

      <el-collapse class="channel-guide">
        <el-collapse-item name="channels">
          <template #title>
            <span class="guide-title">渠道配置位置</span>
            <span class="muted guide-subtitle">站内、企微、群机器人、小程序订阅、公众号和短信分别在哪里配置？</span>
          </template>
          <div class="guide-grid">
            <div v-for="guide in NOTIFY_CHANNEL_GUIDES" :key="guide.channel" class="guide-item">
              <div class="guide-head">
                <strong>{{ channelLabel(guide.channel) }}</strong>
                <el-tag size="small" effect="plain" type="info">{{ guide.owner }}</el-tag>
              </div>
              <div class="guide-location">{{ guide.location }}</div>
              <div class="muted">{{ guide.description }}</div>
              <el-button v-if="guide.path && canOpenGuide(guide)" link type="primary" class="guide-action" @click="openGuide(guide.path)"
                >去配置</el-button
              >
              <span v-else-if="guide.path" class="muted guide-action">无权限时请联系企业管理员或平台运维</span>
            </div>
          </div>
        </el-collapse-item>
      </el-collapse>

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
          <pagination
            v-show="inbox.total > 0"
            v-model:page="inbox.query.pageNum"
            v-model:limit="inbox.query.pageSize"
            :total="inbox.total"
            @pagination="loadInbox"
          />
        </el-tab-pane>

        <el-tab-pane label="发送记录" name="logs">
          <el-form inline>
            <el-form-item label="场景">
              <el-select v-model="logs.query.scene" clearable filterable placeholder="全部" style="width: 150px" @change="loadLogs">
                <el-option v-for="item in logSceneOptions" :key="item.value" :label="item.label" :value="item.value" />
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
                <el-button v-if="row.status === '1'" link type="primary" @click="resend(row)">重发</el-button>
              </template>
            </el-table-column>
          </el-table>
          <pagination
            v-show="logs.total > 0"
            v-model:page="logs.query.pageNum"
            v-model:limit="logs.query.pageSize"
            :total="logs.total"
            @pagination="loadLogs"
          />
        </el-tab-pane>

        <el-tab-pane v-if="canConfig" label="接收人" name="receivers">
          <div class="toolbar">
            <div class="toolbar-filters">
              <el-select v-model="receiverSceneFilter" clearable placeholder="全部订阅场景" style="width: 170px">
                <el-option v-for="item in sceneOptions" :key="item.value" :label="item.label" :value="item.value" />
              </el-select>
              <span class="muted">同一接收人可订阅多个场景；售后风控也在“风控中心”维护。</span>
            </div>
            <el-button type="primary" plain icon="Plus" @click="openReceiver()">新增接收人</el-button>
          </div>
          <el-alert type="info" :closable="false" class="mb-3" title="此处仅维护企业内部账号；商家、门店和店员请登录各自门店端管理通知偏好。" />
          <el-alert
            v-if="receiverSceneFilter === 'risk_alert'"
            type="warning"
            :closable="false"
            class="mb-3"
            title="当前只显示订阅“售后风控”的接收人。编辑时保留的其他场景不会被清除；风控页只维护这一场景。"
          />
          <el-table v-loading="receivers.loading" :data="filteredReceivers" border>
            <el-table-column label="主体" width="105">
              <template #default="{ row }">{{ principalTypeLabel(row.principalType) }}</template>
            </el-table-column>
            <el-table-column prop="name" label="姓名/名称" width="130" />
            <el-table-column label="通道" min-width="190">
              <template #default="{ row }">
                <el-tag v-for="channel in splitCsv(row.channels)" :key="channel" size="small" effect="plain" class="tag-gap">{{
                  channelLabel(channel)
                }}</el-tag>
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
            <el-table-column label="操作" width="190" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openPreferences(row)">场景偏好</el-button>
                <el-button link type="primary" @click="openReceiver(row)">编辑</el-button>
                <el-button link type="danger" @click="removeReceiver(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane v-if="canConfig" label="企业策略" name="policies">
          <div class="toolbar">
            <span class="muted">策略只限制可用范围；具体是否接收仍由每个账号的场景订阅决定。汇总时间统一使用北京时间。</span>
            <el-button type="primary" :loading="policies.saving" @click="savePolicies">保存策略</el-button>
          </div>
          <div v-loading="policies.loading">
            <div v-for="group in policyGroups" :key="group.scope" class="policy-group">
              <h4>{{ group.label }}</h4>
              <el-table :data="group.rows" border size="small">
                <el-table-column label="场景" min-width="190">
                  <template #default="{ row }">
                    <strong>{{ row.name }}</strong>
                    <div class="muted policy-description">{{ row.description }}</div>
                    <el-tag v-if="!row.configurable" size="small" type="info">事件尚未接入，只读</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="启用" width="80" align="center">
                  <template #default="{ row }">
                    <el-switch v-model="row.enabled" :disabled="!row.configurable" />
                  </template>
                </el-table-column>
                <el-table-column label="允许通道" min-width="280">
                  <template #default="{ row }">
                    <el-checkbox-group v-model="row.allowedChannels" :disabled="!row.configurable || !row.enabled">
                      <el-checkbox v-for="channel in row.definitionChannels" :key="channel" :value="channel">
                        {{ channelLabel(channel) }}
                      </el-checkbox>
                    </el-checkbox-group>
                  </template>
                </el-table-column>
                <el-table-column label="日报时间" width="130">
                  <template #default="{ row }">
                    <el-input
                      v-if="row.frequency === 'DAILY'"
                      v-model="row.digestTime"
                      :disabled="!row.configurable"
                      placeholder="21:30"
                      maxlength="5"
                    />
                    <span v-else class="muted">实时/周期</span>
                  </template>
                </el-table-column>
                <el-table-column label="短信月限额" width="150">
                  <template #default="{ row }">
                    <el-input-number
                      v-if="row.allowedChannels.includes('SMS')"
                      v-model="row.smsMonthlyLimit"
                      :disabled="!row.configurable"
                      :min="0"
                      :max="1000000"
                      :value-on-clear="null"
                      placeholder="不限"
                      style="width: 120px"
                    />
                    <span v-else class="muted">-</span>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </div>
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
              <template #default="{ row }">{{
                [row.titleKey, row.contentKey, row.timeKey].filter(Boolean).join(' / ') || '默认 thing1 / thing2 / time3'
              }}</template>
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
            <el-option
              v-for="item in receivers.rows"
              :key="item.id"
              :value="item.id"
              :label="`${item.name}（${principalTypeLabel(item.principalType)}）`"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="企微群">
          <el-select v-model="sendDialog.form.botIds" multiple filterable clearable placeholder="可只选群机器人" style="width: 100%">
            <el-option v-for="item in bots.rows" :key="item.id" :value="item.id" :label="item.name" />
          </el-select>
        </el-form-item>
        <el-form-item label="标题" required><el-input v-model="sendDialog.form.title" maxlength="128" show-word-limit /></el-form-item>
        <el-form-item label="正文"
          ><el-input v-model="sendDialog.form.content" type="textarea" :rows="5" maxlength="2000" show-word-limit
        /></el-form-item>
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
          <el-select
            v-model="receiverDialog.principalValue"
            filterable
            remote
            clearable
            :remote-method="searchPrincipals"
            placeholder="搜索企业内部系统账号"
            style="width: 100%"
            @change="handlePrincipalChange"
          >
            <el-option label="不绑定账号（手工外部联系人）" value="" />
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
        <el-form-item label="姓名/名称" required
          ><el-input v-model="receiverDialog.form.name" maxlength="64" placeholder="选择账号后自动带出，可修改为便于识别的显示名称"
        /></el-form-item>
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
          <el-select v-model="receiverDialog.scenes" multiple filterable default-first-option style="width: 100%">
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
          <el-input
            v-model="botDialog.form.webhook"
            type="textarea"
            :rows="3"
            :placeholder="botDialog.form.id ? '留空表示保持原 Webhook 不变' : 'https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=...'"
          />
        </el-form-item>
        <el-form-item label="自动场景">
          <el-select v-model="botDialog.scenes" multiple filterable default-first-option placeholder="留空则仅手动发送" style="width: 100%">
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
          <el-select v-model="templateDialog.form.scene" filterable style="width: 100%">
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

    <el-drawer v-model="preferenceDrawer.visible" :title="`场景偏好 · ${preferenceDrawer.name}`" size="620px">
      <div v-loading="preferenceDrawer.loading" class="preference-list">
        <el-alert
          type="info"
          :closable="false"
          title="按场景选择通道；保存后自动投递只读取这里的订阅。小程序订阅消息仍需本人完成微信授权。"
          class="mb-3"
        />
        <div v-for="row in preferenceDrawer.rows" :key="row.scene" class="preference-item">
          <div class="preference-head">
            <div>
              <strong>{{ row.name }}</strong>
              <div class="muted">{{ row.description }}</div>
            </div>
            <el-switch v-model="row.enabled" />
          </div>
          <el-checkbox-group v-model="row.channels" :disabled="!row.enabled">
            <el-checkbox v-for="channel in row.allowedChannels" :key="channel" :value="channel">
              {{ channelLabel(channel) }}
            </el-checkbox>
          </el-checkbox-group>
        </div>
      </div>
      <template #footer>
        <el-button @click="preferenceDrawer.visible = false">取消</el-button>
        <el-button type="primary" :loading="preferenceDrawer.saving" @click="savePreferences">保存偏好</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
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
  getNotifySceneCatalog,
  getNotifyScenePolicies,
  getNotifySubscriptions,
  getMyNotifyPage,
  getMyUnreadCount,
  readAllMyNotify,
  readMyNotify,
  resendNotify,
  saveNotifyBot,
  saveNotifyMpTemplate,
  saveNotifyReceiver,
  saveNotifyScenePolicies,
  saveNotifySubscriptions,
  sendNotify,
  testNotifyBot,
  getNotifyReceiver,
  getOauthUrl
} from '@/api/fawrs/notify';
import {
  NOTIFY_CHANNEL_GUIDES,
  channelLabel,
  configurableScenes,
  groupPrincipalOptions,
  principalSelectionPatch,
  principalTypeLabel,
  safeInternalLink,
  sceneLabel as sceneLabelFromCatalog,
  toggleChannel,
  validatePolicyRows,
  type PolicyFormRow,
  type SceneDefinition
} from './notifyUtils';

const route = useRoute();
const router = useRouter();
const noticeStore = useNoticeStore();
const canSend = checkPermi(['fawrs:notify:send']);
const canConfig = checkPermi(['fawrs:notify:config']);
const validTabs = ['inbox', 'logs', 'receivers', 'policies', 'bots', 'templates'];
const requestedTab = String(route.query.tab || 'inbox');
const activeTab = ref(
  validTabs.includes(requestedTab) && (canConfig || !['receivers', 'policies', 'bots', 'templates'].includes(requestedTab)) ? requestedTab : 'inbox'
);
const catalog = ref<SceneDefinition[]>([]);
const sceneOptions = computed(() => configurableScenes(catalog.value, 'TENANT').map((item) => ({ value: item.scene, label: item.name })));
const logSceneOptions = computed(() => [{ value: 'manual', label: '手动通知' }, ...sceneOptions.value]);
const requestedScene = String(route.query.scene || '');
const receiverSceneFilter = ref(requestedScene);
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
const filteredReceivers = computed(() => {
  if (!receiverSceneFilter.value) return receivers.rows;
  return receivers.rows.filter((row) => splitCsv(row.scenes).includes(receiverSceneFilter.value));
});
const bots = reactive({ loading: false, rows: [] as any[] });
const templates = reactive({ loading: false, rows: [] as any[] });
const policies = reactive({ loading: false, saving: false, rows: [] as any[] });
const principalOptions = ref<any[]>([]);
const principalGroups = computed(() => groupPrincipalOptions(principalOptions.value));
const policyGroups = computed(() => {
  const labels: Record<string, string> = { TENANT: '企业级场景', MERCHANT: '商家场景', STORE: '门店场景', SELF: '员工个人场景' };
  return ['TENANT', 'MERCHANT', 'STORE', 'SELF']
    .map((scope) => ({ scope, label: labels[scope], rows: policies.rows.filter((row) => row.ownerScope === scope) }))
    .filter((group) => group.rows.length);
});

const sendDialog = reactive({
  visible: false,
  saving: false,
  form: { receiverIds: [] as number[], botIds: [] as number[], title: '', content: '', link: '' }
});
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
const preferenceDrawer = reactive({
  visible: false,
  loading: false,
  saving: false,
  receiverId: null as number | null,
  name: '',
  rows: [] as any[]
});

function sceneLabel(scene?: string): string {
  return sceneLabelFromCatalog(scene, catalog.value);
}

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
  return (value || '')
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean);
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
    const [pageRes, countRes]: any[] = await Promise.all([getMyNotifyPage({ ...inbox.query, unreadOnly: inbox.unreadOnly }), getMyUnreadCount()]);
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

async function loadSceneCatalog() {
  const res: any = await getNotifySceneCatalog();
  catalog.value = res.data || [];
  if (receiverSceneFilter.value && !sceneOptions.value.some((item) => item.value === receiverSceneFilter.value)) {
    receiverSceneFilter.value = '';
  }
}

async function openPreferences(row: any) {
  preferenceDrawer.visible = true;
  preferenceDrawer.receiverId = row.id;
  preferenceDrawer.name = row.name;
  preferenceDrawer.loading = true;
  try {
    const [subscriptionRes]: any[] = await Promise.all([getNotifySubscriptions(row.id)]);
    const subscriptions = subscriptionRes.data || [];
    preferenceDrawer.rows = configurableScenes(catalog.value, 'TENANT').map((definition) => {
      const subscription = subscriptions.find((item: any) => item.scene === definition.scene);
      const channels = definition.receiverChannels?.length
        ? definition.receiverChannels
        : (definition.allowedChannels || []).filter((channel) => channel !== 'WECOM_BOT');
      return {
        scene: definition.scene,
        name: definition.name,
        description: definition.description,
        enabled: Boolean(subscription?.enabled),
        channels: [...(subscription?.channels || [])],
        allowedChannels: channels
      };
    });
  } finally {
    preferenceDrawer.loading = false;
  }
}

async function savePreferences() {
  if (!preferenceDrawer.receiverId) return;
  const invalid = validatePolicyRows(
    preferenceDrawer.rows.map((row) => ({
      scene: row.scene,
      enabled: row.enabled,
      allowedChannels: row.channels
    }))
  );
  if (invalid) {
    ElMessage.warning(invalid);
    return;
  }
  preferenceDrawer.saving = true;
  try {
    await saveNotifySubscriptions(
      preferenceDrawer.receiverId,
      preferenceDrawer.rows.map((row) => ({
        scene: row.scene,
        enabled: row.enabled,
        channels: row.enabled ? row.channels : []
      }))
    );
    ElMessage.success('场景偏好已保存');
    preferenceDrawer.visible = false;
    await loadReceivers();
  } finally {
    preferenceDrawer.saving = false;
  }
}

async function loadPolicies() {
  policies.loading = true;
  try {
    const res: any = await getNotifyScenePolicies();
    policies.rows = res.data || [];
  } finally {
    policies.loading = false;
  }
}

async function savePolicies() {
  const configurableRows = policies.rows.filter((row) => row.configurable);
  const invalid = validatePolicyRows(configurableRows as PolicyFormRow[]);
  if (invalid) {
    ElMessage.warning(invalid);
    return;
  }
  policies.saving = true;
  try {
    await saveNotifyScenePolicies(
      configurableRows.map((row) => ({
        scene: row.scene,
        enabled: row.enabled,
        allowedChannels: row.allowedChannels,
        digestTime: row.digestTime || null,
        smsMonthlyLimit: row.smsMonthlyLimit ?? null
      }))
    );
    ElMessage.success('企业通知策略已保存');
    await loadPolicies();
  } finally {
    policies.saving = false;
  }
}

async function searchPrincipals(keyword = '') {
  const res: any = await getNotifyPrincipals({ type: 'SYS_USER', keyword });
  const options = res.data || [];
  const selectedValue = receiverDialog.principalValue;
  const selected = principalOptions.value.find((item) => `${item.type}:${item.id}` === selectedValue);
  if (selected && !options.some((item: any) => `${item.type}:${item.id}` === selectedValue)) {
    options.unshift(selected);
  }
  principalOptions.value = options;
}

function handlePrincipalChange(value: string) {
  Object.assign(receiverDialog.form, principalSelectionPatch(principalOptions.value, value));
}

function openReceiver(row?: any) {
  receiverDialog.form = row ? { ...row } : emptyReceiver();
  receiverDialog.principalValue = row?.principalType && row?.principalId ? `${row.principalType}:${row.principalId}` : '';
  receiverDialog.channels = splitCsv(row?.channels);
  receiverDialog.scenes = splitCsv(row?.scenes || receiverSceneFilter.value || 'low_balance');
  if (row?.principalType && row?.principalId) {
    principalOptions.value = [{ type: row.principalType, id: row.principalId, name: row.name, subtitle: row.principalType }];
  }
  receiverDialog.visible = true;
  searchPrincipals();
}

async function saveReceiver() {
  const [principalType, principalId] = receiverDialog.principalValue.split(':');
  if (!receiverDialog.form.name?.trim()) {
    ElMessage.warning('请填写姓名或名称');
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
  if (name === 'policies') await loadPolicies();
  if (name === 'bots') await loadBots();
  if (name === 'templates') await loadTemplates();
}

function canOpenGuide(guide: { path?: string; permission?: string }): boolean {
  return !guide.permission || checkPermi([guide.permission]);
}

async function openGuide(path: string) {
  const url = new URL(path, window.location.origin);
  if (url.pathname === route.path) {
    const tab = url.searchParams.get('tab');
    if (tab && validTabs.includes(tab)) {
      activeTab.value = tab;
      await handleTabChange(tab);
    }
    const scene = url.searchParams.get('scene');
    if (scene && sceneOptions.value.some((item) => item.value === scene)) {
      receiverSceneFilter.value = scene;
    }
    return;
  }
  await router.push(`${url.pathname}${url.search}`);
}

onMounted(async () => {
  try {
    await loadSceneCatalog();
  } finally {
    if (activeTab.value === 'inbox') await loadInbox();
    else await handleTabChange(activeTab.value);
  }
});
</script>

<style scoped>
.card-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
}
.sub-line,
.muted {
  color: #909399;
  font-size: 12px;
}
.sub-line {
  margin-top: 6px;
}
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}
.toolbar-filters {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}
.tag-gap {
  margin-right: 6px;
  margin-bottom: 4px;
}
.unreadTitle {
  font-weight: 700;
  color: #303133;
}
.channel-guide {
  margin-bottom: 12px;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
}
.channel-guide :deep(.el-collapse-item__header) {
  padding: 0 14px;
  background: #f8fafc;
}
.channel-guide :deep(.el-collapse-item__wrap) {
  border-bottom: 0;
}
.guide-title {
  margin-right: 12px;
  font-weight: 650;
  color: #303133;
}
.guide-subtitle {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.guide-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  padding: 14px;
}
.guide-item {
  padding: 12px;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  background: #fff;
}
.guide-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}
.guide-location {
  margin-bottom: 6px;
  color: #303133;
  font-size: 13px;
  font-weight: 600;
}
.guide-action {
  margin-top: 8px;
  padding-left: 0;
}
.mb-3 {
  margin-bottom: 12px;
}
.policy-group {
  margin-bottom: 18px;
}
.policy-group h4 {
  margin: 0 0 8px;
}
.policy-description {
  margin: 3px 0 6px;
  line-height: 1.5;
}
.preference-item {
  padding: 14px 0;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.preference-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 10px;
}
.preference-head .muted {
  margin-top: 4px;
  line-height: 1.5;
}
@media (max-width: 1000px) {
  .guide-grid {
    grid-template-columns: 1fr;
  }
  .toolbar,
  .toolbar-filters {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
