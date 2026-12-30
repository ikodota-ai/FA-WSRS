<template>
  <div class="p-2">
    <el-card shadow="hover" class="mb-[10px]">
      <el-form :model="queryParams" :inline="true">
        <el-form-item label="所属商家">
          <el-select v-model="queryParams.merchantId" placeholder="全部" clearable filterable style="width: 200px">
            <el-option v-for="m in merchantOptions" :key="m.id" :label="`${m.name}(${m.code})`" :value="m.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="queryParams.keyword" placeholder="编码/名称" clearable @keyup.enter="handleQuery" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="queryParams.status" placeholder="全部" clearable style="width: 120px">
            <el-option label="正常" value="0" />
            <el-option label="停用" value="1" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
          <el-button icon="Refresh" @click="resetQuery">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>
    <el-card shadow="hover">
      <template #header>
        <el-row :gutter="10" class="mb8">
          <el-col :span="1.5">
            <el-button type="primary" plain icon="Plus" @click="handleAdd">新建门店</el-button>
          </el-col>
        </el-row>
      </template>
      <el-table v-loading="loading" :data="storeList">
        <el-table-column label="编码" prop="code" width="100" />
        <el-table-column label="门店名称" prop="name" :show-overflow-tooltip="true" />
        <el-table-column label="所属商家" width="150">
          <template #default="scope">{{ merchantName(scope.row.merchantId) }}</template>
        </el-table-column>
        <el-table-column label="省市" width="150">
          <template #default="scope">{{ scope.row.province }} {{ scope.row.city }}</template>
        </el-table-column>
        <el-table-column label="状态" prop="status" width="90" align="center">
          <template #default="scope">
            <el-tag :type="scope.row.status === '0' ? 'success' : 'danger'">
              {{ scope.row.status === '0' ? '正常' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" prop="createTime" width="170" />
        <el-table-column label="操作" width="330" align="center" fixed="right">
          <template #default="scope">
            <el-button link type="primary" icon="Edit" @click="handleUpdate(scope.row)">编辑</el-button>
            <el-button link type="success" icon="User" @click="openStaffDrawer(scope.row)">店员</el-button>
            <el-button link type="warning" icon="Key" @click="handleResetPwd(scope.row)">重置密码</el-button>
            <el-button v-if="scope.row.status === '0'" link type="danger" icon="CircleClose" @click="handleStatus(scope.row, '1')">
              停用
            </el-button>
            <el-button v-else link type="success" icon="CircleCheck" @click="handleStatus(scope.row, '0')">启用</el-button>
          </template>
        </el-table-column>
      </el-table>
      <pagination
        v-if="total > 0"
        v-model:total="total"
        v-model:page="queryParams.pageNum"
        v-model:limit="queryParams.pageSize"
        @pagination="getList"
      />
    </el-card>

    <el-dialog v-model="dialog.visible" :title="dialog.title" width="520px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="所属商家" prop="merchantId">
          <el-select v-model="form.merchantId" placeholder="必选" filterable style="width: 100%">
            <el-option v-for="m in merchantOptions" :key="m.id" :label="`${m.name}(${m.code})`" :value="m.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="门店编码" prop="code">
          <el-input v-model="form.code" :disabled="!!form.id" placeholder="全局唯一，登录用" maxlength="32" />
        </el-form-item>
        <el-form-item label="门店名称" prop="name">
          <el-input v-model="form.name" maxlength="128" />
        </el-form-item>
        <el-form-item label="省" prop="province">
          <el-input v-model="form.province" placeholder="如：浙江省" maxlength="32" />
        </el-form-item>
        <el-form-item label="市" prop="city">
          <el-input v-model="form.city" placeholder="如：杭州市" maxlength="32" />
        </el-form-item>
        <el-form-item label="区县" prop="district">
          <el-input v-model="form.district" maxlength="32" />
        </el-form-item>
        <el-form-item label="详细地址" prop="address">
          <el-input v-model="form.address" maxlength="255" />
        </el-form-item>
        <el-form-item v-if="!form.id" label="初始密码" prop="rawPassword">
          <el-input v-model="form.rawPassword" type="password" show-password placeholder="门店登录密码" maxlength="32" />
        </el-form-item>
        <el-alert v-if="!form.id" type="info" :closable="false" title="创建后将自动生成同名默认店员（用于店员端登录报销售）。" />
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">确定</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="staffDrawer.visible" :title="`店员管理 · ${staffDrawer.storeName}`" size="760px">
      <div class="p-2">
        <el-alert
          type="info"
          :closable="false"
          class="mb-3"
          title="业绩默认店员用于销售业绩；领奖归属用于顾客添加企微与红包校验，两者互不影响。"
        />
        <el-form :inline="true" @submit.prevent>
          <el-form-item>
            <el-input v-model="staffDrawer.newName" placeholder="店员姓名" maxlength="64" style="width: 150px" />
          </el-form-item>
          <el-form-item>
            <el-input v-model="staffDrawer.newPassword" placeholder="登录密码(选填)" maxlength="32" style="width: 150px" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" icon="Plus" @click="handleAddStaff">添加</el-button>
          </el-form-item>
        </el-form>
        <el-table v-loading="staffDrawer.loading" :data="staffDrawer.list" size="small">
          <el-table-column label="姓名" prop="name" />
          <el-table-column label="业绩默认" width="86" align="center">
            <template #default="scope">
              <el-tag v-if="scope.row.isDefault === '1'" type="success" size="small">业绩</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="领奖默认" width="86" align="center">
            <template #default="scope">
              <el-tag v-if="scope.row.id === staffDrawer.accountSalespersonId" type="primary" size="small">归属</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="企微" width="76" align="center">
            <template #default="scope">
              <el-tag v-if="scope.row.wecomUserId" type="info" size="small">已配置</el-tag>
              <span v-else class="text-gray-400">未配置</span>
            </template>
          </el-table-column>
          <el-table-column label="可登录" width="80" align="center">
            <template #default="scope">
              <el-icon v-if="scope.row.password" color="#67c23a"><Check /></el-icon>
              <el-tooltip v-else content="未设置密码，不可登录店员端"><el-icon color="#f56c6c"><Close /></el-icon></el-tooltip>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="80" align="center">
            <template #default="scope">
              <el-tag :type="scope.row.status === '0' ? 'success' : 'danger'" size="small">
                {{ scope.row.status === '0' ? '正常' : '停用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="310" align="center">
            <template #default="scope">
              <el-button v-if="scope.row.isDefault !== '1' && scope.row.status === '0'" link type="primary" @click="handleSetDefault(scope.row)">
                设业绩默认
              </el-button>
              <el-button
                v-if="scope.row.id !== staffDrawer.accountSalespersonId && scope.row.status === '0'"
                link
                type="primary"
                @click="handleSetClaimOwner(scope.row)"
              >
                设领奖默认
              </el-button>
              <el-button link type="success" @click="openWecomProfile(scope.row)">领奖资料</el-button>
              <el-button link type="warning" @click="handleResetStaffPwd(scope.row)">重置密码</el-button>
              <el-button v-if="scope.row.status === '0'" link type="danger" @click="handleStaffStatus(scope.row, '1')">停用</el-button>
              <el-button v-else link type="success" @click="handleStaffStatus(scope.row, '0')">启用</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </el-drawer>

    <el-dialog v-model="profileDialog.visible" title="员工领奖资料" width="560px" append-to-body>
      <el-form label-width="130px">
        <el-form-item label="员工">{{ profileDialog.name }}</el-form-item>
        <el-form-item label="商城分销员ID">
          <el-input v-model="profileDialog.mallDistributionId" placeholder="第三方商城 distribution_id，可留空" maxlength="64" />
          <span class="form-tip">用于商城订单按分销员归属补报；同一企业内不能绑定给多个店员。</span>
        </el-form-item>
        <el-form-item label="企微成员">
          <div class="wecom-member-row">
            <el-select
              v-model="profileDialog.wecomUserId"
              filterable
              allow-create
              default-first-option
              :loading="wecomMembersLoading"
              placeholder="搜索姓名或 userid，也可直接输入"
              class="wecom-member-select"
              @change="handleWecomUseridChange"
            >
              <el-option
                v-for="member in wecomMemberOptions"
                :key="member.userid"
                :label="formatWeworkMemberLabel(member)"
                :value="member.userid"
                :disabled="!!member.boundSalespersonId && member.boundSalespersonId !== profileDialog.id"
              >
                <span>{{ formatWeworkMemberLabel(member) }}</span>
                <span v-if="member.boundSalespersonId && member.boundSalespersonId !== profileDialog.id" class="member-bound-text">
                  {{ formatWeworkBoundInfo(member) }}
                </span>
              </el-option>
            </el-select>
            <el-button :loading="wecomMembersLoading" @click="loadWecomMembers(true).catch(() => undefined)">同步成员</el-button>
          </div>
          <span class="form-tip">仅显示企业微信「客户联系」可用成员；同名不会自动绑定，请确认后保存。</span>
          <span v-if="wecomDetailFailureMessage" class="form-tip warning-text"> {{ wecomDetailFailureMessage }}仍可选择或手工输入。 </span>
        </el-form-item>
        <el-form-item label="专属联系二维码">
          <div v-if="profileDialog.wecomQrUrl" class="wecom-qr-preview">
            <el-image
              :src="profileDialog.wecomQrUrl"
              fit="contain"
              :preview-src-list="[profileDialog.wecomQrUrl]"
              preview-teleported
            />
          </div>
          <div>
            <el-button type="primary" plain :loading="profileDialog.qrGenerating" @click="generateWecomQr">
              {{ profileDialog.wecomQrUrl ? '重新生成二维码' : '保存并生成二维码' }}
            </el-button>
          </div>
          <span class="form-tip">生成前会先保存当前成员绑定；顾客添加该员工后，仍需通过企微关系校验才能领奖。</span>
        </el-form-item>
        <el-collapse>
          <el-collapse-item title="手工/兜底资料" name="legacy">
            <el-form-item label="二维码 URL">
              <el-input
                v-model="profileDialog.wecomQrUrl"
                placeholder="无法自动生成时，可手工填写员工固定二维码图片 URL"
                maxlength="512"
              />
            </el-form-item>
          </el-collapse-item>
        </el-collapse>
        <el-alert
          type="info"
          :closable="false"
          title="更换企微成员后旧二维码会清除。开启员工校验时，顾客必须添加本次领奖归属员工，仅添加企业内其他员工不能通过。"
        />
      </el-form>
      <template #footer>
        <el-button @click="profileDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="profileDialog.saving" @click="saveWecomProfile">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsStore" lang="ts">
import { computed, getCurrentInstance, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus';
import {
  addSalesperson,
  addStore,
  changeSalespersonStatus,
  changeStoreStatus,
  generateStoreSalespersonQrcode,
  listSalesperson,
  listStore,
  resetSalespersonPassword,
  resetStorePassword,
  setDefaultSalesperson,
  setStoreClaimOwner,
  syncStoreWecomMembers,
  updateSalespersonWecomProfile,
  updateStore
} from '@/api/fawrs/store';
import { listMerchant } from '@/api/fawrs/merchant';
import { MerchantVO, SalespersonVO, StoreForm, StoreQuery, StoreVO } from '@/api/fawrs/types';
import type { WeworkMember } from '@/api/fawrs/weworkConfig';
import { formatWeworkBoundInfo, formatWeworkDetailFailure, formatWeworkMemberLabel } from '@/utils/wecomMember';
import { withCurrentWecomMember } from './wecomProfileOptions';

const { proxy } = getCurrentInstance() as any;

const loading = ref(false);
const submitting = ref(false);
const storeList = ref<StoreVO[]>([]);
const merchantOptions = ref<MerchantVO[]>([]);
const total = ref(0);
const formRef = ref<FormInstance>();

const queryParams = reactive<StoreQuery>({
  pageNum: 1,
  pageSize: 10,
  merchantId: undefined,
  keyword: '',
  status: '',
  orgType: 'STORE'
});
const dialog = reactive({ visible: false, title: '' });
const form = ref<StoreForm>({ merchantId: undefined, code: '', name: '', province: '', city: '', district: '', address: '', rawPassword: '' });

const rules: FormRules = {
  merchantId: [{ required: true, message: '必须选择所属商家', trigger: 'change' }],
  code: [{ required: true, message: '门店编码不能为空', trigger: 'blur' }],
  name: [{ required: true, message: '门店名称不能为空', trigger: 'blur' }],
  province: [{ required: true, message: '省必填（大屏地图用）', trigger: 'blur' }],
  city: [{ required: true, message: '市必填（大屏地图用）', trigger: 'blur' }],
  rawPassword: [{ required: true, message: '初始密码不能为空', trigger: 'blur' }]
};

const staffDrawer = reactive({
  visible: false,
  loading: false,
  storeId: 0,
  storeName: '',
  accountSalespersonId: undefined as number | undefined,
  list: [] as SalespersonVO[],
  newName: '',
  newPassword: ''
});

const profileDialog = reactive({
  visible: false,
  saving: false,
  qrGenerating: false,
  id: 0,
  name: '',
  originalWecomUserId: '',
  wecomUserId: '',
  mallDistributionId: '',
  wecomQrUrl: ''
});
const wecomMembers = ref<WeworkMember[]>([]);
const wecomMembersLoading = ref(false);
const wecomDetailFailureCount = ref(0);
const wecomFirstDetailErrorCode = ref<number | null>(null);
const wecomMemberOptions = computed(() => withCurrentWecomMember(wecomMembers.value, profileDialog.wecomUserId));
const wecomDetailFailureMessage = computed(() => formatWeworkDetailFailure(wecomDetailFailureCount.value, wecomFirstDetailErrorCode.value));

function merchantName(id: number) {
  const merchant = merchantOptions.value.find((m) => m.id === id);
  return merchant ? merchant.name : `#${id}`;
}

async function getList() {
  loading.value = true;
  try {
    const res = await listStore(queryParams);
    storeList.value = res.rows;
    total.value = res.total;
  } finally {
    loading.value = false;
  }
}

async function loadMerchants() {
  const res = await listMerchant({ pageNum: 1, pageSize: 100, status: '0' });
  merchantOptions.value = res.rows;
}

function handleQuery() {
  queryParams.pageNum = 1;
  getList();
}

function resetQuery() {
  queryParams.merchantId = undefined;
  queryParams.keyword = '';
  queryParams.status = '';
  handleQuery();
}

function handleAdd() {
  form.value = { merchantId: undefined, code: '', name: '', province: '', city: '', district: '', address: '', rawPassword: '' };
  dialog.title = '新建门店';
  dialog.visible = true;
}

function handleUpdate(row: StoreVO) {
  form.value = {
    id: row.id,
    merchantId: row.merchantId,
    code: row.code,
    name: row.name,
    province: row.province,
    city: row.city,
    district: row.district,
    address: row.address
  };
  dialog.title = '编辑门店';
  dialog.visible = true;
}

async function submitForm() {
  await formRef.value?.validate();
  submitting.value = true;
  try {
    if (form.value.id) {
      await updateStore(form.value);
    } else {
      await addStore(form.value);
    }
    ElMessage.success('保存成功');
    dialog.visible = false;
    getList();
  } finally {
    submitting.value = false;
  }
}

async function handleStatus(row: StoreVO, status: string) {
  const action = status === '1' ? '停用' : '启用';
  await ElMessageBox.confirm(
    status === '1' ? `停用后该门店及其店员均不可登录，历史数据保留。确认停用「${row.name}」？` : `确认启用「${row.name}」？`,
    `${action}确认`,
    { type: 'warning' }
  );
  await changeStoreStatus(row.id, status);
  ElMessage.success(`${action}成功`);
  getList();
}

async function handleResetPwd(row: StoreVO) {
  const { value } = await ElMessageBox.prompt(`为门店「${row.name}」设置新密码`, '重置密码', {
    inputType: 'password',
    inputValidator: (v: string) => (v && v.length >= 6 ? true : '密码至少 6 位')
  });
  await resetStorePassword(row.id, value);
  ElMessage.success('密码已重置');
}

async function openStaffDrawer(row: StoreVO) {
  staffDrawer.storeId = row.id;
  staffDrawer.storeName = row.name;
  staffDrawer.accountSalespersonId = row.accountSalespersonId;
  staffDrawer.visible = true;
  await loadStaff();
}

async function loadStaff() {
  staffDrawer.loading = true;
  try {
    const res = await listSalesperson(staffDrawer.storeId);
    staffDrawer.list = res.data;
  } finally {
    staffDrawer.loading = false;
  }
}

async function handleAddStaff() {
  if (!staffDrawer.newName.trim()) {
    ElMessage.warning('请输入店员姓名');
    return;
  }
  await addSalesperson(staffDrawer.storeId, staffDrawer.newName.trim(), staffDrawer.newPassword || undefined);
  ElMessage.success('已添加');
  staffDrawer.newName = '';
  staffDrawer.newPassword = '';
  loadStaff();
}

async function handleSetDefault(row: SalespersonVO) {
  await setDefaultSalesperson(staffDrawer.storeId, row.id);
  ElMessage.success('已设为业绩默认店员');
  loadStaff();
}

async function handleSetClaimOwner(row: SalespersonVO) {
  await setStoreClaimOwner(staffDrawer.storeId, row.id);
  staffDrawer.accountSalespersonId = row.id;
  const store = storeList.value.find((item) => item.id === staffDrawer.storeId);
  if (store) store.accountSalespersonId = row.id;
  ElMessage.success('已设为店长账号的默认领奖归属');
}

function openWecomProfile(row: SalespersonVO) {
  profileDialog.id = row.id;
  profileDialog.name = row.name;
  profileDialog.originalWecomUserId = row.wecomUserId || '';
  profileDialog.wecomUserId = row.wecomUserId || '';
  profileDialog.mallDistributionId = row.mallDistributionId || '';
  profileDialog.wecomQrUrl = row.wecomQrUrl || '';
  profileDialog.visible = true;
  if (!wecomMembers.value.length) {
    void loadWecomMembers().catch(() => undefined);
  }
}

async function loadWecomMembers(forceRefresh = false) {
  if (wecomMembersLoading.value || (!forceRefresh && wecomMembers.value.length)) {
    return;
  }
  wecomMembersLoading.value = true;
  try {
    const res = await syncStoreWecomMembers(staffDrawer.storeId);
    wecomMembers.value = res.data?.members || [];
    wecomDetailFailureCount.value = res.data?.detailFailureCount || 0;
    wecomFirstDetailErrorCode.value = res.data?.firstDetailErrorCode || null;
  } finally {
    wecomMembersLoading.value = false;
  }
}

function handleWecomUseridChange() {
  const next = profileDialog.wecomUserId.trim();
  if (next !== profileDialog.originalWecomUserId && profileDialog.wecomQrUrl) {
    profileDialog.wecomQrUrl = '';
    ElMessage.info('企微成员已变更，原专属二维码已清除，请重新生成或填写新二维码');
  }
}

async function persistWecomProfile() {
  const userid = profileDialog.wecomUserId.trim();
  if (!userid) {
    ElMessage.warning('请选择或输入企微成员 userid');
    return false;
  }
  await updateSalespersonWecomProfile(staffDrawer.storeId, profileDialog.id, {
    wecomUserId: userid,
    wecomQrUrl: profileDialog.wecomQrUrl.trim(),
    mallDistributionId: profileDialog.mallDistributionId.trim()
  });
  profileDialog.originalWecomUserId = userid;
  return true;
}

async function saveWecomProfile() {
  profileDialog.saving = true;
  try {
    if (!(await persistWecomProfile())) return;
    ElMessage.success('领奖资料已保存');
    profileDialog.visible = false;
    await loadStaff();
  } finally {
    profileDialog.saving = false;
  }
}

async function generateWecomQr() {
  profileDialog.qrGenerating = true;
  try {
    if (!(await persistWecomProfile())) return;
    const res = await generateStoreSalespersonQrcode(staffDrawer.storeId, profileDialog.id, true);
    profileDialog.wecomQrUrl = res.data.qrUrl;
    ElMessage.success('企微专属二维码已生成');
    await loadStaff();
  } finally {
    profileDialog.qrGenerating = false;
  }
}

async function handleStaffStatus(row: SalespersonVO, status: string) {
  await changeSalespersonStatus(staffDrawer.storeId, row.id, status);
  ElMessage.success('操作成功');
  loadStaff();
}

async function handleResetStaffPwd(row: SalespersonVO) {
  const { value } = await ElMessageBox.prompt(`为店员「${row.name}」设置新密码`, '重置密码', {
    inputType: 'password',
    inputValidator: (v: string) => (v && v.length >= 6 ? true : '密码至少 6 位')
  });
  await resetSalespersonPassword(staffDrawer.storeId, row.id, value);
  ElMessage.success('密码已重置');
}

onMounted(() => {
  getList();
  loadMerchants();
});
</script>

<style scoped>
.wecom-member-row {
  display: flex;
  width: 100%;
  gap: 8px;
}

.wecom-member-select {
  flex: 1;
}

.member-bound-text {
  float: right;
  margin-left: 16px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.wecom-qr-preview {
  margin-bottom: 10px;
}

.wecom-qr-preview .el-image {
  width: 148px;
  height: 148px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
}

.form-tip {
  display: block;
  width: 100%;
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.warning-text {
  color: var(--el-color-warning);
}
</style>
