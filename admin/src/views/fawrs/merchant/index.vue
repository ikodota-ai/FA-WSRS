<template>
  <div class="p-2">
    <el-card shadow="hover" class="mb-[10px]">
      <el-form :model="queryParams" :inline="true">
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
            <el-button type="primary" plain icon="Plus" @click="handleAdd">新建商家</el-button>
          </el-col>
        </el-row>
      </template>
      <el-table v-loading="loading" :data="merchantList">
        <el-table-column label="编码" prop="code" width="110" />
        <el-table-column label="老板登录账号" prop="username" min-width="170">
          <template #default="scope">{{ scope.row.username || `${scope.row.code}（老账号）` }}</template>
        </el-table-column>
        <el-table-column label="商家名称" prop="name" :show-overflow-tooltip="true" />
        <el-table-column label="联系人" prop="contact" width="110" />
        <el-table-column label="电话" prop="phone" width="140" />
        <el-table-column label="状态" prop="status" width="90" align="center">
          <template #default="scope">
            <el-tag :type="scope.row.status === '0' ? 'success' : 'danger'">
              {{ scope.row.status === '0' ? '正常' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" prop="createTime" width="170" />
        <el-table-column label="操作" width="260" align="center" fixed="right">
          <template #default="scope">
            <el-button link type="primary" icon="Edit" @click="handleUpdate(scope.row)">编辑</el-button>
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

    <el-dialog v-model="dialog.visible" :title="dialog.title" width="480px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="商家编码" prop="code">
          <el-input v-model="form.code" :disabled="!!form.id" placeholder="至少 5 位，用于业务归属" maxlength="32" />
        </el-form-item>
        <el-form-item v-if="!form.id" label="老板账号" prop="username">
          <el-input v-model="form.username" placeholder="只填写账号前缀" maxlength="30">
            <template #append>@{{ form.code || '商家编号' }}</template>
          </el-input>
          <div class="form-tip">完整账号：{{ form.username || '前缀' }}@{{ form.code || '商家编号' }}</div>
        </el-form-item>
        <el-form-item label="商家名称" prop="name">
          <el-input v-model="form.name" maxlength="128" />
        </el-form-item>
        <el-form-item label="联系人" prop="contact">
          <el-input v-model="form.contact" maxlength="64" />
        </el-form-item>
        <el-form-item label="电话" prop="phone">
          <el-input v-model="form.phone" maxlength="32" />
        </el-form-item>
        <el-form-item v-if="!form.id" label="初始密码" prop="password">
          <el-input v-model="form.password" type="password" show-password placeholder="商家登录密码" maxlength="32" />
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input v-model="form.remark" type="textarea" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsMerchant" lang="ts">
import { getCurrentInstance, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus';
import { addMerchant, changeMerchantStatus, listMerchant, resetMerchantPassword, updateMerchant } from '@/api/fawrs/merchant';
import { MerchantForm, MerchantQuery, MerchantVO } from '@/api/fawrs/types';

const { proxy } = getCurrentInstance() as any;

const loading = ref(false);
const submitting = ref(false);
const merchantList = ref<MerchantVO[]>([]);
const total = ref(0);
const formRef = ref<FormInstance>();

const queryParams = reactive<MerchantQuery>({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  status: ''
});

const dialog = reactive({ visible: false, title: '' });
const form = ref<MerchantForm>({ code: '', username: '', name: '', contact: '', phone: '', remark: '', password: '' });

const rules: FormRules = {
  code: [
    { required: true, message: '商家编码不能为空', trigger: 'blur' },
    {
      validator: (_rule: any, value: string, callback: any) => {
        if (!form.value.id && value && value.length < 5) {
          callback(new Error('新商家编号至少 5 位'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  username: [{ required: true, message: '老板账号前缀不能为空', trigger: 'blur' }],
  name: [{ required: true, message: '商家名称不能为空', trigger: 'blur' }],
  password: [{ required: true, message: '初始密码不能为空', trigger: 'blur' }]
};

async function getList() {
  loading.value = true;
  try {
    const res = await listMerchant(queryParams);
    merchantList.value = res.rows;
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

function handleAdd() {
  form.value = { code: '', username: '', name: '', contact: '', phone: '', remark: '', password: '' };
  dialog.title = '新建商家';
  dialog.visible = true;
}

function handleUpdate(row: MerchantVO) {
  form.value = { id: row.id, code: row.code, username: row.username, name: row.name, contact: row.contact, phone: row.phone, remark: row.remark };
  dialog.title = '编辑商家';
  dialog.visible = true;
}

async function submitForm() {
  await formRef.value?.validate();
  submitting.value = true;
  try {
    if (form.value.id) {
      await updateMerchant(form.value);
      ElMessage.success('保存成功');
    } else {
      const { data } = await addMerchant(form.value);
      ElMessage.success(`创建成功，老板账号：${data}`);
    }
    dialog.visible = false;
    getList();
  } finally {
    submitting.value = false;
  }
}

async function handleStatus(row: MerchantVO, status: string) {
  const action = status === '1' ? '停用' : '启用';
  await ElMessageBox.confirm(
    status === '1' ? `停用后该商家及其名下门店、店员均不可登录，历史数据保留。确认停用「${row.name}」？` : `确认启用「${row.name}」？`,
    `${action}确认`,
    { type: 'warning' }
  );
  await changeMerchantStatus(row.id, status);
  ElMessage.success(`${action}成功`);
  getList();
}

async function handleResetPwd(row: MerchantVO) {
  const { value } = await ElMessageBox.prompt(`为「${row.name}」设置新密码`, '重置密码', {
    inputType: 'password',
    inputPlaceholder: '请输入新密码',
    inputValidator: (v: string) => (v && v.length >= 6 ? true : '密码至少 6 位')
  });
  await resetMerchantPassword(row.id, value);
  ElMessage.success('密码已重置');
}

onMounted(getList);
</script>
