<template>
  <div class="p-2">
    <el-card shadow="hover" class="mb-[10px]">
      <el-form :model="queryParams" :inline="true">
        <el-form-item label="退货单号">
          <el-input v-model="queryParams.returnNo" clearable placeholder="退货单号" @keyup.enter="handleQuery" />
        </el-form-item>
        <el-form-item label="销售单号">
          <el-input v-model="queryParams.orderNo" clearable placeholder="原销售单号" @keyup.enter="handleQuery" />
        </el-form-item>
        <el-form-item label="溯源码">
          <el-input v-model="queryParams.codeValue" clearable placeholder="完整码值" @keyup.enter="handleQuery" />
        </el-form-item>
        <el-form-item label="门店">
          <el-select v-model="queryParams.storeId" clearable filterable placeholder="全部门店" style="width: 170px">
            <el-option v-for="store in storeOptions" :key="store.id" :label="store.name" :value="store.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="渠道">
          <el-select v-model="queryParams.businessChannel" clearable placeholder="全部渠道" style="width: 140px">
            <el-option label="门店销售" value="STORE" />
            <el-option label="仓库发货" value="WAREHOUSE" />
            <el-option label="商城销售" value="MALL" />
          </el-select>
        </el-form-item>
        <el-form-item label="奖励结果">
          <el-select v-model="queryParams.rewardOutcome" clearable placeholder="全部" style="width: 140px">
            <el-option label="无奖励" value="NONE" />
            <el-option label="发放失败" value="FAILED" />
            <el-option label="已付款" value="SUCCESS" />
          </el-select>
        </el-form-item>
        <el-form-item label="退货时间">
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 240px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
          <el-button icon="Refresh" @click="resetQuery">重置</el-button>
          <el-button v-hasPermi="['fawrs:afterSale:export']" type="success" plain icon="Download" @click="handleExport">
            导出
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="hover">
      <el-table v-loading="loading" :data="rows" row-key="id" border>
        <el-table-column type="expand">
          <template #default="scope">
            <div class="code-expand">
              <el-alert
                v-if="scope.row.legacyQuantity"
                title="历史数量退货，无具体溯源码；不能据此判断单枚码的领奖或支付状态。"
                type="warning"
                :closable="false"
                class="mb-[10px]"
              />
              <el-table :data="scope.row.codes || []" size="small" border>
                <el-table-column label="溯源码" prop="uniqueValue" min-width="170" show-overflow-tooltip>
                  <template #default="codeScope">{{ codeScope.row.uniqueValue || '—' }}</template>
                </el-table-column>
                <el-table-column label="商品" min-width="190" show-overflow-tooltip>
                  <template #default="codeScope">
                    {{ codeScope.row.productName || '—' }}
                    <span class="sub-text">{{ codeScope.row.colorName }} / {{ codeScope.row.sizeName }}</span>
                  </template>
                </el-table-column>
                <el-table-column label="周期" width="70" align="center">
                  <template #default="codeScope">{{ codeScope.row.cycleNo || '—' }}</template>
                </el-table-column>
                <el-table-column label="上报店员" prop="reportSalespersonName" width="110">
                  <template #default="codeScope">{{ codeScope.row.reportSalespersonName || '—' }}</template>
                </el-table-column>
                <el-table-column label="周期状态" width="90" align="center">
                  <template #default="codeScope">{{ cycleStatusText(codeScope.row.cycleStatus) }}</template>
                </el-table-column>
                <el-table-column label="奖励" width="90" align="center">
                  <template #default="codeScope">
                    <el-tag :type="codeScope.row.rewardOutcome === 'SUCCESS' ? 'success' : 'info'" effect="plain">
                      {{ rewardText(codeScope.row.rewardOutcome) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="支付单号" prop="paymentOrderNo" min-width="170" show-overflow-tooltip>
                  <template #default="codeScope">{{ codeScope.row.paymentOrderNo || '—' }}</template>
                </el-table-column>
                <el-table-column label="退货时间" prop="returnTime" width="165">
                  <template #default="codeScope">{{ codeScope.row.returnTime || '—' }}</template>
                </el-table-column>
                <el-table-column label="操作" width="110" align="center" fixed="right">
                  <template #default="codeScope">
                    <el-button
                      v-if="codeScope.row.reactivatable"
                      v-hasPermi="['fawrs:afterSale:handle']"
                      link
                      type="warning"
                      @click="openReactivate(codeScope.row)"
                    >
                      重新激活
                    </el-button>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="退货单号" prop="returnNo" width="180" />
        <el-table-column label="原销售单" prop="orderNo" width="180" />
        <el-table-column label="商家" min-width="120" show-overflow-tooltip>
          <template #default="scope">{{ warehouseMerchantLabel(scope.row) }}</template>
        </el-table-column>
        <el-table-column label="门店/仓库" prop="storeName" min-width="130" show-overflow-tooltip />
        <el-table-column label="渠道" width="105" align="center">
          <template #default="scope">{{ warehouseChannelLabel(scope.row.businessChannel) }}</template>
        </el-table-column>
        <el-table-column label="退货操作人" prop="operatorName" width="110" show-overflow-tooltip>
          <template #default="scope">{{ scope.row.operatorName || '—' }}</template>
        </el-table-column>
        <el-table-column label="类型" width="90" align="center">
          <template #default="scope">
            <el-tag :type="scope.row.type === 'void' ? 'danger' : 'warning'" effect="plain">
              {{ scope.row.type === 'void' ? '整单作废' : '部分退货' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="件数" prop="totalQty" width="70" align="right" />
        <el-table-column label="金额" prop="totalAmount" width="100" align="right" />
        <el-table-column label="码记录" width="90" align="center">
          <template #default="scope">
            <span v-if="scope.row.legacyQuantity" class="legacy-text">数量退货</span>
            <span v-else>{{ scope.row.codeCount }} 枚</span>
          </template>
        </el-table-column>
        <el-table-column label="退货时间" prop="createTime" width="170" />
        <el-table-column label="操作" width="100" align="center" fixed="right">
          <template #default="scope">
            <el-button link type="primary" icon="View" @click="openTimeline(scope.row)">时间线</el-button>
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

    <el-drawer v-model="timeline.visible" title="售后时间线" size="620px">
      <div v-loading="timeline.loading">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="退货单号">{{ timeline.order?.returnNo }}</el-descriptions-item>
          <el-descriptions-item label="原销售单">{{ timeline.order?.orderNo }}</el-descriptions-item>
          <el-descriptions-item label="商家">{{ timeline.order?.merchantName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="门店">{{ timeline.order?.storeName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="渠道">{{ warehouseChannelLabel(timeline.order?.businessChannel) }}</el-descriptions-item>
          <el-descriptions-item label="退货操作人">{{ timeline.order?.operatorName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="退货件数">{{ timeline.order?.totalQty }}</el-descriptions-item>
          <el-descriptions-item label="退货金额">¥{{ timeline.order?.totalAmount }}</el-descriptions-item>
          <el-descriptions-item label="原因" :span="2">{{ timeline.order?.reason || '—' }}</el-descriptions-item>
        </el-descriptions>
        <el-alert
          v-if="timeline.legacyQuantity"
          title="此单为历史数量退货，未记录具体溯源码；以下仅展示退货单信息。"
          type="warning"
          :closable="false"
          class="mt-[14px]"
        />
        <el-timeline class="mt-[20px]">
          <el-timeline-item
            v-for="(event, index) in timeline.events"
            :key="index"
            :timestamp="event.time"
            :type="event.type"
          >
            <div class="event-title">{{ event.title }}</div>
            <div class="event-detail">{{ event.detail }}</div>
          </el-timeline-item>
        </el-timeline>
      </div>
    </el-drawer>

    <el-dialog v-model="reactivate.visible" title="历史异常码重新激活" width="480px">
      <el-alert
        title="仅适用于已领奖且已退货的历史异常码。激活后码恢复为未上报，旧支付与领取记录仍保留。"
        type="warning"
        :closable="false"
        class="mb-[14px]"
      />
      <el-form label-width="80px">
        <el-form-item label="溯源码">{{ reactivate.code?.uniqueValue }}</el-form-item>
        <el-form-item label="原因" required>
          <el-input v-model="reactivate.reason" type="textarea" :rows="4" maxlength="500" show-word-limit placeholder="请填写核实原因（至少 5 个字符）" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="reactivate.visible = false">取消</el-button>
        <el-button type="warning" :loading="reactivate.submitting" @click="submitReactivate">确认激活</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="FawrsAfterSale" lang="ts">
import { getCurrentInstance, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  getAfterSale,
  listAfterSale,
  reactivateAfterSaleCode,
  type AfterSaleCodeVO,
  type AfterSaleOrderVO,
  type AfterSaleQuery
} from '@/api/fawrs/afterSale';
import { listStore } from '@/api/fawrs/store';
import type { StoreVO } from '@/api/fawrs/types';
import { buildAfterSaleQuery, cycleStatusText, rewardText } from './afterSaleUtils';

const { proxy } = getCurrentInstance() as any;
const loading = ref(false);
const rows = ref<AfterSaleOrderVO[]>([]);
const total = ref(0);
const storeOptions = ref<StoreVO[]>([]);
const dateRange = ref<[string, string] | null>(null);
const queryParams = reactive<AfterSaleQuery>({
  pageNum: 1,
  pageSize: 10,
  returnNo: '',
  orderNo: '',
  codeValue: '',
  storeId: undefined,
  rewardOutcome: '',
  businessChannel: '',
  startDate: undefined,
  endDate: undefined
});

const timeline = reactive<{
  visible: boolean;
  loading: boolean;
  order?: AfterSaleOrderVO;
  legacyQuantity: boolean;
  events: Array<{ time: string; title: string; detail: string; type: 'primary' | 'success' | 'warning' | 'danger' | 'info' }>;
}>({ visible: false, loading: false, order: undefined, legacyQuantity: false, events: [] });

const reactivate = reactive<{ visible: boolean; submitting: boolean; code?: AfterSaleCodeVO; reason: string }>({
  visible: false,
  submitting: false,
  code: undefined,
  reason: ''
});

async function getList() {
  loading.value = true;
  try {
    const params = buildAfterSaleQuery({
      ...queryParams,
      startDate: dateRange.value?.[0],
      endDate: dateRange.value?.[1]
    });
    const res: any = await listAfterSale(params);
    rows.value = res.rows || [];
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
  queryParams.returnNo = '';
  queryParams.orderNo = '';
  queryParams.codeValue = '';
  queryParams.storeId = undefined;
  queryParams.rewardOutcome = '';
  queryParams.businessChannel = '';
  dateRange.value = null;
  handleQuery();
}

function handleExport() {
  const params = buildAfterSaleQuery({
    returnNo: queryParams.returnNo,
    orderNo: queryParams.orderNo,
    codeValue: queryParams.codeValue,
    storeId: queryParams.storeId,
    rewardOutcome: queryParams.rewardOutcome,
    businessChannel: queryParams.businessChannel,
    startDate: dateRange.value?.[0],
    endDate: dateRange.value?.[1]
  });
  proxy?.download('fawrs/after-sale/export', params, `售后明细_${dateRange.value?.[0] || '全部'}.xlsx`);
}

async function openTimeline(row: AfterSaleOrderVO) {
  timeline.visible = true;
  timeline.loading = true;
  timeline.order = row;
  timeline.legacyQuantity = row.legacyQuantity;
  timeline.events = [];
  try {
    const res = await getAfterSale(row.id);
    const data = res.data || {};
    timeline.order = data.order || row;
    timeline.legacyQuantity = Boolean(data.legacyQuantity);
    const events: typeof timeline.events = [];
    for (const code of data.codes || []) {
      if (code.reportTime) {
        events.push({
          time: code.reportTime,
          title: `销售上报 · ${code.uniqueValue || '历史码'}`,
          detail: `周期 ${code.cycleNo || '-'}；上报店员：${code.reportSalespersonName || '-'}`,
          type: 'primary'
        });
      }
      if (code.paymentSuccessTime) {
        events.push({
          time: code.paymentSuccessTime,
          title: `奖励付款成功 · ${code.uniqueValue || ''}`,
          detail: `支付单号：${code.paymentOrderNo || '-'}`,
          type: 'success'
        });
      }
      if (code.returnTime && !code.legacyQuantity) {
        events.push({
          time: code.returnTime,
          title: `溯源码退货 · ${code.uniqueValue || ''}`,
          detail: `周期 ${code.cycleNo || '-'}；奖励结果：${rewardText(code.rewardOutcome)}`,
          type: 'warning'
        });
      }
    }
    events.push({
      time: row.createTime,
      title: '退货单创建',
      detail: `${row.returnNo}；${row.totalQty} 件；原因：${row.reason || '未填写'}`,
      type: 'danger'
    });
    for (const operation of data.operations || []) {
      events.push({
        time: operation.createTime,
        title: '人工重新激活',
        detail: `${operation.operatorName || '-'}：${operation.reason}`,
        type: 'warning'
      });
    }
    timeline.events = events
      .filter((event) => event.time)
      .sort((left, right) => String(left.time).localeCompare(String(right.time)));
  } finally {
    timeline.loading = false;
  }
}

function openReactivate(code: AfterSaleCodeVO) {
  reactivate.code = code;
  reactivate.reason = '';
  reactivate.visible = true;
}

async function submitReactivate() {
  if (!reactivate.code?.codeId) return;
  if (reactivate.reason.trim().length < 5) {
    ElMessage.warning('请填写至少 5 个字符的激活原因');
    return;
  }
  await ElMessageBox.confirm('确认将该历史异常码恢复为未上报？旧奖励记录不会删除。', '二次确认', { type: 'warning' });
  reactivate.submitting = true;
  try {
    await reactivateAfterSaleCode({ codeId: reactivate.code.codeId, reason: reactivate.reason.trim() });
    ElMessage.success('已重新激活');
    reactivate.visible = false;
    await getList();
  } finally {
    reactivate.submitting = false;
  }
}

onMounted(async () => {
  getList();
  const res: any = await listStore({ pageNum: 1, pageSize: 200 });
  storeOptions.value = res.rows || [];
});
</script>

<style scoped>
.code-expand {
  padding: 12px 20px;
  background: #fafbfc;
}
.sub-text {
  margin-left: 6px;
  color: #909399;
  font-size: 12px;
}
.legacy-text {
  color: #b96a1b;
  font-size: 12px;
}
.event-title {
  font-weight: 600;
  color: #303133;
}
.event-detail {
  margin-top: 4px;
  color: #909399;
  font-size: 13px;
}
</style>
import { warehouseChannelLabel, warehouseMerchantLabel } from '../warehouse/warehouseUtils';
