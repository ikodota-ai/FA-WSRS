<template>
  <el-dialog v-model="visible" title="开通 / 续费企业服务" width="540px" append-to-body>
    <el-alert
      v-if="tenant?.status === '1'"
      class="mb-3"
      type="warning"
      :closable="false"
      show-icon
      :title="tenant?.disabledReason === 'MANUAL' ? '该企业为人工停用，续费后需明确勾选恢复启用。' : '该企业当前已停用，到期停用续费后默认恢复。'"
    />
    <el-form :model="form" label-width="110px">
      <el-form-item label="企业">
        <span>{{ tenant?.companyName }}（{{ tenant?.tenantId }}）</span>
      </el-form-item>
      <el-form-item label="计费方式">
        <el-radio-group v-model="form.billingMode">
          <el-radio-button value="ITEM">按件计费</el-radio-button>
          <el-radio-button value="PERIOD">包年/包月</el-radio-button>
          <el-radio-button value="NONE">不计件</el-radio-button>
        </el-radio-group>
        <div class="form-tip">切换方式不会清空已有件数余额；以后切回按件计费仍可继续使用。</div>
      </el-form-item>
      <el-form-item label="当前到期时间">
        <span>{{ tenant?.expireTime || '长期有效' }}</span>
      </el-form-item>
      <el-form-item label="服务期限">
        <el-radio-group v-model="form.termMode">
          <el-radio-button value="keep">保持不变</el-radio-button>
          <el-radio-button value="months">按月份顺延</el-radio-button>
          <el-radio-button value="fixed">指定到期时间</el-radio-button>
        </el-radio-group>
      </el-form-item>
      <el-form-item v-if="form.termMode === 'keep'" label=" ">
        <span class="form-tip">仅变更计费方式或登记收款，不修改到期时间，也不会恢复已到期停用的企业。</span>
      </el-form-item>
      <el-form-item v-else-if="form.termMode === 'months'" label="续费月数" required>
        <el-input-number v-model="form.months" :min="1" :max="120" />
        <span class="form-tip">未到期从原到期日顺延；已过期从本次开通时间起算。</span>
      </el-form-item>
      <el-form-item v-else label="新到期时间" required>
        <el-date-picker
          v-model="form.newExpireTime"
          type="datetime"
          value-format="YYYY-MM-DD HH:mm:ss"
          placeholder="选择新的服务到期时间"
          style="width: 100%"
        />
      </el-form-item>
      <el-form-item label="收款金额（元）">
        <el-input-number v-model="form.amountYuan" :min="0" :precision="2" :step="100" />
      </el-form-item>
      <el-form-item label="收款方式">
        <el-select v-model="form.payChannel" style="width: 100%">
          <el-option label="线下银行转账" value="OFFLINE_BANK" />
          <el-option label="线下微信" value="OFFLINE_WECHAT" />
          <el-option label="线下支付宝" value="OFFLINE_ALIPAY" />
          <el-option label="其他 / 赠送" value="OTHER" />
        </el-select>
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
      </el-form-item>
      <el-form-item v-if="form.termMode !== 'keep' && tenant?.status === '1' && tenant?.disabledReason === 'MANUAL'" label="恢复启用">
        <el-checkbox v-model="form.restoreManual">确认同时解除人工停用并恢复企业访问</el-checkbox>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">确认开通 / 续费</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { renewTenant } from '@/api/fawrs/subscription';
import { buildTenantRenewCommand, type RenewTermMode } from '@/views/fawrs/subscription/subscriptionUtils';

const visible = defineModel<boolean>('visible', { default: false });
const props = defineProps<{ tenant: any }>();
const emit = defineEmits<{ saved: [] }>();
const saving = ref(false);
const form = reactive({
  billingMode: 'ITEM',
  termMode: 'keep' as RenewTermMode,
  months: 12,
  newExpireTime: '',
  amountYuan: 0,
  payChannel: 'OFFLINE_BANK',
  remark: '',
  restoreManual: false
});

watch(visible, (open) => {
  if (!open) return;
  const billingMode = props.tenant?.billingMode || 'ITEM';
  Object.assign(form, {
    billingMode,
    termMode: billingMode === 'PERIOD' ? 'months' : 'keep',
    months: 12,
    newExpireTime: '',
    amountYuan: 0,
    payChannel: 'OFFLINE_BANK',
    remark: '',
    restoreManual: false
  });
});

async function submit() {
  if (form.termMode === 'months' && (!form.months || form.months <= 0)) {
    ElMessage.warning('请输入续费月数');
    return;
  }
  if (form.termMode === 'fixed' && !form.newExpireTime) {
    ElMessage.warning('请选择新的到期时间');
    return;
  }
  saving.value = true;
  try {
    await renewTenant(props.tenant.tenantId, buildTenantRenewCommand(form));
    ElMessage.success(form.termMode === 'keep' ? '企业设置已更新' : '计费方式与服务期限已更新');
    visible.value = false;
    emit('saved');
  } finally {
    saving.value = false;
  }
}
</script>

<style scoped>
.form-tip {
  display: block;
  margin-top: 4px;
  color: #909399;
  font-size: 12px;
  line-height: 1.4;
}
</style>
