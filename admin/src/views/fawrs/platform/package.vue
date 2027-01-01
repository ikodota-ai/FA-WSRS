<template>
  <div class="p-2">
    <el-card shadow="hover">
      <template #header>
        <div class="card-head">
          <div>
            <span class="font-semibold">按件充值档位</span>
            <span class="ml-2 text-xs text-gray-500">ITEM 企业按销售件数扣费，退货按规则返件。</span>
          </div>
          <el-button type="primary" icon="Plus" @click="openEdit(null)">新增档位</el-button>
        </div>
      </template>
      <el-table v-loading="loading" :data="rows" stripe size="small">
        <el-table-column prop="sort" label="排序" width="70" />
        <el-table-column prop="name" label="档位名称" min-width="130" />
        <el-table-column prop="buyQty" label="购买件数" width="100" />
        <el-table-column prop="giftQty" label="赠送件数" width="100" />
        <el-table-column prop="price" label="售价(元)" width="100" />
        <el-table-column prop="status" label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === '0' ? 'success' : 'info'" size="small">{{ row.status === '0' ? '上架中' : '已下架' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="row.status === '0'" link type="warning" size="small" @click="toggle(row, '1')">下架</el-button>
            <el-button v-else link type="success" size="small" @click="toggle(row, '0')">上架</el-button>
          </template>
        </el-table-column>
      </el-table>
      <pagination v-model:page="query.pageNum" v-model:limit="query.pageSize" :total="total" @pagination="loadList" />
    </el-card>

    <el-dialog v-model="dialog" :title="form.id ? '编辑档位' : '新增档位'" width="440px">
      <el-form label-width="100px">
        <el-form-item label="名称" required>
          <el-input v-model="form.name" />
        </el-form-item>
        <el-form-item label="购买件数" required>
          <el-input-number v-model="form.buyQty" :min="1" />
        </el-form-item>
        <el-form-item label="赠送件数">
          <el-input-number v-model="form.giftQty" :min="0" />
        </el-form-item>
        <el-form-item label="售价(元)" required>
          <el-input-number v-model="form.price" :min="0.01" :precision="2" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsPlatformPackage" lang="ts">
import { onMounted, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { addPackage, changePackageStatus, editPackage, getPackagePage } from '@/api/fawrs/platform';

const rows = ref<any[]>([]);
const total = ref(0);
const loading = ref(false);
const query = ref({ pageNum: 1, pageSize: 10 });
const dialog = ref(false);
const saving = ref(false);
const form = ref<any>({});

async function loadList() {
  loading.value = true;
  try {
    const { rows: list, total: count } = await getPackagePage(query.value);
    rows.value = list;
    total.value = count;
  } finally {
    loading.value = false;
  }
}

function openEdit(row: any) {
  form.value = row ? { ...row } : { name: '', buyQty: 1000, giftQty: 0, price: 50, sort: 0 };
  dialog.value = true;
}

async function save() {
  saving.value = true;
  try {
    if (form.value.id) {
      await editPackage(form.value);
    } else {
      await addPackage(form.value);
    }
    ElMessage.success('已保存');
    dialog.value = false;
    loadList();
  } finally {
    saving.value = false;
  }
}

async function toggle(row: any, status: string) {
  await changePackageStatus(row.id, status);
  ElMessage.success(status === '1' ? '已下架' : '已上架');
  loadList();
}

onMounted(loadList);
</script>

<style scoped>
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
