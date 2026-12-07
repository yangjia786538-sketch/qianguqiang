<template>
  <view class="page guide-page">
    <view class="guide-heading">
      <text class="page-heading">{{ selected.title }}</text>
      <text class="guide-sub">请仔细阅读以下说明，便于顺利预订与取票</text>
    </view>
    <view v-for="(item, index) in selected.items" :key="item.title" class="card guide-card">
      <text class="guide-title">{{ index + 1 }}. {{ item.title }}</text>
      <text class="guide-text">{{ item.text }}</text>
    </view>
    <button class="primary guide-cta" @tap="openSupport">还有疑问？联系客服</button>
  </view>
</template>
<script setup>
import { computed, ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import { openSupport } from '@/ticket/presentation';
const section = ref('booking');
const guides = {
  booking: { title: '购票须知', items: [
    { title: '确认后再下单', text: '请核对门票、日期、场次、数量及游客信息。如需退票，请联系客服并提供订单号，按下单时规则处理。' },
    { title: '以票档说明为准', text: '适用人群、优待凭证及套餐内容请查看所选门票说明。若有疑问，请先联系客服确认。' },
    { title: '付款与订单状态', text: '使用微信支付。支付结果以订单中的状态为准；如微信已扣款但订单仍显示待付款，请刷新订单或联系客服核实，避免重复购买。未付款订单到期关闭后会释放占用库存。' },
    { title: '现场领取纸质票', text: '付款成功后，现场凭填写的手机号后六位或身份证后六位查询取票。重号时请出示订单号，配合核对场次和票数。' },
  ] },
  pickup: { title: '现场取票指南', items: [
    { title: '找到你的订单', text: '进入“我的”→“待取票”，打开对应订单，确认付款成功。' },
    { title: '报后六位并核对', text: '向现场工作人员提供订单中的取票后六位。若尾号相同，请出示订单号，核对票档、场次和数量。' },
    { title: '领取纸质票', text: '工作人员核对后交付纸质票。订单“已取票”仅表示纸质票已交付，不代表已核验入园或已观看演出。' },
  ] },
  privacy: { title: '信息与隐私说明', items: [
    { title: '微信登录与手机号授权', text: '微信身份登录用于识别当前小程序内的订单归属，不自动获取头像、昵称、手机号或身份证号。你可主动授权手机号，手机号只绑定到当前小程序账号，不会自动合并其他小程序的用户或订单，也不会替代订单中填写的取票凭证。' },
    { title: '取票信息', text: '购票时填写一位取票游客的姓名、手机号和身份证号，用于本单实名信息登记、必要联系和现场取票核验。完整资料在服务端加密保存，普通订单页面仅展示脱敏信息；授权工作人员查看完整资料时记录查看用途。不会默认保存为常用游客。如需咨询或处理个人信息，请联系当前小程序运营方。' },
    { title: '订单访问', text: '登录后查看本人订单。退出当前登录会移除本机保存的登录凭证，再次使用微信登录后可查看原有订单。' },
    { title: '需要帮助', text: '如需咨询订单或信息处理问题，请使用当前小程序的客服入口联系运营方。' },
  ] },
};
const selected = computed(() => guides[section.value] || guides.booking);
onLoad(params => { section.value = params.section || 'booking'; uni.setNavigationBarTitle({ title: selected.value.title }); });
</script>
<style scoped>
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
  font-size: 25rpx;
  line-height: 1.8;
  color: #4E5969;
}

.guide-cta {
  margin-top: 28rpx;
  height: 88rpx;
  line-height: 88rpx;
}
</style>
