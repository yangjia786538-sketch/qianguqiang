<template>
  <view class="login-page">
    <view class="login-card">
      <text class="login-title">登录账户</text>
      <text class="login-caption">授权手机号后可查看本人订单与现场取票信息</text>
      <!-- #ifdef MP-WEIXIN -->
      <button class="authorize-button" open-type="getPhoneNumber" :loading="busy" :disabled="busy || finished" @getphonenumber="authorizePhone">微信手机号授权登录</button>
      <!-- #endif -->
      <!-- #ifndef MP-WEIXIN -->
      <view class="preview-box">
        <text class="preview-tip">请在微信小程序中完成授权登录</text>
      </view>
      <!-- #endif -->
      <text class="login-note">手机号仅用于当前小程序账号登录，首次授权将自动创建账号。</text>
      <text v-if="errorMessage" class="login-error">{{ errorMessage }}</text>
      <text class="privacy-link" @tap="openGuide('privacy')">查看《信息与隐私说明》</text>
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
.login-page {
  min-height: 100vh;
  box-sizing: border-box;
  background: #F5F6F7;
  padding: 64rpx 28rpx calc(48rpx + env(safe-area-inset-bottom));
}

.login-card {
  background: #FFFFFF;
  border-radius: 24rpx;
  padding: 72rpx 40rpx 56rpx;
  text-align: center;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.03);
}

.login-title {
  display: block;
  font-size: 38rpx;
  color: #1D2129;
  font-weight: 600;
  line-height: 1.35;
}

.login-caption {
  display: block;
  margin-top: 16rpx;
  font-size: 25rpx;
  color: #86909C;
  line-height: 1.6;
}

.authorize-button {
  margin: 56rpx 0 0;
  height: 88rpx;
  line-height: 88rpx;
  padding: 0 24rpx;
  border-radius: 44rpx;
  background: #B32424;
  color: #FFFFFF;
  font-size: 29rpx;
  font-weight: 500;
}

.authorize-button::after {
  border: 0;
}

.authorize-button:active {
  background: #961D1D;
}

.authorize-button[disabled] {
  opacity: 0.45;
}

.preview-box {
  margin-top: 48rpx;
  padding: 24rpx 20rpx;
  border-radius: 14rpx;
  background: #F5F6F7;
}

.preview-tip {
  display: block;
  color: #4E5969;
  font-size: 25rpx;
}

.login-note {
  display: block;
  margin-top: 28rpx;
  color: #86909C;
  font-size: 22rpx;
  line-height: 1.7;
}

.login-error {
  display: block;
  margin-top: 20rpx;
  padding: 14rpx 20rpx;
  border-radius: 12rpx;
  background: #FDF2F2;
  color: #B32424;
  font-size: 23rpx;
  line-height: 1.6;
}

.privacy-link {
  display: inline-block;
  margin-top: 28rpx;
  color: #B32424;
  font-size: 23rpx;
  padding: 8rpx 16rpx;
}
</style>
