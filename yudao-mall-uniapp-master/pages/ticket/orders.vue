<template>
  <view class="page orders-page">
    <view class="search-box"><TicketIcon name="search" :size="34" /><input v-model="query" placeholder="搜索门票名称 / 订单号" maxlength="80" confirm-type="search" @confirm="reload" /><text v-if="query" @tap="clearSearch">清除</text><text @tap="reload">搜索</text></view>
    <scroll-view class="status-scroll" scroll-x><view class="status-tabs"><view v-for="tab in orderTabs" :key="tab.key" class="status-tab" :class="{ active: selected === tab.key }" @tap="changeTab(tab.key)">{{ tab.label }}<view v-if="selected === tab.key" class="tab-indicator" /></view></view></scroll-view>
    <view v-if="!loggedIn" class="card empty-state"><view class="empty-art"><TicketIcon name="mine" :size="96" /></view><text class="empty-title">登录，找回你的旅程</text><text class="empty-caption">登录后查看订单与取票信息</text><button class="primary empty-action" @tap="login">登录</button></view>
    <view v-else-if="error" class="card empty-state"><text class="empty-title">订单暂时未能加载</text><text class="empty-caption">{{ error }}</text><button class="empty-action" @tap="reload">重新加载</button></view>
    <view v-else-if="!orders.length" class="empty-state"><view class="empty-art"><TicketIcon :name="loading ? 'search' : 'ticket'" :size="110" /><view class="art-dot" /></view><text class="empty-title">{{ loading ? '正在寻找你的订单…' : query ? '没有找到相关订单' : '这里，等待一场新的旅程' }}</text><text class="empty-caption">{{ query ? '试试其他门票名称或订单号' : '下单后，你的订单会出现在这里' }}</text><button v-if="!loading" class="browse-button" @tap="openTickets">去发现精彩 ↗</button></view>
    <view v-for="o in orders" :key="o.id" class="card order-card" @tap="open(o)">
      <view class="order-card-heading"><text class="order-number">尾号 {{ o.id.slice(-8).toUpperCase() }}</text><text class="order-status" :class="{ closed: o.status === 'CLOSED' }">{{ statusText(o) }}</text></view>
      <text class="order-name">{{ o.productName }}</text>
      <view class="order-session"><text>{{ o.sessionLabel }}</text><text class="order-quantity">{{ o.quantity }}{{ o.unit || '张' }}</text></view>
      <view class="order-bottom"><view class="price-group"><text v-if="o.simulatedPayment" class="test-label">测试订单</text><text class="order-amount">¥{{ money(o.amount) }}</text></view><view class="order-action" :class="{ pay: o.status === 'WAITING' }">{{ o.status === 'WAITING' ? '继续付款' : o.refundStatus && o.refundStatus !== 'NONE' ? '查看退款' : o.status === 'PAID' && !o.pickedUp ? '查看取票' : '查看详情' }}<text class="action-arrow">›</text></view></view>
    </view>
    <button v-if="hasMore" class="load-more" :loading="loading" :disabled="loading" @tap="loadMore">加载更多</button>
    <text v-if="orders.length && !hasMore" class="list-end">已经是全部订单了</text>
  </view>
</template>
<script setup>
import { ref } from 'vue';
import { onLoad, onShow, onPullDownRefresh } from '@dcloudio/uni-app';
import { hasLogin, loadOrders, money, statusText } from '@/ticket/api';
import { orderTabs, openTickets, openLogin } from '@/ticket/presentation';
import TicketIcon from '@/ticket/TicketIcon.vue';
const orders = ref([]); const error = ref(''); const loading = ref(false); const hasMore = ref(false);
const selected = ref('ALL'); const query = ref(''); const loggedIn = ref(false); let page = 1; let generation = 0;
async function fetchPage(reset) {
  if (loading.value && !reset) return;
  const current = ++generation;
  loggedIn.value = hasLogin(); error.value = '';
  if (!loggedIn.value) { orders.value = []; hasMore.value = false; loading.value = false; uni.stopPullDownRefresh(); return; }
  loading.value = true;
  if (reset) { orders.value = []; hasMore.value = false; }
  const nextPage = reset ? 1 : page + 1;
  try {
    const result = await loadOrders(nextPage, selected.value, query.value.trim());
    if (current !== generation) return;
    page = nextPage; orders.value = reset ? result : [...orders.value, ...result]; hasMore.value = result.length === 20;
  } catch (e) { if (current === generation) { error.value = e.message; loggedIn.value = hasLogin(); } }
  finally { if (current === generation) { loading.value = false; uni.stopPullDownRefresh(); } }
}
const reload = () => fetchPage(true); const loadMore = () => fetchPage(false);
function changeTab(key) { if (key !== selected.value) { selected.value = key; reload(); } }
function clearSearch() { query.value = ''; reload(); }
function login() { if (!loading.value) openLogin(); }
const open = o => uni.navigateTo({ url: `/pages/ticket/order?id=${encodeURIComponent(o.id)}` });
onLoad(params => { if (orderTabs.some(tab => tab.key === params.state)) selected.value = params.state; });
onShow(reload); onPullDownRefresh(reload);
</script>
<style scoped>
.orders-page { padding-top: 32rpx; }.orders-heading { margin: 12rpx 0 30rpx; }.page-heading { margin-top: 14rpx; font-size: 44rpx; }.search-box { display: flex; align-items: center; gap: 15rpx; background: white; border: 1rpx solid #E9DFD0; border-radius: 18rpx; padding: 22rpx; }.search-box input { flex: 1; min-width: 0; font-size: 25rpx; }.search-box>text { color: #7c2827; font-size: 23rpx; padding-left: 8rpx; }.status-scroll { width: 100%; margin: 18rpx 0 28rpx; white-space: nowrap; }.status-tabs { display: flex; justify-content: space-between; min-width: 100%; }.status-tab { position: relative; flex-shrink: 0; text-align: center; padding: 24rpx 18rpx; font-size: 26rpx; color: #a6978a; }.status-tab.active { color: #7c2827; font-weight: 600; }.tab-indicator { position: absolute; bottom: 0; left: 50%; width: 30rpx; height: 5rpx; transform: translateX(-50%); border-radius: 10rpx; background: #7c2827; }.empty-state { display: flex; flex-direction: column; align-items: center; text-align: center; padding: 100rpx 28rpx; }.empty-art { position: relative; display: flex; align-items: center; justify-content: center; width: 190rpx; height: 190rpx; background: linear-gradient(135deg,#efe9e3,#f9f7f5); border: 1rpx solid #efe8e2; border-radius: 55rpx; margin-bottom: 38rpx; transform: rotate(-7deg); }.art-dot { position: absolute; right: -12rpx; top: 20rpx; width: 28rpx; height: 28rpx; border-radius: 50%; background: #BEDBD5; border: 8rpx solid #f8f2e8; }.empty-title { display: block; color: #6e5946; font-size: 29rpx; font-weight: 500; }.empty-caption { display: block; color: #aea195; font-size: 23rpx; margin-top: 18rpx; line-height: 1.8; }.browse-button,.empty-action { margin-top: 34rpx; padding: 0 35rpx; font-size: 24rpx; border-radius: 15rpx; background: white; border: 1rpx solid #e9e0d9; color: #846448; }.orders-page.page { padding:18rpx 26rpx calc(26rpx + env(safe-area-inset-bottom));background:#f8f5ef; }
.search-box { padding:12rpx 18rpx;gap:10rpx;border-radius:12rpx;background:#fffcf8;border-color:#e9e0d5; }
.search-box input { font-size:23rpx; }
.status-scroll { margin:8rpx 0 16rpx; }
.status-tab { padding:20rpx 14rpx;font-size:25rpx; }
.order-card.card { padding:20rpx 22rpx;margin-bottom:14rpx;border:1rpx solid #e8dfd2;border-radius:16rpx;background:#fffcf8;box-shadow:none; }
.order-card-heading { display:flex;justify-content:space-between;align-items:center;gap:18rpx;margin-bottom:10rpx; }
.order-number { color:#a29586;font-size:20rpx;line-height:1.5; }
.order-status { font-size:22rpx;color:#873c32;line-height:1.5;flex-shrink:0; }
.order-status.closed { color:#afa398; }
.order-name { display:block;font-size:28rpx;font-weight:600;color:#42362d;line-height:1.5; }
.order-session { display:flex;align-items:center;justify-content:space-between;gap:16rpx;margin-top:7rpx;color:#928476;font-size:22rpx;line-height:1.5; }
.order-quantity { flex-shrink:0;color:#a29484; }
.order-bottom { display:flex;align-items:center;justify-content:space-between;gap:16rpx;margin-top:14rpx;padding-top:12rpx;border-top:1rpx solid #eee6dc; }
.price-group { display:flex;align-items:baseline;gap:12rpx; }
.test-label { color:#a39483;font-size:19rpx; }
.order-amount { color:#813a30;font-size:30rpx;font-weight:600;line-height:1.4;font-variant-numeric:tabular-nums; }
.order-action { display:flex;align-items:center;gap:14rpx;min-height:44rpx;padding:0 2rpx 0 16rpx;color:#8b7661;font-size:22rpx;line-height:1.5; }
.order-action.pay { color:#873c32;font-weight:600; }
.action-arrow { color:#ad9b87;font-size:27rpx; }
.load-more { background: white; font-size: 24rpx; color: #8d7763; }.list-end { display: block; font-size: 20rpx; color: #beb2a8; text-align: center; margin: 30rpx 0; }
</style>
