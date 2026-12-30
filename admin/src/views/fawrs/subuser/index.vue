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
            <el-button type="primary" plain icon="Plus" @click="handleAdd">新建子账号</el-button>
          </el-col>
        </el-row>
      </template>
      <el-table v-loading="loading" :data="userList">
        <el-table-column label="登录账号" prop="userName" width="120" />
        <el-table-column label="姓名" prop="nickName" :show-overflow-tooltip="true" />
        <el-table-column label="角色" prop="roleNames" :show-overflow-tooltip="true" />
        <el-table-column label="数据范围" prop="scopeSummary" min-width="150" :show-overflow-tooltip="true">
          <template #default="scope">
            <el-tag v-if="scope.row.scopeSummary === '全部商家'" type="success" size="small">全部商家</el-tag>
            <span v-else>{{ scope.row.scopeSummary }}</span>
          </template>
        </el-table-column>
        <el-table-column label="手机" prop="phonenumber" width="130" />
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
            <template v-if="!scope.row.adminRole">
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
          <el-input v-model="form.userName" placeholder="只填写账号前缀" maxlength="20">
            <template #append>@{{ userStore.tenantId }}</template>
          </el-input>
          <div class="scope-tip">完整账号：{{ form.userName || '前缀' }}@{{ userStore.tenantId }}，后缀固定无需填写</div>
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
          <el-select v-model="form.roleIds" multiple placeholder="功能权限（菜单）" style="width: 100%">
            <el-option v-for="role in roleList" :key="role.roleId" :label="role.roleName" :value="role.roleId">
              <span>{{ role.roleName }}</span>
              <span v-if="role.dataScope === '1'" style="float: right; color: #e6a23c; font-size: 12px">全部数据</span>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item v-if="hasAllDataRole" label="数据范围">
          <el-alert type="warning" :closable="false" title="所选角色含「全部数据权限」，该账号可见全部商家，无需勾选" />
        </el-form-item>
        <el-form-item v-else label="数据范围" prop="scope">
          <div class="scope-tree-wrap">
            <el-tree
              ref="scopeTreeRef"
              :data="treeData"
              show-checkbox
              node-key="id"
              :props="{ label: 'label', children: 'children' }"
              empty-text="暂无商家、门店或仓库，请先创建"
            />
            <div class="scope-tip">
              勾商家=其下全部门店；也可只勾个别门店或仓库。仓库需同时勾选对应发货/退货角色权限。不勾=看不到任何商家与仓库数据
            </div>
          </div>
        </el-form-item>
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

<script setup name="FawrsSubUser" lang="ts">
import { computed, getCurrentInstance, nextTick, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus';
import { useUserStore } from '@/store/modules/user';
import {
  addSubUser, changeSubUserStatus, deleteSubUser, getSubUser,
  pageSubUser, resetSubUserPassword, roleOptions, scopeTree, updateSubUser
} from '@/api/fawrs/subuser';

const { proxy } = getCurrentInstance() as any;
const userStore = useUserStore();

const loading = ref(false);
const submitting = ref(false);
const userList = ref<any[]>([]);
const total = ref(0);
const formRef = ref<FormInstance>();
const scopeTreeRef = ref();
const roleList = ref<any[]>([]);
const treeData = ref<any[]>([]);
// storeId -> merchantId 映射（提交时过滤「商家已全选」的冗余门店）
const storeMerchantMap = ref<Record<number, number>>({});

const queryParams = reactive({ pageNum: 1, pageSize: 10, keyword: '', status: '' });
const dialog = reactive({ visible: false, title: '' });
const form = ref<any>({ userId: null, userName: '', nickName: '', password: '', phonenumber: '', remark: '', roleIds: [] });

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
    const res = await pageSubUser(queryParams);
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
  const [roles, tree] = await Promise.all([roleOptions(), scopeTree()]);
  roleList.value = roles.data;
  treeData.value = tree.data;
  const map: Record<number, number> = {};
  tree.data.forEach((m: any) => (m.children || []).forEach((s: any) => (map[s.storeId] = m.merchantId)));
  storeMerchantMap.value = map;
}

function handleAdd() {
  form.value = { userId: null, userName: '', nickName: '', password: '', phonenumber: '', remark: '', roleIds: [] };
  dialog.title = '新建子账号';
  dialog.visible = true;
  nextTick(() => scopeTreeRef.value?.setCheckedKeys([]));
}

async function handleUpdate(row: any) {
  const res = await getSubUser(row.userId);
  const data = res.data;
  form.value = {
    userId: data.userId,
    userName: data.userName,
    nickName: data.nickName,
    phonenumber: data.phonenumber || '',
    remark: data.remark || '',
    roleIds: data.roleIds || []
  };
  dialog.title = '编辑子账号';
  dialog.visible = true;
  await nextTick();
  // 回显：商家全选 + 仅单独授权的门店（其父商家未全选）
  const merchantIds: number[] = data.merchantIds || [];
  const storeKeys = (data.storeIds || [])
    .filter((storeId: number) => !merchantIds.includes(storeMerchantMap.value[storeId]))
    .map((storeId: number) => 's' + storeId);
  scopeTreeRef.value?.setCheckedKeys([...merchantIds.map((id: number) => 'm' + id), ...storeKeys]);
}

/** 提交：全选商家 + 父商家未全选的单独门店 */
function collectScope() {
  const checked: string[] = scopeTreeRef.value?.getCheckedKeys() || [];
  const merchantIds = checked.filter((k) => k.startsWith('m')).map((k) => Number(k.slice(1)));
  const storeIds = checked
    .filter((k) => k.startsWith('s'))
    .map((k) => Number(k.slice(1)))
    .filter((storeId) => !merchantIds.includes(storeMerchantMap.value[storeId]));
  return { merchantIds, storeIds };
}

async function submitForm() {
  await formRef.value?.validate();
  submitting.value = true;
  try {
    const scope = hasAllDataRole.value ? { merchantIds: [], storeIds: [] } : collectScope();
    if (form.value.userId) {
      await updateSubUser(form.value.userId, { ...form.value, ...scope });
      ElMessage.success('修改成功');
    } else {
      await addSubUser({ ...form.value, ...scope });
      ElMessage.success('创建成功');
    }
    dialog.visible = false;
    getList();
  } finally {
    submitting.value = false;
  }
}

async function handleStatus(row: any, status: string) {
  await ElMessageBox.confirm(`确认${status === '1' ? '停用' : '启用'}子账号「${row.nickName}」？`, '提示', { type: 'warning' });
  await changeSubUserStatus(row.userId, status);
  ElMessage.success('操作成功');
  getList();
}

async function handleResetPwd(row: any) {
  const { value } = await ElMessageBox.prompt(`为「${row.nickName}」设置新密码`, '重置密码', {
    inputPattern: /^.{6,32}$/,
    inputErrorMessage: '密码长度 6-32 位',
    inputType: 'password'
  });
  await resetSubUserPassword(row.userId, value);
  ElMessage.success('密码已重置');
}

async function handleDelete(row: any) {
  await ElMessageBox.confirm(`确认删除子账号「${row.nickName}」？其数据范围授权将一并清除`, '警告', { type: 'warning' });
  await deleteSubUser(row.userId);
  ElMessage.success('删除成功');
  getList();
}

onMounted(() => {
  getList();
  loadOptions();
});
</script>

<style scoped>
.scope-tree-wrap {
  width: 100%;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  padding: 8px;
  max-height: 260px;
  overflow: auto;
}
.scope-tip {
  margin-top: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
