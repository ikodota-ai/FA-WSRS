<template>
  <el-dialog v-model="visible" title="顾客完整身份" width="540px" append-to-body destroy-on-close>
    <div v-loading="loading">
      <el-alert
        v-if="identity && !identity.identitySaved"
        type="info"
        :closable="false"
        show-icon
        :title="identity.message || '未保存完整身份'"
      />
      <el-descriptions v-else-if="identity" :column="1" border size="small">
        <el-descriptions-item label="企微外部联系人 ID">
          <span class="identity-value">{{ identity.externalUserid || '-' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="昵称">{{ identity.nickname || '-' }}</el-descriptions-item>
        <el-descriptions-item label="企微备注">{{ identity.remark || '-' }}</el-descriptions-item>
        <el-descriptions-item label="接待成员">{{ identity.contactUserid || '-' }}</el-descriptions-item>
        <el-descriptions-item label="关系状态">{{ relationStatusText(identity.relationStatus) }}</el-descriptions-item>
        <el-descriptions-item label="最近识别时间">{{ identity.lastSeenTime || '-' }}</el-descriptions-item>
      </el-descriptions>
      <el-alert
        class="identity-tip"
        type="warning"
        :closable="false"
        title="完整身份属于敏感信息，本次查看已记录操作日志；导出列表仍保持脱敏。"
      />
    </div>
    <template #footer>
      <el-button @click="visible = false">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { getCustomerIdentity, QrcodeCustomerIdentity, QrcodeIdentityType } from '@/api/fawrs/qrcodeRecord';

const props = defineProps<{
  modelValue: boolean;
  type: QrcodeIdentityType;
  recordId?: number;
}>();
const emit = defineEmits<{ 'update:modelValue': [value: boolean] }>();
const loading = ref(false);
const identity = ref<QrcodeCustomerIdentity>();

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value)
});

watch(
  [() => props.modelValue, () => props.type, () => props.recordId],
  ([opened]) => {
    if (opened && props.recordId) loadIdentity();
  }
);

async function loadIdentity() {
  if (!props.recordId) return;
  loading.value = true;
  identity.value = undefined;
  try {
    const res: any = await getCustomerIdentity(props.type, props.recordId);
    identity.value = res.data;
  } finally {
    loading.value = false;
  }
}

function relationStatusText(status?: string) {
  return { ADDED: '已添加（最近回调状态）', UNKNOWN: '状态未知', LEGACY_BIND: '历史绑定记录' }[status || ''] || status || '-';
}
</script>

<style scoped>
.identity-value {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  word-break: break-all;
}

.identity-tip {
  margin-top: 14px;
}
</style>
