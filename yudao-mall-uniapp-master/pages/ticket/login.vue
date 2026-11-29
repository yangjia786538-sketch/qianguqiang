<template>
  <view class="login-page">
    <view class="login-card">
      <text class="login-title">欢迎使用千古情</text>
      <text class="login-caption">登录后查看订单与取票信息</text>
      <!-- #ifdef MP-WEIXIN -->
      <button class="authorize-button" open-type="getPhoneNumber" :loading="busy" :disabled="busy || finished" @getphonenumber="authorizePhone">微信手机号授权登录</button>
      <!-- #endif -->
      <!-- #ifndef MP-WEIXIN -->
      <text class="preview-tip">请在微信小程序中完成授权登录</text>
      <!-- #endif -->
      <text class="login-note">手机号用于登录，首次授权将自动创建账号。</text>
      <text v-if="errorMessage" class="login-error">{{ errorMessage }}</text>
      <text class="privacy-link" @tap="openGuide('privacy')">信息与隐私说明 ›</text>
    </view>
  </view>
</template>

<script setup>
import { ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import { bindWechatPhone } from '@/ticket/api';
import { orderTabs, openGuide } from '@/ticket/presentation';

const busy = ref(false);
const finished = ref(false);
const errorMessage = ref('');
let orderState = '';
onLoad(params => {
  if (orderTabs.some(tab => tab.key === params.state)) orderState = params.state;
});

async function authorizePhone(event) {
  if (busy.value || finished.value) return;
  errorMessage.value = '';
  const code = event?.detail?.code;
  if (!code || event?.detail?.errMsg !== 'getPhoneNumber:ok') {
    errorMessage.value = '未完成授权，请点击按钮重试。';
    return;
  }
  busy.value = true;
  try {
    const result = await bindWechatPhone(code);
    if (!result?.phoneBound) throw new Error('登录未完成，请重新授权。');
    finished.value = true;
    uni.showToast({ title: '登录成功', icon: 'success' });
    if (orderState) {
      uni.redirectTo({ url: `/pages/ticket/orders?state=${encodeURIComponent(orderState)}` });
    } else {
      uni.navigateBack({ fail: () => uni.switchTab({ url: '/pages/ticket/mine' }) });
    }
  } catch (e) {
    errorMessage.value = e.message || '登录未完成，请稍后重试。';
  } finally {
    busy.value = false;
  }
}
</script>

<style scoped>
.login-page { min-height: 100vh; box-sizing: border-box; background: #f8f2e8; padding: 76rpx 28rpx; }
.login-card { background: white; border: 1rpx solid #f0ebe7; border-radius: 28rpx; padding: 76rpx 32rpx 48rpx; text-align: center; box-shadow: 0 6rpx 24rpx #511f1c04; }
.login-title { display: block; font-size: 38rpx; color: #552421; font-weight: 600; line-height: 1.5; }
.login-caption { display: block; margin-top: 26rpx; font-size: 25rpx; color: #a09285; line-height: 1.7; }
.authorize-button { margin: 62rpx 0 0; border-radius: 60rpx; background: #7c2827; color: white; font-size: 29rpx; font-weight: 500; line-height: 1.5; padding: 25rpx 12rpx; }
.authorize-button::after { border: 0; }
.authorize-button[disabled] { background: #dfa8a5; color: white; }
.login-note { display: block; margin-top: 30rpx; color: #9d938a; font-size: 23rpx; line-height: 1.8; }
.privacy-link { display: block; margin-top: 30rpx; color: #9d8168; font-size: 22rpx; line-height: 1.8; }
.login-error { display: block; margin-top: 24rpx; color: #B74747; font-size: 24rpx; line-height: 1.7; }
.preview-tip { display: block; color: #9d8168; font-size: 27rpx; margin-top: 62rpx; }
</style>
