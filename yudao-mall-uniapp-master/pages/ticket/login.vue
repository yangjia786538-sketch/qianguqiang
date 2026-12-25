<template>
  <view class="login-page">
    <view class="login-card">
      <view class="ticket-badge"><TicketIcon name="ticket" active :size="60" /></view>
      <text class="login-title">登录后查看我的门票</text>
      <text class="login-caption">查看订单、取票信息和退款进度</text>
      <text class="login-note">手机号用于账号登录，首次登录将自动创建账号。</text>
      <view class="agreement-row">
        <checkbox-group @change="changeAgreement">
          <label class="agreement-label">
            <checkbox value="accepted" :checked="agreed" :disabled="busy || finished || checking || version === null" color="#B32424" />
            <text>我已阅读并同意</text>
          </label>
        </checkbox-group>
        <text class="agreement-link" @tap="openGuide('terms')">《用户服务协议》</text>
        <text class="agreement-link" @tap="openGuide('privacy')">《隐私政策》</text>
      </view>
      <!-- #ifdef MP-WEIXIN -->
      <view v-if="checking" class="agreement-state">正在核对协议版本…</view>
      <button v-else-if="version === null" class="retry-agreement" @tap="refreshAgreement">协议加载失败，点击重试</button>
      <button v-if="agreed && !checking && version !== null" class="authorize-button" open-type="getPhoneNumber" :loading="busy" :disabled="busy || finished" @getphonenumber="authorizePhone">手机号快捷登录</button>
      <button v-else class="authorize-button" @tap="requireAgreement">手机号快捷登录</button>
      <!-- #endif -->
      <!-- #ifndef MP-WEIXIN -->
      <view class="preview-box">
        <text class="preview-tip">请在小程序内使用手机号快捷登录</text>
      </view>
      <!-- #endif -->
      <text v-if="errorMessage" class="login-error">{{ errorMessage }}</text>
      <button class="skip-button" :disabled="busy || finished" @tap="skipLogin">暂不登录</button>
    </view>
  </view>
</template>

<script setup>
import { ref } from 'vue';
import { onLoad, onShow } from '@dcloudio/uni-app';
import { bindWechatPhone, loadAgreement } from '@/ticket/api';
import { orderTabs, openGuide } from '@/ticket/presentation';
import TicketIcon from '@/ticket/TicketIcon.vue';

const agreed = ref(false);
const version = ref(null);
const checking = ref(true);
let requestId = 0;
async function refreshAgreement() {
  if (busy.value || finished.value) return;
  const id = ++requestId;
  checking.value = true;
  try {
    const next = await loadAgreement();
    if (id !== requestId) return;
    if (version.value !== null && version.value !== next.version) {
      agreed.value = false;
      errorMessage.value = '协议已更新，请重新阅读并勾选。';
    }
    version.value = next.version;
  } catch {
    if (id !== requestId) return;
    version.value = null;
    agreed.value = false;
  } finally {
    if (id === requestId) checking.value = false;
  }
}
onShow(refreshAgreement);
const busy = ref(false);
const finished = ref(false);
const errorMessage = ref('');
let orderState = '';
onLoad(params => {
  if (orderTabs.some(tab => tab.key === params.state)) orderState = params.state;
});

function changeAgreement(event) {
  if (checking.value || version.value === null || busy.value || finished.value) return;
  agreed.value = event.detail.value.includes('accepted');
  errorMessage.value = '';
}

function requireAgreement() {
  if (checking.value || version.value === null) return;
  errorMessage.value = '请先阅读并勾选同意《用户服务协议》和《隐私政策》。';
}

function skipLogin() {
  uni.navigateBack({ fail: () => uni.switchTab({ url: '/pages/ticket/home' }) });
}

async function authorizePhone(event) {
  if (busy.value || finished.value) return;
  if (!agreed.value || checking.value || version.value === null) return requireAgreement();
  errorMessage.value = '';
  const code = event?.detail?.code;
  if (!code || event?.detail?.errMsg !== 'getPhoneNumber:ok') {
    errorMessage.value = '未完成授权，请点击按钮重试。';
    return;
  }
  busy.value = true;
  try {
    const result = await bindWechatPhone(code, version.value);
    if (!result?.phoneBound) throw new Error('登录未完成，请重新授权。');
    finished.value = true;
    uni.showToast({ title: '登录成功', icon: 'success' });
    if (orderState) {
      uni.redirectTo({ url: `/pages/ticket/orders?state=${encodeURIComponent(orderState)}` });
    } else {
      uni.navigateBack({ fail: () => uni.switchTab({ url: '/pages/ticket/mine' }) });
    }
  } catch (e) {
    errorMessage.value = e.message && !/微信|腾讯|WeChat/i.test(e.message)
      ? e.message : '登录未完成，请稍后重试。';
  } finally {
    busy.value = false;
    if (!finished.value && errorMessage.value.includes('协议')) {
      agreed.value = false;
      await refreshAgreement();
    }
  }
}
</script>

<style scoped>
.agreement-state, .retry-agreement {
  font-size: 24rpx;
  margin: 8rpx 0 16rpx;
  background: transparent;
  color: #91362c;
}
.retry-agreement::after { border: 0; }

.login-page {
  min-height: 100vh;
  box-sizing: border-box;
  background: #F5F6F7;
  padding: 64rpx 28rpx calc(48rpx + env(safe-area-inset-bottom));
}

.login-card {
  background: #FFFFFF;
  border-radius: 24rpx;
  padding: 60rpx 32rpx 24rpx;
  text-align: center;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.03);
}

.ticket-badge {
  display: flex;
  align-items: center;
  justify-content: center;
  margin: 0 auto 28rpx;
  width: 112rpx;
  height: 112rpx;
  background: #FDF2F2;
  border-radius: 50%;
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
  font-size: 27rpx;
  color: #4E5969;
  line-height: 1.6;
}

.authorize-button {
  margin: 20rpx 8rpx 0;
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
  margin-top: 48rpx;
  color: #606877;
  font-size: 24rpx;
  line-height: 1.7;
}

.agreement-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  margin-top: 8rpx;
  color: #4E5969;
  font-size: 25rpx;
}

.agreement-label, .agreement-link {
  display: flex;
  align-items: center;
  min-height: 72rpx;
  white-space: nowrap;
}

.agreement-link {
  color: #B32424;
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

.skip-button {
  margin: 12rpx auto 0;
  color: #606877;
  background: transparent;
  font-size: 27rpx;
  line-height: 88rpx;
}
</style>
