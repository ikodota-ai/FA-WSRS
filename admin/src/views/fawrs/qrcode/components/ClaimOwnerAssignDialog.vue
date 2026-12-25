<template>
  <el-dialog v-model="visible" :title="reportOrderNo ? '按销售单整单改派' : '补录 / 改派领奖归属'" width="520px" append-to-body destroy-on-close>
    <el-form label-width="110px">
      <el-form-item label="销售单号" v-if="reportOrderNo">
        <span class="order-no">{{ reportOrderNo }}</span>
      </el-form-item>
      <el-form-item label="归属员工" required>
        <el-select v-model="salespersonId" placeholder="选择本门店在岗员工" filterable style="width: 100%" :loading="loadingStaff">
          <el-option v-for="staff in staffOptions" :key="staff.id" :label="staff.name" :value="staff.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="改派原因" required>
        <el-input v-model="reason" type="textarea" :rows="3" maxlength="255" show-word-limit placeholder="请说明补录或改派原因，审计记录会保留" />
      </el-form-item>
      <el-alert
        type="warning"
        :closable="false"
        title="仅已上报且尚未创建任何支付单的溯源码可改派；整批校验失败时不会更新部分码。"
      />
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="submit">确认改派</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { listSalesperson } from '@/api/fawrs/store';
import { reassignClaimOwner } from '@/api/fawrs/qrcodeRecord';
import type { SalespersonVO } from '@/api/fawrs/types';

const props = defineProps<{
  modelValue: boolean;
  storeId?: number;
  codeId?: number;
  reportOrderNo?: string;
  currentSalespersonId?: number;
}>();

const emit = defineEmits<{
  'update:modelValue': [value: boolean];
  assigned: [count: number];
}>();

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value)
});
const loadingStaff = ref(false);
const submitting = ref(false);
const staffOptions = ref<SalespersonVO[]>([]);
const salespersonId = ref<number>();
const reason = ref('');

watch(
  () => props.modelValue,
  async (opened) => {
    if (!opened) return;
    salespersonId.value = props.currentSalespersonId;
    reason.value = '';
    staffOptions.value = [];
    if (!props.storeId) {
      ElMessage.error('缺少门店信息，无法选择归属员工');
      return;
    }
    loadingStaff.value = true;
    try {
      const res: any = await listSalesperson(props.storeId);
      staffOptions.value = (res.data || []).filter((staff: SalespersonVO) => staff.status === '0');
    } finally {
      loadingStaff.value = false;
    }
  }
);

async function submit() {
  if (!salespersonId.value) {
    ElMessage.warning('请选择归属员工');
    return;
  }
  if (!reason.value.trim()) {
    ElMessage.warning('请填写改派原因');
    return;
  }
  if (!props.codeId && !props.reportOrderNo) {
    ElMessage.error('缺少溯源码或销售单范围');
    return;
  }
  submitting.value = true;
  try {
    const res: any = await reassignClaimOwner({
      codeIds: props.codeId ? [props.codeId] : undefined,
      reportOrderNo: props.reportOrderNo,
      claimSalespersonId: salespersonId.value,
      reason: reason.value.trim()
    });
    const count = Number(res.data || 0);
    ElMessage.success(`已更新 ${count} 枚溯源码的领奖归属`);
    visible.value = false;
    emit('assigned', count);
  } finally {
    submitting.value = false;
  }
}
</script>

<style scoped>
.order-no {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-weight: 600;
}
</style>
