<template>
  <div class="p-2">
    <el-card shadow="hover" class="mb-[10px]">
      <el-form :model="queryParams" :inline="true">
        <el-form-item label="关键词">
          <el-input v-model="queryParams.keyword" placeholder="仓库编码/名称" clearable @keyup.enter="handleQuery" />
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
            <el-button v-hasPermi="['fawrs:warehouse:add']" type="primary" plain icon="Plus" @click="handleAdd"> 新建仓库 </el-button>
          </el-col>
        </el-row>
      </template>
      <el-alert
        type="info"
        :closable="false"
        class="mb-[12px]"
        title="仓库为企业直营组织，不归属商家，也不生成门店登录账号或店员佣金。新建后请在子账号数据范围中授权。"
      />
      <el-table v-loading="loading" :data="warehouseList">
        <el-table-column label="编码" prop="code" width="130" />
        <el-table-column label="仓库名称" prop="name" min-width="150" show-overflow-tooltip />
        <el-table-column label="联系人" min-width="130" show-overflow-tooltip>
          <template #default="scope">
            {{ scope.row.contactName || '—' }}
            <span v-if="scope.row.contactPhone" class="text-gray-500">{{ scope.row.contactPhone }}</span>
          </template>
        </el-table-column>
        <el-table-column label="所在地区" min-width="180" show-overflow-tooltip>
          <template #default="scope">
            {{ [scope.row.province, scope.row.city, scope.row.district].filter(Boolean).join(' ') || '—' }}
          </template>
        </el-table-column>
        <el-table-column label="详细地址" prop="address" min-width="180" show-overflow-tooltip />
        <el-table-column label="状态" width="90" align="center">
          <template #default="scope">
            <el-tag :type="scope.row.status === '0' ? 'success' : 'danger'">
              {{ scope.row.status === '0' ? '正常' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" prop="createTime" width="170" />
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="scope">
            <el-button v-hasPermi="['fawrs:warehouse:edit']" link type="primary" icon="Edit" @click="handleUpdate(scope.row)"> 编辑 </el-button>
            <el-button
              v-hasPermi="['fawrs:warehouse:edit']"
              link
              :type="scope.row.status === '0' ? 'danger' : 'success'"
              @click="handleStatus(scope.row)"
            >
              {{ scope.row.status === '0' ? '停用' : '启用' }}
            </el-button>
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
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="仓库编码" prop="code">
          <el-input v-model="form.code" :disabled="!!form.id" placeholder="全局唯一，如 WH001" maxlength="32" />
        </el-form-item>
        <el-form-item label="仓库名称" prop="name">
          <el-input v-model="form.name" placeholder="如：杭州直发仓" maxlength="128" />
        </el-form-item>
        <el-form-item label="联系人" prop="contactName">
          <el-input v-model="form.contactName" maxlength="64" />
        </el-form-item>
        <el-form-item label="联系电话" prop="contactPhone">
          <el-input v-model="form.contactPhone" maxlength="32" />
        </el-form-item>
        <el-form-item label="省" prop="province">
          <el-input v-model="form.province" maxlength="32" />
        </el-form-item>
        <el-form-item label="市" prop="city">
          <el-input v-model="form.city" maxlength="32" />
        </el-form-item>
        <el-form-item label="区县" prop="district">
          <el-input v-model="form.district" maxlength="32" />
        </el-form-item>
        <el-form-item label="详细地址" prop="address">
          <el-input v-model="form.address" type="textarea" :rows="2" maxlength="255" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsWarehouse" lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus';
import { addWarehouse, changeWarehouseStatus, listWarehouse, updateWarehouse } from '@/api/fawrs/warehouse';
import { WarehouseForm, WarehouseVO } from '@/api/fawrs/warehouseTypes';

const loading = ref(false);
const submitting = ref(false);
const warehouseList = ref<WarehouseVO[]>([]);
const total = ref(0);
const formRef = ref<FormInstance>();
const queryParams = reactive({ pageNum: 1, pageSize: 10, keyword: '', status: '' });
const dialog = reactive({ visible: false, title: '' });
const form = ref<WarehouseForm>(emptyForm());

const rules: FormRules = {
  code: [{ required: true, message: '仓库编码不能为空', trigger: 'blur' }],
  name: [{ required: true, message: '仓库名称不能为空', trigger: 'blur' }]
};

function emptyForm(): WarehouseForm {
  return {
    code: '',
    name: '',
    contactName: '',
    contactPhone: '',
    province: '',
    city: '',
    district: '',
    address: ''
  };
}

async function getList() {
  loading.value = true;
  try {
    const res: any = await listWarehouse(queryParams);
    warehouseList.value = res.rows || [];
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
  queryParams.keyword = '';
  queryParams.status = '';
  handleQuery();
}

function handleAdd() {
  form.value = emptyForm();
  dialog.title = '新建仓库';
  dialog.visible = true;
}

function handleUpdate(row: WarehouseVO) {
  form.value = {
    id: row.id,
    code: row.code,
    name: row.name,
    contactName: row.contactName || '',
    contactPhone: row.contactPhone || '',
    province: row.province || '',
    city: row.city || '',
    district: row.district || '',
    address: row.address || ''
  };
  dialog.title = '编辑仓库';
  dialog.visible = true;
}

async function submitForm() {
  await formRef.value?.validate();
  submitting.value = true;
  try {
    if (form.value.id) {
      await updateWarehouse(form.value);
      ElMessage.success('仓库已更新');
    } else {
      await addWarehouse(form.value);
      ElMessage.success('仓库已创建，请在子账号数据范围中授权');
    }
    dialog.visible = false;
    getList();
  } finally {
    submitting.value = false;
  }
}

async function handleStatus(row: WarehouseVO) {
  const nextStatus = row.status === '0' ? '1' : '0';
  await ElMessageBox.confirm(`确认${nextStatus === '1' ? '停用' : '启用'}仓库「${row.name}」？`, '提示', {
    type: 'warning'
  });
  await changeWarehouseStatus(row.id, nextStatus);
  ElMessage.success('操作成功');
  getList();
}

onMounted(getList);
</script>
