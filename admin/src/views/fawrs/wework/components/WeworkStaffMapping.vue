<template>
  <div class="staff-mapping">
    <div class="mapping-toolbar">
      <el-input
        v-model="keyword"
        clearable
        placeholder="搜索商家、门店、店员或企微 userid"
        style="width: 300px"
        @keyup.enter="loadStaff"
        @clear="loadStaff"
      />
      <el-checkbox v-model="unboundOnly" @change="loadStaff">仅看未绑定</el-checkbox>
      <el-button :loading="loading" @click="loadStaff">查询</el-button>
      <el-button type="primary" :loading="syncing" @click="syncMembers">同步企微成员</el-button>
    </div>

    <div v-if="syncResult" class="sync-meta">
      最近同步：{{ formatTime(syncResult.syncedAt) }}；共同步 {{ syncResult.members.length }} 位成员
      <span v-if="detailFailureMessage" class="warning-text"> ；{{ detailFailureMessage }} </span>
    </div>

    <el-table v-loading="loading" :data="staff" border size="small" max-height="520">
      <el-table-column prop="merchantName" label="商家" min-width="130" show-overflow-tooltip />
      <el-table-column prop="storeName" label="门店" min-width="130" show-overflow-tooltip />
      <el-table-column prop="staffName" label="店员" width="110" show-overflow-tooltip />
      <el-table-column label="企微成员" min-width="180">
        <template #default="{ row }">
          <template v-if="row.wecomUserid">
            <span>{{ memberDisplayName(row.wecomUserid) }}</span>
            <el-tag v-if="row.bindingDuplicate" type="danger" size="small" class="ml-2">重复绑定</el-tag>
          </template>
          <el-tag v-else type="info" size="small">未绑定</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">
            {{ row.status === '0' ? '正常' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="专属二维码" width="110">
        <template #default="{ row }">
          <el-button v-if="row.wecomQrUrl" link type="primary" @click="previewExistingQr(row)">查看</el-button>
          <span v-else class="muted">未生成</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="230" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openBind(row)">
            {{ row.wecomUserid ? '更换成员' : '绑定成员' }}
          </el-button>
          <el-button v-if="row.wecomUserid" link type="warning" @click="unbind(row)">解绑</el-button>
          <el-button
            v-if="row.wecomUserid"
            link
            type="success"
            :loading="qrLoadingId === row.salespersonId"
            @click="handleQr(row, !!row.wecomQrUrl)"
          >
            {{ row.wecomQrUrl ? '重新生成码' : '生成码' }}
          </el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="当前数据范围内没有可配置的店员" :image-size="70" />
      </template>
    </el-table>

    <el-dialog v-model="bindDialog.visible" title="绑定企微成员" width="520px" append-to-body>
      <el-form label-width="100px">
        <el-form-item label="店员">{{ bindDialog.staffName }}</el-form-item>
        <el-form-item label="企微成员">
          <el-select
            v-model="bindDialog.wecomUserid"
            filterable
            allow-create
            default-first-option
            placeholder="搜索姓名或 userid；也可直接输入已确认的 userid"
            style="width: 100%"
          >
            <el-option v-for="member in memberOptions" :key="member.userid" :label="formatWeworkMemberLabel(member)" :value="member.userid">
              <span>{{ formatWeworkMemberLabel(member) }}</span>
              <span v-if="member.boundSalespersonId" class="member-bound-text">
                {{ formatWeworkBoundInfo(member) }}
              </span>
            </el-option>
          </el-select>
        </el-form-item>
        <el-alert
          v-if="recommendedMember"
          type="info"
          :closable="false"
          :title="`推荐同名成员：${recommendedMember.name || recommendedMember.userid}，请确认后保存`"
        />
        <el-alert
          v-else
          type="warning"
          :closable="false"
          title="本地保存成功不代表企微权限已验证；生成动态码或固定码时会再次调用企微接口。"
        />
      </el-form>
      <template #footer>
        <el-button @click="bindDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveBind">保存绑定</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="qrDialog.visible" title="员工专属「联系我」二维码" width="420px" append-to-body>
      <div class="qr-preview">
        <el-image :src="qrDialog.qrUrl" fit="contain" :preview-src-list="[qrDialog.qrUrl]" />
        <p>顾客添加该员工后，仍需通过企微关系校验才能领奖。</p>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  bindWeworkStaff,
  generateWeworkStaffQrcode,
  listWeworkStaff,
  syncWeworkMembers,
  WeworkMember,
  WeworkStaff,
  WeworkSyncResult
} from '@/api/fawrs/weworkConfig';
import { formatWeworkBoundInfo, formatWeworkDetailFailure, formatWeworkMemberLabel } from '@/utils/wecomMember';

const emit = defineEmits<{
  (event: 'members-synced', members: WeworkMember[]): void;
}>();

const staff = ref<WeworkStaff[]>([]);
const members = ref<WeworkMember[]>([]);
const keyword = ref('');
const unboundOnly = ref(false);
const loading = ref(false);
const syncing = ref(false);
const saving = ref(false);
const qrLoadingId = ref<number>();
const syncResult = ref<WeworkSyncResult>();
const bindDialog = reactive({
  visible: false,
  salespersonId: 0,
  staffName: '',
  wecomUserid: ''
});
const qrDialog = reactive({ visible: false, qrUrl: '' });

const memberOptions = computed<WeworkMember[]>(() => {
  const options = [...members.value];
  const current = bindDialog.wecomUserid.trim();
  if (current && !options.some((member) => member.userid === current)) {
    options.push({ userid: current, detailAvailable: false, bindingDuplicate: false });
  }
  return options;
});

const recommendedMember = computed(() =>
  members.value.find((member) => member.suggestedSalespersonId === bindDialog.salespersonId)
);
const detailFailureMessage = computed(() =>
  syncResult.value ? formatWeworkDetailFailure(syncResult.value.detailFailureCount, syncResult.value.firstDetailErrorCode) : ''
);

async function loadStaff() {
  loading.value = true;
  try {
    const res = await listWeworkStaff({
      keyword: keyword.value.trim() || undefined,
      unboundOnly: unboundOnly.value
    });
    staff.value = res.data || [];
  } finally {
    loading.value = false;
  }
}

async function syncMembers() {
  syncing.value = true;
  try {
    const res = await syncWeworkMembers();
    syncResult.value = res.data;
    members.value = res.data?.members || [];
    emit('members-synced', members.value);
    await loadStaff();
    ElMessage.success('企微成员同步完成');
  } finally {
    syncing.value = false;
  }
}

function openBind(row: WeworkStaff) {
  bindDialog.salespersonId = row.salespersonId;
  bindDialog.staffName = `${row.merchantName || '未知商家'} / ${row.storeName} / ${row.staffName}`;
  bindDialog.wecomUserid = row.wecomUserid || '';
  bindDialog.visible = true;
}

async function saveBind() {
  const userid = bindDialog.wecomUserid.trim();
  if (!userid) {
    ElMessage.warning('请选择或输入企微成员 userid');
    return;
  }
  saving.value = true;
  try {
    await bindWeworkStaff(bindDialog.salespersonId, userid);
    ElMessage.success('企微成员映射已保存；如更换成员，旧二维码已清除');
    bindDialog.visible = false;
    await loadStaff();
  } finally {
    saving.value = false;
  }
}

async function unbind(row: WeworkStaff) {
  try {
    await ElMessageBox.confirm(
      `确认解除「${row.staffName}」与企微成员 ${row.wecomUserid} 的绑定？专属二维码将一并清除。`,
      '解绑确认',
      { type: 'warning' }
    );
  } catch {
    return;
  }
  await bindWeworkStaff(row.salespersonId, '');
  ElMessage.success('已解绑');
  await loadStaff();
}

function previewExistingQr(row: WeworkStaff) {
  qrDialog.qrUrl = row.wecomQrUrl || '';
  qrDialog.visible = true;
}

async function handleQr(row: WeworkStaff, forceRefresh: boolean) {
  if (forceRefresh) {
    try {
      await ElMessageBox.confirm('重新生成后将使用新的企微「联系我」配置，确认继续？', '重新生成二维码', {
        type: 'warning'
      });
    } catch {
      return;
    }
  }
  qrLoadingId.value = row.salespersonId;
  try {
    const res = await generateWeworkStaffQrcode(row.salespersonId, forceRefresh);
    qrDialog.qrUrl = res.data.qrUrl;
    qrDialog.visible = true;
    await loadStaff();
  } finally {
    qrLoadingId.value = undefined;
  }
}

function memberDisplayName(userid: string) {
  const member = members.value.find((item) => item.userid === userid);
  return member ? formatWeworkMemberLabel(member) : userid;
}

function formatTime(value?: string) {
  return value ? value.replace('T', ' ').slice(0, 19) : '-';
}

onMounted(loadStaff);
</script>

<style scoped>
.mapping-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}

.sync-meta {
  margin-bottom: 10px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.warning-text,
.muted {
  color: var(--el-text-color-secondary);
}

.warning-text {
  color: var(--el-color-warning);
}

.member-bound-text {
  float: right;
  margin-left: 16px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.qr-preview {
  text-align: center;
}

.qr-preview .el-image {
  width: 280px;
  height: 280px;
}

.qr-preview p {
  margin: 12px 0 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
