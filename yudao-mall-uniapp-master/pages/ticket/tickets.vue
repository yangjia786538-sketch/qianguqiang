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

    <view v-if="error && products.length" class="refresh-warning">
      <text>刷新失败，票价及余票待更新</text>
      <button class="retry-btn" :disabled="loading" :loading="loading" @tap="load">刷新</button>
    </view>
    <view v-if="error && !products.length" class="card empty-card">
      <text class="empty-msg">{{ error }}</text>
      <button class="retry-btn" @tap="load">重新加载</button>
    </view>
    <view v-else-if="loading && !products.length" class="card empty-card">
      <text class="empty-msg">正在加载可售门票…</text>
    </view>
    <view v-else-if="!filtered.length" class="card empty-card">
      <text class="empty-msg">暂无可售门票，请稍后再来</text>
    </view>

    <view v-for="p in filtered" :key="p.id" class="card ticket-card" @tap="choose(p)">
      <view class="ticket-cover">
        <TicketCover :src="p.coverUrl" :banner="banner" mode="aspectFit" />
      </view>
      <view class="ticket-body">
        <text class="ticket-title">{{ ticketTitle(p) }}</text>
        <view class="ticket-tags">
          <text class="ticket-tag">{{ p.scheduled ? '可选场次' : '指定场次' }}</text>
          <text class="ticket-tag">现场取票</text>
        </view>
        <text v-if="p.salesText" class="ticket-sales">已售 {{ p.salesText }}</text>
        <view class="ticket-footer">
          <text
            v-if="startingPrice(p) != null"
            class="ticket-price"
            :class="{ compact: displayPrice(startingPrice(p)).length > 5 }"
          ><text class="currency">¥</text>{{ displayPrice(startingPrice(p)) }}<text class="price-unit">{{ p.scheduled ? '起' : '/' + (p.unit || '张') }}</text></text>
          <text v-else class="unavailable">暂未开放排期</text>
          <button class="reserve-ticket" :loading="opening === p.id" :disabled="!!opening || !canBuy(p)" @tap.stop="choose(p)">{{ canBuy(p) ? '选票预订' : '暂不可订' }}</button>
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
import { usePriceRefresh, usePageReads } from '@/ticket/price-refresh';
import TicketCover from '@/ticket/TicketCover.vue';
import { loadCatalog, recentCatalog } from '@/ticket/api';
import { displayPrice } from '@/ticket/booking';
import { groupCatalogProducts } from '@/ticket/catalog';
import { canBuy, startingPrice } from '@/ticket/presentation';

const banner = ref('');
const ticketTitle = p => p.goodsName || p.name.split(' · ')[0];
const simulatedPayment = ref(false); const products = ref([]); const availableOnly = ref(false); const loading = ref(false); const error = ref('');
const filtered = computed(() => products.value.filter(p => !availableOnly.value || canBuy(p)));
const opening = ref(null);
const reads = usePageReads(() => { loading.value = false; });
async function load() {
  if (loading.value) return;
  const scope = reads.start();
  loading.value = true;
  if (!products.value.length) error.value = '';
  try {
    const catalog = await loadCatalog(scope);
    if (scope.cancelled) return;
    products.value = groupCatalogProducts(catalog.products);
    error.value = '';
    banner.value = catalog.home?.bannerUrl || catalog.channel?.bannerUrl || '';
    simulatedPayment.value = Boolean(catalog.simulatedPayment);
  } catch (e) {
    if (scope.cancelled) return;
    const cached = e.kind && recentCatalog();
    if (cached) {
      products.value = groupCatalogProducts(cached.products);
      banner.value = cached.bannerUrl;
      simulatedPayment.value = Boolean(cached.simulatedPayment);
    } else if (!e.kind) {
      products.value = [];
    }
    error.value = e.message === '记录不存在或不可访问' ? '当前小程序尚未启用，请在后台添加小程序并上架门票' : e.message || '门票加载失败，请重试';
  } finally {
    reads.finish(scope);
  }
}
function choose(p) {
  if (opening.value || !canBuy(p)) return;
  opening.value = p.id;
  uni.navigateTo({
    url: `/pages/ticket/buy?id=${p.id}`,
    fail: () => uni.showToast({ title: '页面打开失败，请重试', icon: 'none' }),
    complete: () => { opening.value = null; },
  });
}
usePriceRefresh(load);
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

.refresh-warning {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 20rpx;
  padding: 10rpx 16rpx;
  border-radius: 16rpx;
  color: #834B25;
  background: #FFF7EB;
  font-size: 24rpx;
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
  display: flex;
  gap: 26rpx;
  padding: 24rpx;
  margin-bottom: 22rpx;
  border-radius: 28rpx;
  box-shadow: 0 6rpx 24rpx rgba(52, 37, 24, 0.055);
}

.ticket-card:active {
  background: #FFFCFA;
}

.ticket-cover {
  flex: none;
  align-self: center;
  width: 216rpx;
  height: 288rpx;
  border-radius: 18rpx;
  overflow: hidden;
  background: #F4F2EE;
}

.ticket-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  padding: 4rpx 0;
}

.ticket-title {
  font-size: 35rpx;
  font-weight: 600;
  color: #242320;
  line-height: 1.36;
  word-break: break-all;
}

.ticket-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx;
  margin-top: 16rpx;
}

.ticket-tag {
  padding: 4rpx 12rpx;
  border-radius: 8rpx;
  background: #FBF4E9;
  color: #885925;
  font-size: 22rpx;
  line-height: 1.45;
}

.ticket-sales {
  margin-top: 16rpx;
  color: #787570;
  font-size: 24rpx;
  line-height: 1.4;
}

.ticket-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12rpx;
  margin-top: auto;
  padding-top: 22rpx;
}

.ticket-price {
  color: #B32424;
  font-size: 44rpx;
  font-weight: 650;
  line-height: 1.15;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.ticket-price.compact {
  font-size: 35rpx;
}

.currency {
  font-size: 28rpx;
  margin-right: 3rpx;
}

.price-unit {
  margin-left: 6rpx;
  font-size: 22rpx;
  color: #787570;
  font-weight: 400;
}

.unavailable {
  color: #787570;
  font-size: 24rpx;
}

.reserve-ticket {
  flex: none;
  margin: 0 0 0 auto;
  padding: 0 26rpx;
  height: 76rpx;
  line-height: 76rpx;
  border-radius: 40rpx;
  background: #B32424;
  color: #FFFFFF;
  font-size: 27rpx;
  font-weight: 500;
}

.reserve-ticket:active {
  background: #961D1D;
}

.reserve-ticket[disabled] {
  color: #85817B;
  background: #F2F2F1;
}
</style>
