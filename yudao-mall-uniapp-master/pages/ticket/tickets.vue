<template>
  <view class="page tickets-page">
    <view class="catalog-heading"><text class="catalog-title">千古情 · 演出门票</text><text class="catalog-caption">选一场，赴千年之约</text></view>
    <view v-if="simulatedPayment" class="test-strip">测试模式 · 不会扣款，订单不可入场</view>
    <view v-if="products.length > 1" class="catalog-tools"><view class="filter-group"><button class="filter-chip" :class="{ selected: !availableOnly }" @tap="availableOnly = false">全部门票</button><button class="filter-chip" :class="{ selected: availableOnly }" @tap="availableOnly = true">当前可订</button></view><text class="catalog-count">{{ filtered.length }} 款门票</text></view>
    <view v-if="error" class="card empty"><text>{{ error }}</text><button @tap="load">重新加载</button></view>
    <view v-else-if="loading" class="card empty">正在加载可售门票…</view>
    <view v-else-if="!filtered.length" class="card empty">暂无符合条件的门票，请稍后再来</view>
    <view v-for="p in filtered" :key="p.id" class="ticket-card" @tap="choose(p)">
      <view class="ticket-main"><view class="ticket-cover"><image :src="failedCovers[p.id] ? poster : p.coverUrl || poster" mode="aspectFill" @error="failedCovers[p.id]=true" /></view><view class="ticket-copy"><text class="ticket-title">{{ ticketTitle(p) }}</text><text class="ticket-meta">{{ p.scheduled ? '日期场次可选 · 现场取票' : '指定场次 · 现场取票' }}</text><view class="ticket-price-block"><text v-if="startingPrice(p) != null" class="ticket-price"><text class="currency">¥</text>{{ money(startingPrice(p)) }}<text class="price-unit">{{ p.scheduled ? '起' : '/' + (p.unit || '张') }}</text></text><text v-else class="unavailable">暂未开放排期</text></view></view></view>
      <view class="ticket-footer"><text class="booking-caption">{{ p.scheduled ? '选择日期、场次与座位区域' : '查看票种与购票须知' }}</text><button class="reserve-ticket" :disabled="!canBuy(p)" @tap.stop="choose(p)">{{ canBuy(p) ? '选票预订' : '暂不可订' }}<text v-if="canBuy(p)" class="button-arrow">›</text></button></view>
    </view>
    <view class="booking-hint" @tap="openGuide('booking')"><TicketIcon name="shield" :size="26" /><text>购票与退票须知</text><text class="hint-arrow">›</text></view>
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
import { canBuy, startingPrice, openGuide } from '@/ticket/presentation';
import TicketIcon from '@/ticket/TicketIcon.vue';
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
.tickets-page.page { padding:24rpx 28rpx 30rpx;background:#f8f5ef; }
.catalog-heading { display:flex;flex-direction:column;gap:8rpx;padding:4rpx 2rpx 22rpx; }
.catalog-title { color:#50352b;font-family:'Songti SC','STSong',serif;font-size:34rpx;letter-spacing:2rpx;font-weight:600;line-height:1.5; }
.catalog-caption { color:#a08c76;font-size:21rpx;line-height:1.5; }
.test-strip { color:#a18864;font-size:20rpx;line-height:1.6;padding:10rpx 14rpx;background:#f3ecdf;border-radius:8rpx;margin-bottom:20rpx; }
.catalog-tools { display:flex;justify-content:space-between;align-items:center;margin:0 0 18rpx; }
.filter-group { display:flex;gap:4rpx;background:#eee7dc;padding:4rpx;border-radius:8rpx; }
.filter-chip { margin:0;background:transparent;color:#97836e;font-size:22rpx;line-height:2;padding:0 20rpx;border-radius:6rpx; }
.filter-chip.selected { background:#fffcf8;color:#7c2827; }
.catalog-count { color:#a18d77;font-size:20rpx; }
.ticket-card { background:#fffcf8;border:1rpx solid #e8dfd2;border-radius:18rpx;margin-bottom:18rpx;overflow:hidden; }
.ticket-main { display:flex;gap:22rpx;padding:24rpx; }
.ticket-cover { flex-shrink:0;width:142rpx;height:172rpx;border-radius:10rpx;overflow:hidden;background:#612928; }
.ticket-cover image { display:block;width:100%;height:100%; }
.ticket-copy { min-width:0;flex:1;display:flex;flex-direction:column;justify-content:center; }
.ticket-title { display:block;font-size:32rpx;line-height:1.5;font-weight:600;color:#493329; }
.ticket-meta { display:block;margin-top:8rpx;font-size:21rpx;line-height:1.6;color:#a18a74; }
.ticket-price-block { margin-top:16rpx; }
.ticket-price { color:#863b30;font-size:38rpx;line-height:1.3;font-weight:600;font-variant-numeric:tabular-nums; }
.currency { font-size:23rpx;margin-right:4rpx;font-weight:400; }
.price-unit { margin-left:6rpx;font-size:20rpx;color:#ac9680;font-weight:400; }
.ticket-footer { display:flex;align-items:center;justify-content:space-between;gap:16rpx;margin:0 24rpx;padding:16rpx 0 20rpx;border-top:1rpx solid #eee5d9; }
.booking-caption { font-size:20rpx;line-height:1.5;color:#a08a74; }
.reserve-ticket { flex-shrink:0;display:flex;align-items:center;justify-content:center;gap:18rpx;margin:0;padding:0 22rpx;height:60rpx;line-height:60rpx;font-size:24rpx;background:#873b32;color:#fff1dc;border-radius:10rpx; }
.button-arrow { font-size:30rpx; }
.reserve-ticket[disabled] { color:#af9e8b;background:#eee6da; }
.unavailable { color:#a18b74;font-size:23rpx; }
.booking-hint { display:flex;align-items:center;justify-content:center;gap:10rpx;color:#a18d77;font-size:21rpx;padding:10rpx 0; }
.hint-arrow { font-size:27rpx;margin-left:4rpx; }
</style>
