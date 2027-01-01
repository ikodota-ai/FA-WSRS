<template>
  <el-dialog v-model="visible" :title="form.id ? '编辑服务价格' : '新增服务价格'" width="480px" append-to-body>
    <el-form :model="form" label-width="100px">
      <el-form-item label="套餐名称" required>
        <el-input v-model="form.name" placeholder="如：包月、包年" maxlength="64" />
      </el-form-item>
      <el-form-item label="服务月数" required>
        <el-input-number v-model="form.months" :min="1" :max="120" />
      </el-form-item>
      <el-form-item label="售价（元）" required>
        <el-input-number v-model="form.price" :min="0.01" :precision="2" :step="100" />
      </el-form-item>
      <el-form-item label="排序">
        <el-input-number v-model="form.sort" :min="0" :max="9999" />
      </el-form-item>
      <el-form-item label="状态">
        <el-radio-group v-model="form.status">
          <el-radio-button value="0">上架</el-radio-button>
          <el-radio-button value="1">下架</el-radio-button>
        </el-radio-group>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { addServicePlan, updateServicePlan } from '@/api/fawrs/subscription';

const visible = defineModel<boolean>('visible', { default: false });
const props = defineProps<{ plan?: any }>();
const emit = defineEmits<{ saved: [] }>();
const saving = ref(false);
const form = reactive<any>({ id: null, name: '', months: 1, price: 0.01, sort: 0, status: '0' });

watch(visible, (open) => {
  if (!open) return;
  Object.assign(form, props.plan || { id: null, name: '', months: 1, price: 0.01, sort: 0, status: '0' });
});

async function submit() {
  if (!form.name?.trim()) {
    ElMessage.warning('请输入套餐名称');
    return;
  }
  saving.value = true;
  try {
    if (form.id) await updateServicePlan({ ...form });
    else await addServicePlan({ ...form });
    ElMessage.success('保存成功');
    visible.value = false;
    emit('saved');
  } finally {
    saving.value = false;
  }
}
</script>
