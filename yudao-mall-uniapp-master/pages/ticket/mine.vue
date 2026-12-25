<template>
  <view class="mine-page">
    <view class="profile-header" @tap="login">
      <view class="avatar"><TicketIcon name="mine" active :size="52" /></view>
      <view class="profile-copy">
        <text class="profile-name">{{ profile?.phoneBound ? '我的账户' : '点击登录' }}</text>
        <text class="profile-description">{{ profile?.mobileMasked || '查看订单与现场取票信息' }}</text>
      </view>
      <text v-if="!profile?.phoneBound" class="identity-link">去登录 ›</text>
    </view>

    <view class="mine-body">
      <view v-if="profileError" class="profile-error" @tap="refresh">账户信息暂未更新，点击重试</view>

      <view class="card order-panel">
        <view class="panel-heading">
          <text class="section-title">我的订单</text>
          <text class="section-link" @tap="showOrders('ALL')">全部 ›</text>
        </view>
        <view class="order-shortcuts">
          <view v-for="item in orderTabs.slice(1)" :key="item.key" class="order-shortcut" @tap="showOrders(item.key)">
            <view class="shortcut-icon">
              <TicketIcon :name="item.icon" :size="44" />
              <text v-if="loggedIn && summary && summary[item.count] > 0" class="count-badge">{{ summary[item.count] > 99 ? '99+' : summary[item.count] }}</text>
            </view>
            <text class="shortcut-label">{{ item.label }}</text>
          </view>
        </view>
        <view v-if="summaryError" class="summary-error" @tap="refresh">{{ summaryError }} · 点击重试</view>
      </view>

      <view class="card services-panel">
        <view class="service-row" @tap="openGuide('booking')">
          <TicketIcon name="document" :size="36" />
          <text class="service-label">购票须知</text>
          <text class="chevron">›</text>
        </view>
        <view class="service-row" @tap="openSupport">
          <TicketIcon name="support" :size="36" />
          <text class="service-label">联系客服</text>
          <text class="chevron">›</text>
        </view>
        <view class="service-row" @tap="openGuide('terms')">
          <TicketIcon name="document" :size="36" />
          <text class="service-label">用户服务协议</text>
          <text class="chevron">›</text>
        </view>
        <view class="service-row" @tap="openGuide('privacy')">
          <TicketIcon name="shield" :size="36" />
          <text class="service-label">隐私政策</text>
          <text class="chevron">›</text>
        </view>
      </view>

      <view v-if="loggedIn" class="logout-wrap">
        <button class="logout-button" @tap="signOut">退出当前登录</button>
      </view>
    </view>
    <!-- #ifdef H5 -->
    <TicketNav current="mine" />
    <!-- #endif -->
  </view>
</template>
<script setup>
// #ifdef H5
import TicketNav from '@/ticket/TicketNav.vue';
// #endif
import { ref } from 'vue';
import { onShow, onPullDownRefresh } from '@dcloudio/uni-app';
import { hasLogin, logout, loadOrderSummary, loadProfile } from '@/ticket/api';
import { orderTabs, openSupport, openOrders, openGuide, openLogin } from '@/ticket/presentation';
import TicketIcon from '@/ticket/TicketIcon.vue';
const loggedIn = ref(false); const summary = ref(null); const summaryError = ref('');
const refreshing = ref(false);
const profile = ref(null); const profileError = ref('');
let profileRequest = 0;
async function refresh() {
  if (refreshing.value) { uni.stopPullDownRefresh(); return; }
  loggedIn.value = hasLogin(); summaryError.value = '';
  if (!loggedIn.value) { summary.value = null; profile.value = null; profileError.value = ''; ++profileRequest; uni.stopPullDownRefresh(); return; }
  refreshing.value = true;
  const profileTask = refreshProfile();
  try { summary.value = await loadOrderSummary(); }
  catch (e) { summaryError.value = e.message; loggedIn.value = hasLogin(); summary.value = null; }
  finally { await profileTask; refreshing.value = false; uni.stopPullDownRefresh(); }
}
async function refreshProfile() {
  const key = ++profileRequest; profileError.value = '';
  try { const result = await loadProfile(); if (key === profileRequest && hasLogin()) profile.value = result; }
  catch (e) { if (key === profileRequest) { profileError.value = e.message; loggedIn.value = hasLogin(); if (!loggedIn.value) profile.value = null; } }
}
function login() {
  if (!profile.value?.phoneBound) openLogin();
}
function showOrders(state) { if (!hasLogin()) { openLogin(state); return; } openOrders(state); }
function signOut() {
  uni.showModal({ title: '退出当前登录', content: '退出后可重新登录查看原有订单。', success: result => {
    if (result.confirm) { logout(); ++profileRequest; profile.value = null; profileError.value = ''; loggedIn.value = false; summary.value = null; summaryError.value = ''; }
  } });
}
onShow(refresh); onPullDownRefresh(refresh);
</script>
<style scoped>
.mine-page {
  min-height: 100vh;
  box-sizing: border-box;
  padding: 20rpx 28rpx 0;
  background: #F5F6F7;
  color: #1D2129;
  font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Hiragino Sans GB', 'HarmonyOS Sans SC', 'Noto Sans SC', 'Helvetica Neue', sans-serif;
}

/* Open, Airy Identity Header (No Heavy Box) */
.profile-header {
  display: flex;
  align-items: center;
  gap: 24rpx;
  padding: 28rpx 8rpx 36rpx;
}

.profile-header:active {
  opacity: 0.72;
}

.avatar {
  width: 104rpx;
  height: 104rpx;
  flex-shrink: 0;
  border-radius: 50%;
  background: #FFFFFF;
  box-shadow: 0 6rpx 20rpx rgba(0, 0, 0, 0.045);
  display: flex;
  align-items: center;
  justify-content: center;
}

.profile-copy {
  flex: 1;
  min-width: 0;
}

.profile-name {
  display: block;
  font-size: 36rpx;
  font-weight: 600;
  line-height: 1.3;
  color: #1D2129;
}

.profile-description {
  display: block;
  font-size: 24rpx;
  color: #86909C;
  margin-top: 8rpx;
  font-variant-numeric: tabular-nums;
}

.identity-link {
  flex-shrink: 0;
  padding: 10rpx 22rpx;
  border-radius: 999rpx;
  background: #FFFFFF;
  color: #B32424;
  font-size: 23rpx;
  font-weight: 500;
  box-shadow: 0 2rpx 10rpx rgba(0, 0, 0, 0.035);
}

.mine-body {
  padding: 0 0 calc(48rpx + env(safe-area-inset-bottom));
}

.card {
  background: #FFFFFF;
  border-radius: 24rpx;
  box-shadow: 0 4rpx 20rpx rgba(0, 0, 0, 0.025);
  margin-bottom: 24rpx;
}

.order-panel {
  padding: 30rpx 24rpx 32rpx;
}

.panel-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 26rpx;
  padding: 0 6rpx;
}

.section-title {
  font-size: 29rpx;
  font-weight: 600;
  color: #1D2129;
}

.section-link {
  font-size: 23rpx;
  color: #86909C;
  padding: 6rpx 0 6rpx 16rpx;
}

.order-shortcuts {
  display: flex;
  justify-content: space-between;
}

.order-shortcut {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  flex-direction: column;
  gap: 14rpx;
  padding: 6rpx 0;
}

.order-shortcut:active {
  opacity: 0.65;
}

.shortcut-icon {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
}

.shortcut-label {
  font-size: 22rpx;
  color: #4E5969;
}

.count-badge {
  position: absolute;
  top: -10rpx;
  right: -14rpx;
  border-radius: 999rpx;
  background: #B32424;
  color: #FFFFFF;
  font-size: 18rpx;
  font-weight: 600;
  min-width: 26rpx;
  height: 26rpx;
  line-height: 26rpx;
  text-align: center;
  padding: 0 7rpx;
  box-sizing: border-box;
  border: 2rpx solid #FFFFFF;
  font-variant-numeric: tabular-nums;
}

.services-panel {
  padding: 6rpx 30rpx;
}

.service-row {
  display: flex;
  align-items: center;
  gap: 20rpx;
  min-height: 108rpx;
  border-bottom: 1rpx solid #F2F3F5;
}

.service-row:last-child {
  border-bottom: 0;
}

.service-row:active {
  opacity: 0.68;
}

.service-label {
  font-size: 28rpx;
  color: #1D2129;
}

.chevron {
  margin-left: auto;
  font-size: 30rpx;
  color: #C9CDD4;
}

/* Quiet Graceful Text Sign-Out */
.logout-wrap {
  padding-top: 32rpx;
  text-align: center;
}

.logout-button {
  display: inline-block;
  margin: 0;
  padding: 12rpx 36rpx;
  background: transparent;
  color: #86909C;
  font-size: 24rpx;
  line-height: 1.6;
}

.logout-button:active {
  opacity: 0.6;
}

.profile-error {
  padding: 18rpx 22rpx;
  margin-bottom: 20rpx;
  background: #FFF6F6;
  border-radius: 16rpx;
  color: #B32424;
  font-size: 23rpx;
  text-align: center;
}

.summary-error {
  font-size: 22rpx;
  margin-top: 20rpx;
  color: #B32424;
  text-align: center;
}

/* #ifdef H5 */
.mine-body {
  padding-bottom: calc(144rpx + env(safe-area-inset-bottom));
}
/* #endif */
</style>
