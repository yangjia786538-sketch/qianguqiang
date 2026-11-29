<template>
  <view class="mine-page">
    <view class="profile-header"><view class="profile-identity" @tap="login"><view class="avatar"><TicketIcon name="mine" active :size="58" /></view><view class="profile-copy"><text class="profile-name">{{ profile?.phoneBound ? '千古情游客' : '点击登录' }}</text><text class="profile-description">{{ profile?.mobileMasked || '查看订单与取票信息' }}</text></view><text v-if="!profile?.phoneBound" class="identity-arrow">›</text></view></view>
    <view class="mine-body">
      <view v-if="profileError" class="profile-error" @tap="refresh">账户信息暂未更新，点击重试</view>
      <view class="card order-panel"><view class="panel-heading"><text class="section-title">我的订单</text><text class="section-link" @tap="showOrders('ALL')">全部订单 ›</text></view><view class="order-shortcuts"><view v-for="item in orderTabs.slice(1)" :key="item.key" class="order-shortcut" @tap="showOrders(item.key)"><view class="shortcut-icon"><TicketIcon :name="item.icon" :size="48" /><text v-if="loggedIn && summary && summary[item.count] > 0" class="count-badge">{{ summary[item.count] > 99 ? '99+' : summary[item.count] }}</text></view><text>{{ item.label }}</text></view></view><view v-if="summaryError" class="summary-error" @tap="refresh">{{ summaryError }} · 点击重试</view></view>
      <view class="card services-panel"><view class="service-row" @tap="openGuide('booking')"><TicketIcon name="document" :size="42" /><text>购票须知</text><text class="chevron">›</text></view><view class="service-row" @tap="openSupport"><TicketIcon name="support" :size="42" /><text>联系客服</text><text class="chevron">›</text></view><view class="service-row" @tap="openGuide('privacy')"><TicketIcon name="shield" :size="42" /><text>隐私说明</text><text class="chevron">›</text></view></view>
      <button v-if="loggedIn" class="logout-button" @tap="signOut">退出当前登录</button>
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
  uni.showModal({ title: '退出当前登录', content: '退出后可再次微信登录查看原有订单。', success: result => {
    if (result.confirm) { logout(); ++profileRequest; profile.value = null; profileError.value = ''; loggedIn.value = false; summary.value = null; summaryError.value = ''; }
  } });
}
onShow(refresh); onPullDownRefresh(refresh);
</script>
<style scoped>
.mine-page { min-height:100vh;box-sizing:border-box;padding:24rpx 28rpx 0;background:#f8f5ef;color:#42362d;font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','Microsoft YaHei',sans-serif; }
.profile-header { padding:22rpx 24rpx;background:#fffcf8;border:1rpx solid #e8dfd2;border-radius:18rpx; }
.profile-identity { display:flex;align-items:center;gap:20rpx;min-height:90rpx; }
.avatar { width:84rpx;height:84rpx;flex-shrink:0;border-radius:50%;background:#f3e8d8;display:flex;align-items:center;justify-content:center;border:1rpx solid #e5d5be; }
.profile-copy { flex:1;min-width:0; }
.profile-name { display:block;font-size:31rpx;font-weight:600;line-height:1.5;color:#563b30; }
.profile-description { display:block;font-size:23rpx;color:#a08c76;margin-top:6rpx; }
.identity-arrow { color:#ad9b87;font-size:34rpx; }
.mine-body { padding:18rpx 0 calc(32rpx + env(safe-area-inset-bottom)); }
.card { background:#fffcf8;border:1rpx solid #e8dfd2;border-radius:18rpx;box-shadow:none;margin-bottom:18rpx;overflow:hidden; }
.order-panel { padding:20rpx 22rpx 22rpx; }
.panel-heading { display:flex;justify-content:space-between;align-items:center;margin-bottom:18rpx; }
.section-title { font-family:inherit;font-size:28rpx;font-weight:600;letter-spacing:0;color:#49372c; }
.section-link { font-size:22rpx;color:#a08c76;padding:6rpx 0 6rpx 16rpx; }
.order-shortcuts { display:flex; }
.order-shortcut { flex:1;min-width:0;display:flex;align-items:center;flex-direction:column;gap:12rpx;font-size:22rpx;color:#8f7b67;padding:8rpx 0; }
.shortcut-icon { position:relative;display:flex;background:transparent;border:0; }
.count-badge { position:absolute;top:-10rpx;right:-16rpx;border-radius:22rpx;background:#873b32;color:#fff;font-size:18rpx;min-width:24rpx;height:26rpx;line-height:26rpx;text-align:center;padding:0 6rpx;border:3rpx solid #fffcf8; }
.services-panel { padding:0 24rpx; }
.service-row { display:flex;align-items:center;gap:18rpx;min-height:92rpx;border-bottom:1rpx solid #eee5d9;font-size:26rpx;color:#65503e; }
.service-row:last-child { border-bottom:0; }
.chevron { margin-left:auto;font-size:30rpx;color:#b4a18b; }
.logout-button { background:transparent;border:0;color:#a08c76;font-size:23rpx;border-radius:12rpx;margin:12rpx 0 0;line-height:72rpx; }
.profile-error { padding:18rpx;margin-bottom:18rpx;background:#fffcf8;border:1rpx solid #e8dfd2;border-radius:12rpx;color:#873b32;font-size:22rpx; }
.summary-error { font-size:22rpx;margin-top:18rpx;color:#873b32;text-align:center; }
.service-row:active,.order-shortcut:active,.profile-identity:active { opacity:.65; }
/* #ifdef H5 */
.mine-body { padding-bottom:calc(144rpx + env(safe-area-inset-bottom)); }
/* #endif */
</style>
