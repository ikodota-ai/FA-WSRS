<template>
  <div class="home p-2">
    <el-card shadow="never" class="hero">
      <div class="hero-title">{{ title }}</div>
      <div class="hero-slogan">鞋服行业多企业 SaaS —— 门店扫码报销售，数据实时到企业</div>
      <div class="hero-desc">
        面向鞋服链路的一体化报销售平台：企业的商家/门店/商品在线建档，门店店员用小程序（或 H5）扫码即报；
        销售数据实时汇总成报表与大屏，并按约自动同步 ERP。平台方统一运营企业、计费与小程序代发。
      </div>
      <el-space wrap class="hero-tags">
        <el-tag effect="plain">多租户 SaaS</el-tag>
        <el-tag effect="plain" type="success">企业-商家-门店-店员</el-tag>
        <el-tag effect="plain" type="warning">按件计费</el-tag>
        <el-tag effect="plain" type="danger">小程序矩阵</el-tag>
        <el-tag effect="plain" type="info">ERP 开放对接</el-tag>
      </el-space>
    </el-card>

    <el-card shadow="never" class="mt-4">
      <template #header><span class="card-title">业务流程</span></template>
      <div class="flow">
        <template v-for="(step, i) in flowSteps" :key="step.title">
          <div class="flow-step">
            <div class="flow-no" :style="{ background: step.bg, color: step.color }">{{ i + 1 }}</div>
            <div class="flow-title">{{ step.title }}</div>
            <div class="flow-desc">{{ step.desc }}</div>
          </div>
          <el-icon v-if="i < flowSteps.length - 1" class="flow-arrow"><Right /></el-icon>
        </template>
      </div>
    </el-card>

    <el-card shadow="never" class="mt-4">
      <template #header><span class="card-title">功能模块</span></template>
      <el-row :gutter="16">
        <el-col v-for="m in modules" :key="m.title" :xs="24" :sm="12" :md="6">
          <div class="module">
            <div class="module-icon" :style="{ background: m.bg }">
              <el-icon :size="22" :color="m.color"><component :is="m.icon" /></el-icon>
            </div>
            <div class="module-body">
              <div class="module-title">{{ m.title }}</div>
              <div class="module-desc">{{ m.desc }}</div>
            </div>
          </div>
        </el-col>
      </el-row>
    </el-card>

    <el-row :gutter="16" class="mt-4">
      <el-col :xs="24" :md="14">
        <el-card shadow="never" class="equal-card">
          <template #header><span class="card-title">组织模型</span></template>
          <div class="org-chain">
            <template v-for="(org, i) in orgs" :key="org.name">
              <div class="org-node">
                <div class="org-name">{{ org.name }}</div>
                <div class="org-desc">{{ org.desc }}</div>
              </div>
              <el-icon v-if="i < orgs.length - 1" class="org-arrow"><Bottom /></el-icon>
            </template>
          </div>
        </el-card>
      </el-col>
      <el-col :xs="24" :md="10">
        <el-card shadow="never" class="equal-card">
          <template #header><span class="card-title">使用入口</span></template>
          <div class="entries">
            <div v-for="e in entries" :key="e.title" class="entry">
              <div class="entry-title">{{ e.title }}</div>
              <div class="entry-desc">{{ e.desc }}</div>
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup name="Index" lang="ts">
const title = import.meta.env.VITE_APP_TITLE;

const flowSteps = [
  { title: '平台开户', desc: '创建企业（租户）与套餐', bg: '#ecf5ff', color: '#409eff' },
  { title: '铺货建档', desc: '商家/门店/商品条码录入', bg: '#f0f9eb', color: '#67c23a' },
  { title: '门店报销售', desc: '店员小程序扫码即报', bg: '#fdf6ec', color: '#e6a23c' },
  { title: '实时汇总', desc: '报表/大屏/企业看板', bg: '#fef0f0', color: '#f56c6c' },
  { title: 'ERP 同步', desc: '报单退货自动推送', bg: '#f4f4f5', color: '#909399' }
];

const modules = [
  { title: '企业业务', desc: '商家、门店、商品条码管理，销售与退货全流程查询', icon: 'Goods', bg: '#ecf5ff', color: '#409eff' },
  { title: '门店端（小程序/H5）', desc: '店员扫码报销售，OCR 识别未知条码，品牌按租户定制', icon: 'Iphone', bg: '#f0f9eb', color: '#67c23a' },
  { title: '计费与支付', desc: '按件计费、余额阈值提醒、微信扫码充值', icon: 'Coin', bg: '#fdf6ec', color: '#e6a23c' },
  { title: 'ERP 对接', desc: '标准接口文档，报单/退货自动推送，失败留痕自动重推', icon: 'Connection', bg: '#fef0f0', color: '#f56c6c' },
  { title: '平台运营', desc: '企业管理、计费、充值档位、支付订单、运营报表、配置中心', icon: 'Platform', bg: '#ecf5ff', color: '#409eff' },
  { title: '消息通知', desc: '余额不足/充值成功/欠费提醒，公众号 + 短信双通道触达', icon: 'Bell', bg: '#f0f9eb', color: '#67c23a' },
  { title: '小程序代发', desc: '一套模板多品牌发布：品牌配置、授权托管、发布流水线', icon: 'Promotion', bg: '#fdf6ec', color: '#e6a23c' }
];

const orgs = [
  { name: '平台', desc: '软件运营方：租户管理、计费结算、小程序代发' },
  { name: '企业', desc: '系统租户：管理自己的商家、门店与商品；子账号按角色+商家范围分工' },
  { name: '商家', desc: '企业的客户：可登录查看名下门店数据' },
  { name: '门店', desc: '商家的经营单元：管理店员、查看本店销售' },
  { name: '店员', desc: '一线销售：门店端扫码报销售' }
];

const entries = [
  { title: '管理后台', desc: '本平台（平台/企业按租户登录，菜单按角色呈现）' },
  { title: '门店端', desc: '小程序或 H5，门店/店员凭编码登录报销售' },
  { title: '销售大屏', desc: '企业实时销售大屏，适合投屏展示' }
];
</script>

<style scoped lang="scss">
.home {
  .el-card {
    border: 1px solid #e4e7ed;
  }
}
.hero {
  text-align: center;
  padding: 28px 16px 20px;
  .hero-title {
    font-size: 28px;
    font-weight: 600;
    color: #303133;
    letter-spacing: 1px;
  }
  .hero-slogan {
    margin-top: 10px;
    font-size: 15px;
    color: #606266;
  }
  .hero-desc {
    margin: 14px auto 0;
    max-width: 860px;
    font-size: 13px;
    line-height: 1.9;
    color: #909399;
  }
  .hero-tags {
    margin-top: 16px;
    justify-content: center;
  }
}
.card-title {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}
.flow {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  .flow-step {
    flex: 1;
    min-width: 140px;
    text-align: center;
    .flow-no {
      width: 34px;
      height: 34px;
      line-height: 34px;
      margin: 0 auto;
      border-radius: 50%;
      font-weight: 600;
    }
    .flow-title {
      margin-top: 8px;
      font-weight: 600;
      color: #303133;
    }
    .flow-desc {
      margin-top: 4px;
      font-size: 12px;
      color: #909399;
    }
  }
  .flow-arrow {
    margin-top: 10px;
    color: #c0c4cc;
  }
}
.module {
  display: flex;
  gap: 12px;
  padding: 14px 6px;
  .module-icon {
    flex-shrink: 0;
    width: 44px;
    height: 44px;
    border-radius: 8px;
    display: flex;
    align-items: center;
    justify-content: center;
  }
  .module-title {
    font-weight: 600;
    color: #303133;
    line-height: 22px;
  }
  .module-desc {
    margin-top: 4px;
    font-size: 12px;
    line-height: 1.7;
    color: #909399;
  }
}
.equal-card {
  height: 100%;
}
.org-chain {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 4px 0;
  .org-node {
    width: 100%;
    max-width: 460px;
    border: 1px solid #e4e7ed;
    border-radius: 8px;
    padding: 10px 16px;
    display: flex;
    align-items: baseline;
    gap: 10px;
    .org-name {
      font-weight: 600;
      color: #303133;
      white-space: nowrap;
    }
    .org-desc {
      font-size: 12px;
      color: #909399;
    }
  }
  .org-arrow {
    color: #c0c4cc;
    margin: 2px 0;
  }
}
.entries {
  .entry {
    padding: 10px 4px;
    border-bottom: 1px dashed #e4e7ed;
    &:last-child {
      border-bottom: none;
    }
    .entry-title {
      font-weight: 600;
      color: #303133;
    }
    .entry-desc {
      margin-top: 4px;
      font-size: 12px;
      line-height: 1.7;
      color: #909399;
    }
  }
}
.mt-4 {
  margin-top: 16px;
}
</style>
