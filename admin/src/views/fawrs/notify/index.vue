<template>
  <div class="p-2">
    <el-card shadow="hover" style="margin-bottom: 12px">
      <template #header>
        <div class="card-head">
          <span>通知接收人</span>
          <el-button type="primary" plain size="small" :loading="binding" @click="doBindWx">微信绑定 openid</el-button>
        </div>
      </template>
      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="公众号 openid">{{ receiver?.notifyOpenid || '未配置' }}</el-descriptions-item>
        <el-descriptions-item label="短信手机号">{{ receiver?.notifyPhone || '未配置' }}</el-descriptions-item>
      </el-descriptions>
      <div class="tip">短信手机号由平台统一配置，如需变更请联系平台客服；未配置时将使用开户联系人手机号接收提醒。openid 可点「微信绑定 openid」生成链接，发给接收人在微信内打开即完成绑定。</div>
    </el-card>

    <el-card shadow="hover">
      <template #header>
        <div class="card-head">
          <span>通知记录</span>
          <el-button icon="Refresh" circle @click="load" />
        </div>
      </template>
      <el-form inline>
        <el-form-item label="场景">
          <el-select v-model="query.scene" clearable placeholder="全部" style="width: 130px" @change="load">
            <el-option label="余额不足" value="low_balance" />
            <el-option label="充值成功" value="recharge_success" />
            <el-option label="欠费提醒" value="arrears" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" clearable placeholder="全部" style="width: 100px" @change="load">
            <el-option label="成功" value="0" />
            <el-option label="失败" value="1" />
          </el-select>
        </el-form-item>
      </el-form>
      <el-table v-loading="loading" :data="rows" stripe size="small">
        <el-table-column prop="createTime" label="时间" width="160" />
        <el-table-column label="场景" width="100">
          <template #default="{ row }">{{ sceneName(row.scene) }}</template>
        </el-table-column>
        <el-table-column label="通道" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="row.channel === 'wechat_mp' ? 'success' : 'warning'">
              {{ row.channel === 'wechat_mp' ? '公众号' : '短信' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="target" label="触达对象" width="150" show-overflow-tooltip />
        <el-table-column label="状态" width="70">
          <template #default="{ row }">
            <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">{{ row.status === '0' ? '成功' : '失败' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="error" label="失败原因" min-width="180" show-overflow-tooltip />
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === '1'" link type="primary" size="small" :loading="row._resending" @click="doResend(row)">重发</el-button>
          </template>
        </el-table-column>
      </el-table>
      <pagination v-model:page="query.pageNum" v-model:limit="query.pageSize" :total="total" @pagination="load" />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { getNotifyPage, getNotifyReceiver, resendNotify, getOauthUrl } from '@/api/fawrs/notify';

const receiver = ref<any>(null);
const loading = ref(false);
const binding = ref(false);
const rows = ref<any[]>([]);
const total = ref(0);
const query = reactive<any>({ pageNum: 1, pageSize: 10, scene: '', status: '' });

const sceneName = (scene: string) =>
  ({ low_balance: '余额不足', recharge_success: '充值成功', arrears: '欠费提醒' } as any)[scene] || scene;

async function load() {
  loading.value = true;
  try {
    const res: any = await getNotifyPage(query);
    rows.value = res.rows || [];
    total.value = res.total || 0;
  } finally {
    loading.value = false;
  }
}

async function doResend(row: any) {
  row._resending = true;
  try {
    await resendNotify(row.id);
    ElMessage.success('重发完成');
    await load();
  } finally {
    row._resending = false;
  }
}

async function doBindWx() {
  binding.value = true;
  try {
    const res: any = await getOauthUrl();
    const url = res.data?.url || '';
    await ElMessageBox.alert(
      '把链接发给通知接收人，在微信内打开即可完成 openid 绑定（10 分钟内有效）。mock 通道请把链接中的 state 拼到 /fawrs/mp/oauth/mock-callback?state= 后访问模拟回跳。',
      'openid 绑定链接',
      { confirmButtonText: '复制链接', showCancelButton: true, cancelButtonText: '关闭' }
    );
    try {
      await navigator.clipboard.writeText(url);
      ElMessage.success('链接已复制');
    } catch (e) {
      window.prompt('手动复制链接', url);
    }
  } finally {
    binding.value = false;
  }
}

onMounted(async () => {
  const res: any = await getNotifyReceiver();
  receiver.value = res.data;
  await load();
});
</script>

<style scoped>
.card-head { display: flex; justify-content: space-between; align-items: center; }
.tip { margin-top: 8px; color: #909399; font-size: 12px; }
</style>
