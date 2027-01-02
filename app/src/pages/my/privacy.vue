<template>
  <view class="privacy-page" :style="rootStyle">
    <view class="doc-card">
      <view class="doc-title">隐私政策</view>
      <view class="doc-update">更新日期：2026-10-13</view>

      <view class="doc-h">一、我们收集的信息</view>
      <view class="doc-p">1. 账号信息：门店/店员账号、姓名、所属门店，用于登录与身份识别。</view>
      <view class="doc-p">2. 业务数据：您通过扫码上报的商品条码、销售数量、销售单据信息。</view>
      <view class="doc-p">3. 设备信息：登录设备型号、网络环境，用于安全校验与问题排查。</view>
      <view class="doc-p">4. 扫码数据：扫描唯一码的时间、结果（正常/异常），用于防伪溯源与风控。</view>

      <view class="doc-h">二、信息的使用</view>
      <view class="doc-p">我们仅将上述信息用于：销售上报与统计、防伪溯源验证、红包/奖励发放、产品与服务改进。不会将您的信息用于无关用途。</view>

      <view class="doc-h">三、信息的共享</view>
      <view class="doc-p">您的业务数据对您所属企业（品牌方）、商家及门店管理者可见，用于经营管理。我们不会向无关第三方出售您的个人信息。涉及红包发放时，需按微信支付要求提供必要的领取凭证信息。</view>

      <view class="doc-h">四、信息的存储与保护</view>
      <view class="doc-p">数据存储于中华人民共和国境内的服务器，采用加密传输与访问控制保护。法律法规要求的保存期限届满后，我们将删除或匿名化处理。</view>

      <view class="doc-h">五、您的权利</view>
      <view class="doc-p">您可通过所属企业管理员查询、更正您的账号信息；注销账号请联系客服处理。</view>

      <view class="doc-h">六、联系我们</view>
      <view class="doc-p">如对本政策有任何疑问，可通过「我的」页面客服电话联系我们。</view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { useTheme } from '@/store/theme';

const { rootStyle } = useTheme();
</script>

<style scoped>
.privacy-page {
  padding: 24rpx;
}
.doc-card {
  background: var(--f-surface);
  border-radius: 16rpx;
  padding: 32rpx;
}
.doc-title {
  font-size: 36rpx;
  font-weight: 700;
  text-align: center;
}
.doc-update {
  font-size: 22rpx;
  color: var(--f-muted);
  text-align: center;
  margin: 12rpx 0 24rpx;
}
.doc-h {
  font-size: 28rpx;
  font-weight: 600;
  margin: 24rpx 0 12rpx;
}
.doc-p {
  font-size: 26rpx;
  color: #4b5563;
  line-height: 1.8;
  margin-bottom: 8rpx;
}
</style>
