<template>
  <el-drawer v-model="visible" title="码档案" size="760px" append-to-body destroy-on-close>
    <div v-loading="loading" class="detail-body">
      <template v-if="detail">
        <section class="code-hero">
          <div>
            <div class="hero-label">溯源码</div>
            <div class="hero-code">{{ detail.code.traceCode || '未生成' }}</div>
            <div class="hero-label hero-item-label">单件码</div>
            <div class="hero-code hero-item-code">{{ detail.code.itemCode || '未生成' }}</div>
          </div>
          <div class="hero-actions">
            <el-tag v-if="detail.code.traceCode" :type="displayStatusType(detail.code.displayStatus)">
              {{ detail.code.displayStatusText || codeStatusText(detail.code.status) }}
            </el-tag>
            <el-button v-if="detail.code.traceCode" size="small" icon="CopyDocument" @click="copyCode(detail.code.traceCode, '溯源码')"
              >复制溯源码</el-button
            >
            <el-button v-if="detail.code.itemCode" size="small" icon="CopyDocument" @click="copyCode(detail.code.itemCode!, '单件码')"
              >复制单件码</el-button
            >
          </div>
        </section>

        <el-divider content-position="left">商品与吊牌快照</el-divider>
        <el-descriptions :column="3" border size="small">
          <el-descriptions-item label="品牌">{{ product.brand || '-' }}</el-descriptions-item>
          <el-descriptions-item label="货号">{{ product.productCode || '-' }}</el-descriptions-item>
          <el-descriptions-item label="品名">{{ product.productName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="颜色">{{ product.colorName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="尺码">{{ product.sizeName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="吊牌价">{{ money(product.retailPrice) }}</el-descriptions-item>
          <el-descriptions-item label="厂家条码" :span="2">{{ product.barcode || detail.code.barcode || '-' }}</el-descriptions-item>
          <el-descriptions-item label="批次">{{ detail.code.batchName || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-divider content-position="left">上报门店与销售单</el-divider>
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="商家">{{ detail.merchant?.name || '-' }}</el-descriptions-item>
          <el-descriptions-item label="门店">{{ detail.store?.name || '-' }}</el-descriptions-item>
          <el-descriptions-item label="销售单号">{{ detail.saleOrder?.orderNo || detail.code.reportOrderNo || '-' }}</el-descriptions-item>
          <el-descriptions-item label="上报时间">{{ detail.code.reportTime || '-' }}</el-descriptions-item>
          <el-descriptions-item label="销售数量">{{ detail.saleOrder?.totalQty ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="销售金额">{{ money(detail.saleOrder?.totalAmount) }}</el-descriptions-item>
          <el-descriptions-item label="上报操作人">{{ detail.code.reportOperatorName || '历史数据未记录' }}</el-descriptions-item>
          <el-descriptions-item label="领奖归属">{{ detail.code.claimSalespersonName || '未指定' }}</el-descriptions-item>
          <el-descriptions-item label="归属来源">{{ claimOwnerSourceText(detail.code.claimOwnerSource) }}</el-descriptions-item>
          <el-descriptions-item label="归属分配时间">{{ detail.code.claimOwnerAssignedTime || '-' }}</el-descriptions-item>
          <el-descriptions-item label="退货 / 作废单号">{{ detail.code.returnOrderNo || '-' }}</el-descriptions-item>
          <el-descriptions-item label="退货标记时间" :span="2">{{ detail.code.returnTime || '-' }}</el-descriptions-item>
        </el-descriptions>
        <div class="owner-actions">
          <el-button v-if="canAssignOwner" type="primary" plain size="small" @click="assignVisible = true">补录 / 改派领奖归属</el-button>
          <span v-else-if="detail.code.status === '1' && detail.paymentOrders?.length" class="record-subtext">已创建支付单，不能再改派领奖归属。</span>
        </div>

        <el-divider content-position="left">流转时间线</el-divider>
        <el-timeline v-if="detail.timeline?.length">
          <el-timeline-item
            v-for="(event, index) in detail.timeline"
            :key="`${event.time}-${index}`"
            :timestamp="event.time"
            placement="top"
            :type="timelineType(event.event, event.title)"
          >
            <div class="timeline-title">{{ event.title }}</div>
            <div v-if="event.detail" class="timeline-detail">{{ event.detail }}</div>
          </el-timeline-item>
        </el-timeline>
        <el-empty v-else description="暂无流转记录" :image-size="64" />

        <el-divider content-position="left">加微绑定与领取记录</el-divider>
        <el-table :data="detail.claimLogs || []" border size="small" empty-text="暂无领取记录" class="mb-3">
          <el-table-column label="时间" prop="createTime" width="165" />
          <el-table-column label="外部联系人" prop="externalUserid" min-width="150" show-overflow-tooltip />
          <el-table-column label="金额" width="90" align="right">
            <template #default="scope">{{ fenToYuan(scope.row.amountFen) }}</template>
          </el-table-column>
          <el-table-column label="通道单号" prop="channelOrderNo" min-width="150" show-overflow-tooltip />
          <el-table-column label="状态" width="80">
            <template #default="scope">
              <el-tag :type="scope.row.status === '0' ? 'success' : 'danger'" size="small">
                {{ scope.row.status === '0' ? '成功' : '失败' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="失败原因" prop="failReason" min-width="140" show-overflow-tooltip />
          <el-table-column label="操作" width="92" fixed="right">
            <template #default="scope">
              <el-button v-hasPermi="['fawrs:qrcode:identity']" link type="primary" @click="openIdentity('claim', scope.row.id)"
                >完整身份</el-button
              >
            </template>
          </el-table-column>
        </el-table>

        <el-divider content-position="left">归属补录 / 改派审计</el-divider>
        <el-table :data="detail.claimOwnerLogs || []" border size="small" empty-text="暂无改派记录" class="mb-3">
          <el-table-column label="时间" prop="createTime" width="165" />
          <el-table-column label="原归属" min-width="110">
            <template #default="scope">{{ ownerName(scope.row.oldSalespersonName, scope.row.oldSalespersonId) }}</template>
          </el-table-column>
          <el-table-column label="新归属" min-width="110">
            <template #default="scope">{{ ownerName(scope.row.newSalespersonName, scope.row.newSalespersonId) }}</template>
          </el-table-column>
          <el-table-column label="原因" prop="changeReason" min-width="180" show-overflow-tooltip />
          <el-table-column label="操作人" prop="operatorName" width="110" show-overflow-tooltip />
        </el-table>
        <div v-if="detail.bindings?.length" class="binding-list">
          <span v-for="binding in detail.bindings" :key="binding.id" class="binding-chip">
            加微 {{ binding.externalUserid }} · {{ binding.createTime }}
            <el-button v-hasPermi="['fawrs:qrcode:identity']" link type="primary" @click="openIdentity('bind', binding.id)"
              >完整身份</el-button
            >
          </span>
        </div>

        <el-divider content-position="left">发放单</el-divider>
        <el-table v-if="detail.paymentOrders?.length" :data="detail.paymentOrders" border size="small">
          <el-table-column label="商户单号" prop="mchBillNo" min-width="170" show-overflow-tooltip />
          <el-table-column label="金额" width="90" align="right">
            <template #default="scope">{{ fenToYuan(scope.row.amountFen) }}</template>
          </el-table-column>
          <el-table-column label="状态" width="112">
            <template #default="scope">
              <el-tag :type="paymentStatusType(scope.row.status)" size="small">
                {{ scope.row.statusText || paymentStatusText(scope.row.status) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="通道单号 / 失败原因" min-width="160" show-overflow-tooltip>
            <template #default="scope">
              <div>{{ scope.row.channelOrderNo || '-' }}</div>
              <div class="record-subtext">{{ scope.row.failReason || '-' }}</div>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="158" fixed="right">
            <template #default="scope">
              <el-button
                v-if="!paymentTerminal(scope.row.status)"
                v-hasPermi="['fawrs:qrcode:edit']"
                link
                type="primary"
                :loading="syncingPaymentId === scope.row.id"
                @click="syncPayment(scope.row)"
              >
                同步结果
              </el-button>
              <span v-else>-</span>
              <el-button v-hasPermi="['fawrs:qrcode:identity']" link type="primary" @click="openIdentity('payment', scope.row.id)"
                >完整身份</el-button
              >
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else description="暂无发放单" :image-size="56" />

        <el-collapse class="raw-records">
          <el-collapse-item title="顾客定位记录" name="locations">
            <el-table :data="detail.locationRecords || []" border size="small" empty-text="暂无定位记录">
              <el-table-column label="时间" prop="createTime" width="165" />
              <el-table-column label="状态" width="105">
                <template #default="scope">
                  <el-tag size="small" :type="locationStatusType(scope.row.status)">
                    {{ locationStatusText(scope.row.status) }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="粗略坐标 / 精度" min-width="190">
                <template #default="scope">{{ locationText(scope.row) }}</template>
              </el-table-column>
              <el-table-column label="周期" prop="cycleId" width="80" />
              <el-table-column label="失败原因" prop="failReason" min-width="150" show-overflow-tooltip>
                <template #default="scope">{{ scope.row.failReason || '-' }}</template>
              </el-table-column>
              <el-table-column label="IP" prop="ip" width="130" />
              <el-table-column label="User-Agent" prop="userAgent" min-width="180" show-overflow-tooltip />
            </el-table>
          </el-collapse-item>
          <el-collapse-item title="原始扫码记录" name="scans">
            <el-table :data="detail.scanLogs || []" border size="small" empty-text="暂无扫码记录">
              <el-table-column label="时间" prop="createTime" width="165" />
              <el-table-column label="场景" prop="scene" width="110" />
              <el-table-column label="结果" prop="result" width="90" />
              <el-table-column label="原因" prop="reason" min-width="170" show-overflow-tooltip />
              <el-table-column label="IP" prop="ip" width="130" />
            </el-table>
          </el-collapse-item>
        </el-collapse>
      </template>
      <el-empty v-else-if="!loading" description="未找到码档案" />
    </div>
    <ClaimOwnerAssignDialog
      v-model="assignVisible"
      :store-id="detail?.code.storeId"
      :code-id="detail?.code.id"
      :current-salesperson-id="detail?.code.claimSalespersonId"
      @assigned="handleOwnerAssigned"
    />
    <CustomerIdentityDialog v-model="identityVisible" :type="identityType" :record-id="identityRecordId" />
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { getCodeRecord, QrcodeCodeDetail, QrcodeIdentityType, QrcodeLocationRecord, QrcodePaymentRecord, syncPaymentRecord } from '@/api/fawrs/qrcodeRecord';
import { checkPermi } from '@/utils/permission';
import ClaimOwnerAssignDialog from './ClaimOwnerAssignDialog.vue';
import CustomerIdentityDialog from './CustomerIdentityDialog.vue';
import { canEditClaimOwner, claimOwnerSourceText } from '../claimOwnerFormat';

const props = defineProps<{ modelValue: boolean; codeId?: number }>();
const emit = defineEmits<{
  'update:modelValue': [value: boolean];
  changed: [];
}>();
const loading = ref(false);
const syncingPaymentId = ref<number>();
const detail = ref<QrcodeCodeDetail>();
const identityVisible = ref(false);
const identityType = ref<QrcodeIdentityType>('claim');
const identityRecordId = ref<number>();
const assignVisible = ref(false);

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value)
});

const product = computed<Record<string, any>>(() => detail.value?.product || {});
const canAssignOwner = computed(() => canEditClaimOwner(detail.value, checkPermi(['fawrs:qrcode:claimOwner:edit'])));

watch([() => props.modelValue, () => props.codeId], ([opened, codeId]) => {
  if (opened && codeId) loadDetail(codeId);
});

async function loadDetail(codeId: number) {
  loading.value = true;
  detail.value = undefined;
  try {
    const res: any = await getCodeRecord(codeId);
    detail.value = res.data;
  } finally {
    loading.value = false;
  }
}

async function copyCode(value: string, label: string) {
  try {
    await navigator.clipboard.writeText(value);
    ElMessage.success(`${label}已复制`);
  } catch {
    ElMessage.warning(`浏览器未允许复制，请手动选择${label}`);
  }
}

function openIdentity(type: QrcodeIdentityType, recordId: number) {
  identityType.value = type;
  identityRecordId.value = recordId;
  identityVisible.value = true;
}

async function syncPayment(payment: QrcodePaymentRecord) {
  syncingPaymentId.value = payment.id;
  try {
    const res: any = await syncPaymentRecord(payment.id);
    ElMessage.success(`同步完成：${res.data?.statusText || paymentStatusText(res.data?.status)}`);
    if (props.codeId) {
      await loadDetail(props.codeId);
    }
    emit('changed');
  } finally {
    syncingPaymentId.value = undefined;
  }
}

async function handleOwnerAssigned() {
  if (props.codeId) await loadDetail(props.codeId);
  emit('changed');
}

function ownerName(name?: string, id?: number) {
  if (name) return name;
  return id ? `员工 #${id}` : '未指定';
}

function paymentTerminal(status: string) {
  return status === 'SUCCESS' || status === 'FAILED';
}

function paymentStatusText(status: string) {
  return { SUCCESS: '已发放', FAILED: '发放失败', PROCESSING: '发放中', UNKNOWN: '结果待确认' }[status] || status;
}

function paymentStatusType(status: string) {
  if (status === 'SUCCESS') return 'success';
  if (status === 'FAILED') return 'danger';
  if (status === 'PROCESSING') return 'primary';
  return 'warning';
}

function codeStatusText(status: string) {
  return { '0': '未上报', '1': '已上报', '2': '已领奖' }[status] || status;
}

function codeStatusType(status: string) {
  return { '0': 'info', '1': 'success', '2': 'warning' }[status] as any;
}

function displayStatusType(status?: string) {
  return { WAIT_REPORT: 'info', RETURNED: 'danger', WAIT_CLAIM: 'success', CLAIMING: 'warning', CLAIMED: 'warning', CLAIMED_RETURNED: 'info' }[
    status || ''
  ] as any;
}

function timelineType(event: string, title: string) {
  if (title.includes('异常')) return 'danger';
  return { created: 'info', scan: 'primary', reported: 'success', bind: 'primary', claimed: 'success' }[event] as any;
}

function fenToYuan(fen?: number) {
  return fen == null ? '-' : (fen / 100).toFixed(2);
}

function money(value?: any) {
  if (value == null || value === '') return '-';
  const numeric = Number(value);
  return Number.isFinite(numeric) ? `¥${numeric.toFixed(2)}` : String(value);
}

function locationStatusText(status: string) {
  const texts: Record<string, string> = {
    AUTHORIZED: '已授权',
    DENIED: '已拒绝',
    TIMEOUT: '超时',
    UNSUPPORTED: '不支持'
  };
  return texts[status] || status || '-';
}

function locationStatusType(status: string): 'success' | 'warning' | 'danger' | 'info' {
  if (status === 'AUTHORIZED') return 'success';
  if (status === 'DENIED') return 'danger';
  if (status === 'TIMEOUT') return 'warning';
  return 'info';
}

function locationText(row: QrcodeLocationRecord) {
  if (row.latitude == null || row.longitude == null) return '-';
  const accuracy = row.accuracyM == null ? '-' : `±${row.accuracyM}m`;
  return `${Number(row.latitude).toFixed(3)}, ${Number(row.longitude).toFixed(3)}（${accuracy}）`;
}
</script>

<style scoped>
.detail-body {
  min-height: 240px;
}

.code-hero {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 16px 18px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  background: var(--el-fill-color-lighter);
}

.hero-label {
  margin-bottom: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.hero-code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 24px;
  font-weight: 700;
  letter-spacing: 0.04em;
}

.hero-item-label {
  margin-top: 12px;
}

.hero-item-code {
  font-size: 18px;
}

.hero-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.timeline-title {
  font-weight: 600;
}

.timeline-detail {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  word-break: break-all;
}

.binding-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.binding-chip {
  padding: 4px 8px;
  border-radius: 4px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-regular);
  font-size: 12px;
}

.owner-actions {
  display: flex;
  justify-content: flex-end;
  min-height: 24px;
  margin-top: 8px;
}

.raw-records {
  margin-top: 20px;
}

.record-subtext {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
