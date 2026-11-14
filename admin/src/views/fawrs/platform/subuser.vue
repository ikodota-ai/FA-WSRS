<template>
  <div class="p-2">
    <el-card shadow="hover" class="mb-[10px]">
      <el-form :model="queryParams" :inline="true">
        <el-form-item label="关键词">
          <el-input v-model="queryParams.keyword" placeholder="账号/姓名" clearable @keyup.enter="handleQuery" />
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
            <el-button type="primary" plain icon="Plus" @click="handleAdd">新建平台子账号</el-button>
          </el-col>
        </el-row>
      </template>
      <el-table v-loading="loading" :data="userList">
        <el-table-column label="登录账号" prop="userName" width="130" />
        <el-table-column label="姓名" prop="nickName" :show-overflow-tooltip="true" />
        <el-table-column label="角色" prop="roleNames" :show-overflow-tooltip="true" />
        <el-table-column label="企业范围" prop="scopeSummary" min-width="150" :show-overflow-tooltip="true">
          <template #default="scope">
            <el-tag v-if="scope.row.scopeSummary === '全部企业'" type="success" size="small">全部企业</el-tag>
            <span v-else>{{ scope.row.scopeSummary }}</span>
          </template>
        </el-table-column>
        <el-table-column label="开户配额" prop="quota" width="100" align="center">
          <template #default="scope">
            <span v-if="scope.row.superAdmin">-</span>
            <el-tag v-else-if="scope.row.quota < 0" type="info" size="small">不限</el-tag>
            <span v-else>{{ scope.row.quota }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" prop="status" width="90" align="center">
          <template #default="scope">
            <el-tag :type="scope.row.status === '0' ? 'success' : 'danger'">
              {{ scope.row.status === '0' ? '正常' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" prop="createTime" width="170" />
        <el-table-column label="操作" width="300" align="center" fixed="right">
          <template #default="scope">
            <template v-if="!scope.row.superAdmin">
              <el-button link type="primary" icon="Edit" @click="handleUpdate(scope.row)">编辑</el-button>
              <el-button link type="warning" icon="Key" @click="handleResetPwd(scope.row)">重置密码</el-button>
              <el-button v-if="scope.row.status === '0'" link type="danger" icon="CircleClose" @click="handleStatus(scope.row, '1')">
                停用
              </el-button>
              <el-button v-else link type="success" icon="CircleCheck" @click="handleStatus(scope.row, '0')">启用</el-button>
              <el-button link type="danger" icon="Delete" @click="handleDelete(scope.row)">删除</el-button>
            </template>
            <el-tag v-else type="warning" size="small">主管理员</el-tag>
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

    <el-dialog v-model="dialog.visible" :title="dialog.title" width="560px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item v-if="!form.userId" label="登录账号" prop="userName">
          <el-input v-model="form.userName" placeholder="平台内唯一，登录用" maxlength="30" />
        </el-form-item>
        <el-form-item label="姓名" prop="nickName">
          <el-input v-model="form.nickName" maxlength="30" />
        </el-form-item>
        <el-form-item v-if="!form.userId" label="初始密码" prop="password">
          <el-input v-model="form.password" type="password" show-password maxlength="32" />
        </el-form-item>
        <el-form-item label="手机" prop="phonenumber">
          <el-input v-model="form.phonenumber" maxlength="11" />
        </el-form-item>
        <el-form-item label="角色" prop="roleIds">
          <el-select v-model="form.roleIds" multiple placeholder="功能权限（平台菜单）" style="width: 100%">
            <el-option v-for="role in roleList" :key="role.roleId" :label="role.roleName" :value="role.roleId">
              <span>{{ role.roleName }}</span>
              <span v-if="role.dataScope === '1'" style="float: right; color: #e6a23c; font-size: 12px">全部数据</span>
            </el-option>
          </el-select>
        </el-form-item>
        <template v-if="hasAllDataRole">
          <el-form-item label="企业范围">
            <el-alert type="warning" :closable="false" title="所选角色含「全部数据权限」，该账号可见全部企业，无需勾选" />
          </el-form-item>
        </template>
        <template v-else>
          <el-form-item label="企业范围" prop="tenantIds">
            <el-select v-model="form.tenantIds" multiple filterable placeholder="勾选可管理的企业；不勾=看不到任何企业" style="width: 100%">
              <el-option v-for="tenant in tenantList" :key="tenant.tenantId" :label="`${tenant.companyName}（${tenant.tenantId}）`" :value="tenant.tenantId" />
            </el-select>
          </el-form-item>
          <el-form-item label="开户配额" prop="quota">
            <el-input-number v-model="form.quota" :min="-1" :max="9999" />
            <span class="quota-tip">名下企业数上限；-1=不限，0=不可开。开户成功自动占 1 格</span>
          </el-form-item>
        </template>
        <el-form-item label="备注" prop="remark">
          <el-input v-model="form.remark" type="textarea" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsPlatformSubUser" lang="ts">
import { computed, getCurrentInstance, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus';
import {
  addPlatformSubUser, changePlatformSubUserStatus, deletePlatformSubUser, getPlatformSubUser,
  pagePlatformSubUser, platformRoleOptions, platformTenantOptions, resetPlatformSubUserPassword, updatePlatformSubUser
} from '@/api/fawrs/platformSubuser';

const { proxy } = getCurrentInstance() as any;

const loading = ref(false);
const submitting = ref(false);
const userList = ref<any[]>([]);
const total = ref(0);
const formRef = ref<FormInstance>();
const roleList = ref<any[]>([]);
const tenantList = ref<any[]>([]);

const queryParams = reactive({ pageNum: 1, pageSize: 10, keyword: '', status: '' });
const dialog = reactive({ visible: false, title: '' });
const form = ref<any>({ userId: null, userName: '', nickName: '', password: '', phonenumber: '', remark: '', roleIds: [], tenantIds: [], quota: -1 });

const rules: FormRules = {
  userName: [{ required: true, message: '登录账号不能为空', trigger: 'blur' }],
  nickName: [{ required: true, message: '姓名不能为空', trigger: 'blur' }],
  password: [{ required: true, message: '初始密码不能为空', trigger: 'blur' }],
  roleIds: [{ required: true, type: 'array', min: 1, message: '必须选择一个角色', trigger: 'change' }]
};

const hasAllDataRole = computed(() =>
  form.value.roleIds.some((id: number) => roleList.value.find((r: any) => r.roleId === id && r.dataScope === '1'))
);

async function getList() {
  loading.value = true;
  try {
    const res = await pagePlatformSubUser(queryParams);
    userList.value = res.rows;
    total.value = res.total;
  } finally {
    loading.value = false;
  }
}

function handleQuery() {
  queryParams.pageNum = 1;
  getList();
}

function resetQuery() {
  queryParams.keyword = '';
  queryParams.status = '';
  handleQuery();
}

async function loadOptions() {
  const [roles, tenants] = await Promise.all([platformRoleOptions(), platformTenantOptions()]);
  roleList.value = roles.data;
  tenantList.value = tenants.data;
}

function handleAdd() {
  form.value = { userId: null, userName: '', nickName: '', password: '', phonenumber: '', remark: '', roleIds: [], tenantIds: [], quota: -1 };
  dialog.title = '新建平台子账号';
  dialog.visible = true;
}

async function handleUpdate(row: any) {
  const res = await getPlatformSubUser(row.userId);
  const data = res.data;
  form.value = {
    userId: data.userId,
    userName: data.userName,
    nickName: data.nickName,
    phonenumber: data.phonenumber || '',
    remark: data.remark || '',
    roleIds: data.roleIds || [],
    tenantIds: data.tenantIds || [],
    quota: data.quota ?? -1
  };
  dialog.title = '编辑平台子账号';
  dialog.visible = true;
}

async function submitForm() {
  await formRef.value?.validate();
  submitting.value = true;
  try {
    const payload = { ...form.value };
    if (hasAllDataRole.value) {
      payload.tenantIds = [];
      payload.quota = -1;
    }
    if (form.value.userId) {
      await updatePlatformSubUser(form.value.userId, payload);
      ElMessage.success('修改成功');
    } else {
      await addPlatformSubUser(payload);
      ElMessage.success('创建成功');
    }
    dialog.visible = false;
    getList();
  } finally {
    submitting.value = false;
  }
}

async function handleStatus(row: any, status: string) {
  await ElMessageBox.confirm(`确认${status === '1' ? '停用' : '启用'}平台子账号「${row.nickName}」？`, '提示', { type: 'warning' });
  await changePlatformSubUserStatus(row.userId, status);
  ElMessage.success('操作成功');
  getList();
}

async function handleResetPwd(row: any) {
  const { value } = await ElMessageBox.prompt(`为「${row.nickName}」设置新密码`, '重置密码', {
    inputPattern: /^.{6,32}$/,
    inputErrorMessage: '密码长度 6-32 位',
    inputType: 'password'
  });
  await resetPlatformSubUserPassword(row.userId, value);
  ElMessage.success('密码已重置');
}

async function handleDelete(row: any) {
  await ElMessageBox.confirm(`确认删除平台子账号「${row.nickName}」？其企业授权与配额将一并清除`, '警告', { type: 'warning' });
  await deletePlatformSubUser(row.userId);
  ElMessage.success('删除成功');
  getList();
}

onMounted(() => {
  getList();
  loadOptions();
});
</script>

<style scoped>
.quota-tip {
  margin-left: 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
