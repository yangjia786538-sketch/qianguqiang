<template>
  <view class="page tickets-page">
    <view v-if="simulatedPayment" class="test-strip">
      <text class="test-copy">测试模式 · 模拟支付不扣款，订单不可入场</text>
    </view>

    <view v-if="products.length > 1" class="catalog-tools">
      <view class="filter-group">
        <view class="filter-tab" :class="{ selected: !availableOnly }" @tap="availableOnly = false">
          <text>全部门票</text>
        </view>
        <view class="filter-tab" :class="{ selected: availableOnly }" @tap="availableOnly = true">
          <text>当前可订</text>
        </view>
      </view>
      <text class="catalog-count">共 {{ filtered.length }} 款</text>
    </view>

    <view v-if="error" class="card empty-card">
      <text class="empty-msg">{{ error }}</text>
      <button class="retry-btn" @tap="load">重新加载</button>
    </view>
    <view v-else-if="loading" class="card empty-card">
      <text class="empty-msg">正在加载可售门票…</text>
    </view>
    <view v-else-if="!filtered.length" class="card empty-card">
      <text class="empty-msg">暂无可售门票，请稍后再来</text>
    </view>

    <view v-for="p in filtered" :key="p.id" class="card ticket-card" @tap="choose(p)">
      <view class="ticket-cover">
        <image class="cover-img" :src="failedCovers[p.id] ? poster : p.coverUrl || poster" mode="aspectFill" lazy-load @error="failedCovers[p.id]=true" />
      </view>
      <view class="ticket-body">
        <view class="ticket-head">
          <text class="ticket-title">{{ ticketTitle(p) }}</text>
          <text class="ticket-tag">{{ p.scheduled ? '可选场次' : '指定场次' }}</text>
        </view>
        <text class="ticket-desc">{{ p.scheduled ? '在线选定日期、场次与座位区域 · 现场取纸质票' : '查看票种详情与须知 · 现场取纸质票' }}</text>
        <view class="ticket-footer">
          <view class="price-wrap">
            <text v-if="startingPrice(p) != null" class="ticket-price"><text class="currency">¥</text>{{ money(startingPrice(p)) }}<text class="price-unit">{{ p.scheduled ? ' 起' : ' /' + (p.unit || '张') }}</text></text>
            <text v-else class="unavailable">暂未开放排期</text>
            <view v-if="p.salesText" class="ticket-sales">
              <text>已售</text>
              <text class="sales-quantity">{{ p.salesText }}</text>
            </view>
          </view>
          <button class="reserve-ticket" :disabled="!canBuy(p)" @tap.stop="choose(p)">{{ canBuy(p) ? '选票预订' : '暂不可订' }}</button>
        </view>
      </view>
    </view>

    <!-- #ifdef H5 -->
    <TicketNav current="tickets" />
    <!-- #endif -->
  </view>
</template>
<script setup>
// #ifdef H5
import TicketNav from '@/ticket/TicketNav.vue';
// #endif
import { ref, computed } from 'vue';
import { onShow, onPullDownRefresh } from '@dcloudio/uni-app';
import { loadCatalog, money } from '@/ticket/api';
import { groupCatalogProducts } from '@/ticket/catalog';
import { canBuy, startingPrice } from '@/ticket/presentation';

const poster = '/static/ticket/art/changan-hero-v1.jpg';
const ticketTitle = p => p.name.split(' · ')[0];
const failedCovers = ref({});
const simulatedPayment = ref(false); const products = ref([]); const availableOnly = ref(false); const loading = ref(false); const error = ref('');
const filtered = computed(() => products.value.filter(p => !availableOnly.value || canBuy(p)));
async function load() {
  if (loading.value) return;
  loading.value = true; error.value = '';
  try { const catalog = await loadCatalog(); products.value = groupCatalogProducts(catalog.products); simulatedPayment.value = Boolean(catalog.simulatedPayment); } catch (e) { error.value = e.message === '记录不存在或不可访问' ? '当前小程序尚未启用，请在后台添加小程序并上架门票' : e.message; }
  finally { loading.value = false; uni.stopPullDownRefresh(); }
}
function choose(p) { if (canBuy(p)) uni.navigateTo({ url: `/pages/ticket/buy?id=${p.id}` }); }
onShow(load); onPullDownRefresh(load);
</script>
<style scoped>
.tickets-page.page {
  padding: 24rpx 24rpx calc(48rpx + env(safe-area-inset-bottom));
  background: #F5F6F7;
}

.test-strip {
  padding: 14rpx 22rpx;
  background: #FFFFFF;
  border-radius: 14rpx;
  margin-bottom: 20rpx;
  text-align: center;
}

.test-copy {
  color: #86909C;
  font-size: 22rpx;
  line-height: 1.5;
}

.catalog-tools {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20rpx;
}

.filter-group {
  display: inline-flex;
  gap: 12rpx;
}

.filter-tab {
  padding: 10rpx 24rpx;
  border-radius: 999rpx;
  background: #FFFFFF;
  color: #4E5969;
  font-size: 24rpx;
}

.filter-tab.selected {
  background: #FDF2F2;
  color: #B32424;
  font-weight: 500;
}

.catalog-count {
  color: #86909C;
  font-size: 22rpx;
}

.empty-card {
  padding: 96rpx 36rpx;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 24rpx;
}

.empty-msg {
  color: #86909C;
  font-size: 26rpx;
  line-height: 1.7;
}

.retry-btn {
  margin: 0;
  padding: 0 36rpx;
  height: 68rpx;
  line-height: 68rpx;
  border-radius: 34rpx;
  background: #FDF2F2;
  color: #B32424;
  font-size: 25rpx;
  font-weight: 500;
}

.ticket-card {
  margin-bottom: 20rpx;
}

.ticket-card:active {
  opacity: 0.96;
}

.ticket-cover {
  width: 100%;
  height: 360rpx;
  background: #ECEEF2;
  overflow: hidden;
}

.cover-img {
  display: block;
  width: 100%;
  height: 100%;
}

.ticket-body {
  padding: 28rpx 30rpx 26rpx;
}

.ticket-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
}

.ticket-title {
  font-size: 34rpx;
  font-weight: 600;
  color: #1D2129;
  line-height: 1.35;
}

.ticket-tag {
  flex-shrink: 0;
  padding: 4rpx 14rpx;
  border-radius: 8rpx;
  background: #F2F3F5;
  color: #4E5969;
  font-size: 21rpx;
  line-height: 1.5;
}

.ticket-desc {
  display: block;
  margin-top: 10rpx;
  font-size: 24rpx;
  color: #86909C;
  line-height: 1.55;
}

.ticket-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
  margin-top: 24rpx;
  padding-top: 22rpx;
  border-top: 1rpx solid #F0F1F5;
}

.price-wrap {
  display: flex;
  flex: 1;
  min-width: 0;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 8rpx 14rpx;
}

.ticket-sales {
  display: inline-flex;
  align-items: baseline;
  gap: 6rpx;
  padding: 4rpx 10rpx;
  border-radius: 8rpx;
  background: #F8ECE8;
  color: #754438;
  font-size: 26rpx;
  font-weight: 500;
  line-height: 1.4;
  white-space: nowrap;
}

.sales-quantity {
  color: #A82424;
  font-weight: 700;
}

.ticket-price {
  color: #B32424;
  font-size: 38rpx;
  font-weight: 600;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
}

.currency {
  font-size: 24rpx;
  margin-right: 4rpx;
}

.price-unit {
  font-size: 22rpx;
  color: #86909C;
  font-weight: 400;
}

.unavailable {
  color: #86909C;
  font-size: 25rpx;
}

.reserve-ticket {
  flex-shrink: 0;
  margin: 0;
  padding: 0 34rpx;
  height: 68rpx;
  line-height: 68rpx;
  border-radius: 34rpx;
  background: #B32424;
  color: #FFFFFF;
  font-size: 26rpx;
  font-weight: 500;
}

.reserve-ticket:active {
  background: #961D1D;
}

.reserve-ticket[disabled] {
  color: #C9CDD4;
  background: #F2F3F5;
}

.guide-row:active {
  opacity: 0.75;
}

</style>
