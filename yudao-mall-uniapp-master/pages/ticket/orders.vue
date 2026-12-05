<template>
  <view class="page orders-page">
    <view class="orders-top-bar">
      <view class="search-box">
        <TicketIcon name="search" :size="30" />
        <input v-model="query" placeholder="搜索门票名称或订单号" placeholder-class="search-placeholder" maxlength="80" confirm-type="search" @confirm="reload" />
        <text v-if="query" class="search-clear" @tap="clearSearch">清除</text>
        <text class="search-submit" @tap="reload">搜索</text>
      </view>
      <scroll-view class="status-scroll" scroll-x>
        <view class="status-tabs">
          <view v-for="tab in orderTabs" :key="tab.key" class="status-tab" :class="{ active: selected === tab.key }" @tap="changeTab(tab.key)">
            <text>{{ tab.label }}</text>
            <view v-if="selected === tab.key" class="tab-indicator" />
          </view>
        </view>
      </scroll-view>
    </view>

    <view class="orders-content">
      <view v-if="!loggedIn" class="card empty-state">
        <view class="empty-art"><TicketIcon name="mine" :size="68" /></view>
        <text class="empty-title">登录查看我的订单</text>
        <text class="empty-caption">登录后即可查看已购门票与现场取票信息</text>
        <button class="primary empty-action" @tap="login">立即登录</button>
      </view>
      <view v-else-if="error" class="card empty-state">
        <text class="empty-title">订单暂时未能加载</text>
        <text class="empty-caption">{{ error }}</text>
        <button class="retry-action" @tap="reload">重新加载</button>
      </view>
      <view v-else-if="!orders.length" class="card empty-state">
        <view class="empty-art"><TicketIcon :name="loading ? 'search' : 'ticket'" :size="68" /></view>
        <text class="empty-title">{{ loading ? '正在加载订单…' : query ? '没有找到相关订单' : '暂无相关订单' }}</text>
        <text class="empty-caption">{{ query ? '请尝试其他门票名称或订单号' : '预订门票后，订单与取票信息将显示在此处' }}</text>
        <button v-if="!loading" class="browse-button" @tap="openTickets">去选票预订</button>
      </view>

      <view v-for="o in orders" :key="o.id" class="card order-card" @tap="open(o)">
        <view class="order-card-heading">
          <text class="order-number">单号尾号 {{ o.id.slice(-8).toUpperCase() }}</text>
          <text class="order-status" :class="{ closed: o.status === 'CLOSED', waiting: o.status === 'WAITING' }">{{ statusText(o) }}</text>
        </view>
        <text class="order-name">{{ o.productName }}</text>
        <view class="order-session">
          <text class="session-text">{{ o.sessionLabel }}</text>
          <text class="order-quantity">× {{ o.quantity }}{{ o.unit || '张' }}</text>
        </view>
        <view class="order-bottom">
          <view class="price-group">
            <text v-if="o.simulatedPayment" class="test-label">测试</text>
            <text class="order-amount"><text class="amount-symbol">¥</text>{{ money(o.amount) }}</text>
          </view>
          <view class="order-action" :class="{ pay: o.status === 'WAITING', ready: canShowPickup(o) }">
            <text>{{ orderActionText(o) }}</text>
            <text v-if="o.status !== 'WAITING'" class="action-arrow">›</text>
          </view>
        </view>
      </view>

      <button v-if="hasMore" class="load-more" :loading="loading" :disabled="loading" @tap="loadMore">加载更多</button>
      <text v-if="orders.length && !hasMore" class="list-end">已显示全部订单</text>
    </view>
  </view>
</template>
<script setup>
import { ref } from 'vue';
import { onLoad, onShow, onPullDownRefresh } from '@dcloudio/uni-app';
import { hasLogin, loadOrders, money, statusText, canShowPickup, orderActionText } from '@/ticket/api';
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
onLoad(params => { const state = ({ READY: 'PAID', PICKED: 'COMPLETED' })[params.state] || params.state; if (orderTabs.some(tab => tab.key === state)) selected.value = state; });
onShow(reload); onPullDownRefresh(reload);
</script>
<style scoped>
.orders-page.page {
  padding: 0 0 calc(40rpx + env(safe-area-inset-bottom));
  background: #F5F6F7;
}

.orders-top-bar {
  background: #FFFFFF;
  padding: 12rpx 24rpx 0;
  border-bottom: 1rpx solid #EFEFF2;
}

.search-box {
  display: flex;
  align-items: center;
  gap: 12rpx;
  background: #F5F6F7;
  border-radius: 999rpx;
  padding: 0 24rpx;
  height: 72rpx;
}

.search-box input {
  flex: 1;
  min-width: 0;
  font-size: 25rpx;
  color: #1D2129;
  height: 72rpx;
}

.search-placeholder {
  color: #86909C;
}

.search-clear {
  color: #86909C;
  font-size: 23rpx;
  padding: 8rpx 6rpx;
}

.search-submit {
  color: #B32424;
  font-size: 24rpx;
  font-weight: 500;
  padding: 8rpx 4rpx 8rpx 12rpx;
}

.status-scroll {
  width: 100%;
  margin-top: 6rpx;
  white-space: nowrap;
}

.status-tabs {
  display: flex;
  justify-content: space-between;
  min-width: 100%;
}

.status-tab {
  position: relative;
  flex-shrink: 0;
  text-align: center;
  padding: 20rpx 14rpx 22rpx;
  font-size: 26rpx;
  color: #86909C;
}

.status-tab.active {
  color: #1D2129;
  font-weight: 600;
}

.tab-indicator {
  position: absolute;
  bottom: 4rpx;
  left: 50%;
  width: 32rpx;
  height: 5rpx;
  transform: translateX(-50%);
  border-radius: 999rpx;
  background: #B32424;
}

.orders-content {
  padding: 24rpx 24rpx 0;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 88rpx 36rpx 80rpx;
}

.empty-art {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 128rpx;
  height: 128rpx;
  border-radius: 50%;
  background: #F5F6F7;
  margin-bottom: 28rpx;
}

.empty-title {
  display: block;
  color: #1D2129;
  font-size: 30rpx;
  font-weight: 600;
}

.empty-caption {
  display: block;
  color: #86909C;
  font-size: 24rpx;
  margin-top: 10rpx;
  line-height: 1.65;
  max-width: 460rpx;
}

.empty-action {
  margin-top: 32rpx;
  padding: 0 52rpx;
  height: 78rpx;
  line-height: 78rpx;
  font-size: 27rpx;
}

.browse-button,
.retry-action {
  margin-top: 32rpx;
  padding: 0 44rpx;
  height: 74rpx;
  line-height: 74rpx;
  font-size: 26rpx;
  font-weight: 500;
  border-radius: 37rpx;
  background: #FDF2F2;
  color: #B32424;
}

.order-card.card {
  padding: 26rpx 28rpx;
  margin-bottom: 20rpx;
}

.order-card:active {
  opacity: 0.94;
}

.order-card-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
  margin-bottom: 14rpx;
}

.order-number {
  color: #86909C;
  font-size: 22rpx;
  font-variant-numeric: tabular-nums;
}

.order-status {
  padding: 4rpx 14rpx;
  border-radius: 8rpx;
  font-size: 21rpx;
  font-weight: 500;
  background: #FDF2F2;
  color: #B32424;
  flex-shrink: 0;
}

.order-status.waiting {
  background: #FFF7E8;
  color: #B26B00;
}

.order-status.closed {
  background: #F2F3F5;
  color: #86909C;
  font-weight: 400;
}

.order-name {
  display: block;
  font-size: 30rpx;
  font-weight: 600;
  color: #1D2129;
  line-height: 1.4;
}

.order-session {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 8rpx;
  color: #86909C;
  font-size: 23rpx;
  line-height: 1.5;
}

.session-text {
  font-variant-numeric: tabular-nums;
}

.order-quantity {
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
}

.order-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 20rpx;
  padding-top: 18rpx;
  border-top: 1rpx solid #F0F1F5;
}

.price-group {
  display: flex;
  align-items: center;
  gap: 10rpx;
}

.test-label {
  padding: 2rpx 10rpx;
  border-radius: 6rpx;
  background: #F2F3F5;
  color: #86909C;
  font-size: 19rpx;
}

.order-amount {
  color: #1D2129;
  font-size: 33rpx;
  font-weight: 600;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
}

.amount-symbol {
  font-size: 22rpx;
  margin-right: 2rpx;
}

.order-action {
  display: inline-flex;
  align-items: center;
  gap: 6rpx;
  height: 56rpx;
  line-height: 56rpx;
  padding: 0 22rpx;
  border-radius: 28rpx;
  background: #F2F3F5;
  color: #4E5969;
  font-size: 23rpx;
}

.order-action.ready {
  background: #FDF2F2;
  color: #B32424;
  font-weight: 500;
}

.order-action.pay {
  background: #B32424;
  color: #FFFFFF;
  font-weight: 500;
  padding: 0 26rpx;
}

.action-arrow {
  font-size: 24rpx;
  opacity: 0.7;
}

.load-more {
  margin-top: 12rpx;
  height: 78rpx;
  line-height: 78rpx;
  border-radius: 39rpx;
  background: #FFFFFF;
  font-size: 25rpx;
  color: #4E5969;
}

.list-end {
  display: block;
  font-size: 22rpx;
  color: #C9CDD4;
  text-align: center;
  margin: 28rpx 0 12rpx;
}
</style>
