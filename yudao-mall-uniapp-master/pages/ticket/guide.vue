<template>
  <view class="page guide-page">
    <view v-if="isAgreement" class="card policy">
      <text class="page-heading">{{ selected.title }}</text>
      <text v-if="loading" class="guide-sub">正在加载协议…</text>
      <button v-else-if="!policy" class="retry" @tap="refresh">协议加载失败，点击重试</button>
      <view v-else>
        <view v-if="policy.version" class="metadata">
          <text>V{{ policy.version }} · {{ policy.effectiveDate }} 生效</text>
          <text>更新日期 {{ policy.publishedAt.slice(0, 10) }}</text>
          <text>{{ policy.content.operator }}</text>
          <text v-if="policy.content.phone">联系电话 {{ policy.content.phone }}</text>
          <text v-if="policy.content.email">联系邮箱 {{ policy.content.email }}</text>
        </view>
        <rich-text class="policy-copy" :nodes="documentHtml" />
      </view>
    </view>
    <block v-else>
    <view class="guide-heading">
      <text class="page-heading">{{ selected.title }}</text>
      <text class="guide-sub">{{ selected.intro || '请仔细阅读以下说明，便于顺利预订与取票' }}</text>
    </view>
    <view v-for="(item, index) in selected.items" :key="item.title" class="card guide-card">
      <text class="guide-title">{{ index + 1 }}. {{ item.title }}</text>
      <text class="guide-text">{{ item.text }}</text>
    </view>
    </block>
    <button class="primary guide-cta" @tap="openSupport">还有疑问？联系客服</button>
  </view>
</template>
<script setup>
import { computed, ref } from 'vue';
import { onLoad, onShow } from '@dcloudio/uni-app';
import { loadAgreement } from '@/ticket/api';
import { openSupport } from '@/ticket/presentation';
const section = ref('booking');
const guides = {
  booking: { title: '购票须知', items: [
    { title: '确认后再下单', text: '请核对门票、日期、场次、数量及游客信息。如需退票，请联系客服并提供订单号，客服核实后办理。' },
    { title: '以票档说明为准', text: '适用人群、优待凭证及套餐内容请查看所选门票说明。若有疑问，请先联系客服确认。' },
    { title: '付款与订单状态', text: '使用微信支付。支付结果以订单中的状态为准；如微信已扣款但订单仍显示待付款，请刷新订单或联系客服核实，避免重复购买。未付款订单到期关闭后会释放占用库存。' },
    { title: '现场领取纸质票', text: '付款成功后，现场凭填写的手机号后六位或身份证后六位查询取票。重号时请出示订单号，配合核对场次和票数。' },
  ] },
  pickup: { title: '现场取票指南', items: [
    { title: '找到你的订单', text: '进入“我的”→“待取票”，打开对应订单，确认付款成功。' },
    { title: '报后六位并核对', text: '向现场工作人员提供订单中的取票后六位。若尾号相同，请出示订单号，核对票档、场次和数量。' },
    { title: '领取纸质票', text: '工作人员核对后交付纸质票。订单“已取票”仅表示纸质票已交付，不代表已核验入园或已观看演出。' },
  ] },
  terms: { title: '用户服务协议' },
  privacy: { title: '隐私政策' },
};
const selected = computed(() => guides[section.value] || guides.booking);
const isAgreement = computed(() => ['terms', 'privacy'].includes(section.value));
const loading = ref(true);
const policy = ref(null);
const documentHtml = computed(() => {
  if (!policy.value || !isAgreement.value) return '';
  return policy.value.content[section.value]
    .replace(/<h[1-6]>/g, '<h3 style="font-size:1.12em;margin:1.2em 0 .4em">')
    .replace(/<\/h[1-6]>/g, '</h3>')
    .replace(/<p>/g, '<p style="margin:0 0 .8em">');
});
let requestId = 0;
async function refresh() {
  if (!isAgreement.value) return;
  const id = ++requestId;
  loading.value = true;
  try {
    const data = await loadAgreement();
    if (id === requestId) policy.value = data;
  } catch {
    if (id === requestId) policy.value = null;
  } finally {
    if (id === requestId) loading.value = false;
  }
}
onShow(refresh);
onLoad(params => { section.value = Object.prototype.hasOwnProperty.call(guides, params.section) ? params.section : 'booking'; uni.setNavigationBarTitle({ title: selected.value.title }); });
</script>
<style scoped>
.policy { padding: 36rpx 32rpx; overflow-wrap: anywhere; }
.metadata { color: #6c757d; padding: 20rpx 0; border-bottom: 1px solid #eee; }
.metadata text { display: block; line-height: 1.7; font-size: 24rpx; }
.policy-copy { display: block; margin-top: 24rpx; color: #303942; font-size: 28rpx; line-height: 1.8; }
.retry { margin-top: 32rpx; font-size: 26rpx; color: #a62a20; }
.guide-page.page {
  padding: 24rpx 24rpx calc(56rpx + env(safe-area-inset-bottom));
}

.guide-heading {
  padding: 8rpx 8rpx 24rpx;
}

.guide-sub {
  display: block;
  margin-top: 8rpx;
  font-size: 24rpx;
  color: #86909C;
  line-height: 1.5;
}

.guide-card {
  padding: 28rpx;
  margin-bottom: 20rpx;
}

.guide-title {
  display: block;
  font-size: 29rpx;
  font-weight: 600;
  color: #1D2129;
  line-height: 1.4;
  margin-bottom: 12rpx;
}

.guide-text {
  display: block;
  font-size: 28rpx;
  line-height: 1.8;
  color: #4E5969;
}

.guide-cta {
  margin-top: 28rpx;
  height: 88rpx;
  line-height: 88rpx;
}
</style>
