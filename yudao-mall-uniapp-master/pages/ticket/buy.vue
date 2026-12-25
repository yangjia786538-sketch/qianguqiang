<template>
  <view class="detail-page">
    <view v-if="simulatedPayment && product" class="simulation-strip">
      <text class="sim-text">测试模式 · 模拟支付，不会真实扣款</text>
    </view>

    <view v-if="error" class="empty-state">
      <text class="empty-text">{{ error }}</text>
      <button class="retry-button" @tap="load()">重新加载</button>
    </view>
    <view v-else-if="!product" class="empty-state">
      <text class="empty-text">正在加载门票…</text>
    </view>
    <template v-else>
      <!-- Two-step flow header -->
      <view class="step-bar">
        <view class="step-item active">
          <text class="step-dot">1</text>
          <text class="step-label">选择票档</text>
        </view>
        <view class="step-line" />
        <view class="step-item">
          <text class="step-dot muted">2</text>
          <text class="step-label muted">填取票人并付款</text>
        </view>
      </view>

      <!-- 1. Product Header Card -->
      <view class="product-card">
        <view class="product-image">
          <TicketCover :src="product.coverUrl" :banner="banner" mode="aspectFill" />
        </view>
        <view class="product-info">
          <view class="product-title-row">
            <text class="product-title">{{ title }}</text>
            <text class="official-badge">官方直售</text>
          </view>
          <text class="product-subtitle">{{ product.experience || '大型演出门票 · 现场领取纸质票' }}</text>
          <view v-if="mapImages.length" class="map-chip-row">
            <button v-for="image in mapImages" :key="image.key" class="map-chip" hover-class="map-chip-pressed" @tap="previewTicketMap(image.key)">
              <TicketIcon :name="image.icon" :size="28" light />
              <text class="map-chip-text">{{ image.label }}</text>
            </button>
          </view>
          <view v-else class="product-meta">
            <view class="meta-pill">
              <view class="meta-dot" />
              <text>{{ product.scheduled ? '可选日期场次' : '指定场次' }}</text>
            </view>
            <text class="meta-note">一证可购多张</text>
          </view>
        </view>
      </view>

      <!-- 2. Compact entry to the full purchase notice -->
      <button class="notice-banner" hover-class="notice-banner-pressed" @tap="noticeSheetOpen = true">
        <view class="notice-banner-head">
          <view class="notice-banner-title-wrap">
            <view class="notice-icon-badge">
              <text class="notice-icon-mark">i</text>
            </view>
            <text class="notice-banner-title">购票须知 · 下单前必看</text>
          </view>
          <view class="notice-banner-more">
            <text class="notice-more-text">完整须知</text>
            <text class="notice-more-arrow">›</text>
          </view>
        </view>
      </button>

      <!-- 3. Unified Selection Card -->
      <view id="booking-options" class="selection-card">
        <template v-if="product.scheduled">
          <view class="block-heading">
            <text class="heading-text">选择日期</text>
            <text class="block-hint tabular">{{ selectedDate || '请选择出行日期' }}</text>
          </view>
          <view class="date-picker-row" :class="{ 'few-dates': quickDates.length <= 3 }">
            <view class="date-strip-wrap">
              <scroll-view class="date-strip" scroll-x>
                <view class="date-strip-inner">
                  <button
                    v-for="cell in quickDates"
                    :key="cell.date"
                    class="date-option"
                    :class="{ active: selectedDate === cell.date }"
                    :disabled="!cell.available || loading"
                    @tap="chooseDate(cell)"
                  >
                    <text class="date-week">{{ weekday(cell.date) }}</text>
                    <text class="date-number">{{ cell.date.slice(5) }}</text>
                    <text class="date-price">{{ cell.available ? '¥' + displayPrice(cell.price) + '起' : '未开售' }}</text>
                  </button>
                </view>
              </scroll-view>
              <view class="date-fade" />
            </view>
            <button class="calendar-entry" @tap="calendarOpen = true">
              <text class="calendar-entry-label">更多</text>
              <text class="calendar-entry-label">日期</text>
              <text class="calendar-entry-arrow">›</text>
            </button>
          </view>
          <view v-if="calendarError" class="inline-error">
            <text>{{ calendarError }}</text>
            <text class="inline-retry" @tap="load()">重新加载</text>
          </view>
          <view v-if="loading && !slots.length" class="loading-note">正在读取场次与价格…</view>

          <view class="block-heading session-heading">
            <text class="heading-text">选择场次</text>
            <text class="block-hint">演出开场时间</text>
          </view>
          <view v-if="!selectedDate" class="section-placeholder">请先选择出行日期</view>
          <view v-else-if="!times.length" class="section-placeholder">该日期暂无可售场次，请更换日期</view>
          <view v-else class="session-list" :class="{ 'two-sessions': times.length <= 2 }">
            <button
              v-for="time in times"
              :key="time"
              class="session-option"
              :class="{ active: selectedTime === time }"
              @tap="chooseTime(time)"
            >
              <text class="session-time">{{ time }}</text>
              <text class="session-unit">场</text>
            </button>
          </view>
        </template>

        <!-- Ticket Tier Section with Seat Filter + Structured Full-Width Cards -->
        <view class="block-heading ticket-heading" :class="{ 'first-block': !product.scheduled }">
          <text class="heading-text">选择票档</text>
          <view v-if="seatGroups.length > 1 && (!product.scheduled || selectedTime)" class="seat-filter">
            <view
              v-for="tab in seatFilterTabs"
              :key="tab"
              class="seat-filter-tab"
              :class="{ active: seatFilter === tab }"
              @tap="seatFilter = tab"
            >
              <text>{{ tab }}</text>
            </view>
          </view>
          <text v-else class="block-hint">{{ product.scheduled && !selectedTime ? '请选择座位区域' : options.length + '个区域可订' }}</text>
        </view>

        <view v-if="product.scheduled && !selectedTime" class="section-placeholder">选择日期、场次后查看区域价格</view>
        <view v-else-if="!visibleOptions.length" class="section-placeholder">当前场次暂无可售区域</view>
        <view v-else class="ticket-list">
          <button
            v-for="item in visibleOptions"
            :key="item.option.product.id"
            class="ticket-row-card"
            :class="{ active: selectedProductId === item.option.product.id }"
            @tap="selectVariant(item.option.product.id)"
          >
            <view class="ticket-row-left">
              <view class="ticket-title-line">
                <text v-if="item.meta.seat" class="seat-badge" :class="item.meta.isGold ? 'gold' : 'vip'">{{ item.meta.seat }}</text>
                <text class="ticket-name" :class="{ 'with-seat': item.meta.seat }">{{ item.meta.title }}</text>
                <text v-if="item.option.available <= 5" class="ticket-stock">仅剩{{ item.option.available }}{{ item.option.product.unit || '张' }}</text>
              </view>
              <text v-if="item.subtitle" class="ticket-sub">{{ item.subtitle }}</text>
            </view>
            <view class="ticket-row-right">
              <view class="price-col">
                <view class="ticket-price">
                  <text class="price-symbol">¥</text>
                  <text class="price-val">{{ displayPrice(item.option.price) }}</text>
                </view>
                <text class="price-unit">/{{ item.option.product.unit || '张' }}</text>
              </view>
              <view class="radio-circle" :class="{ checked: selectedProductId === item.option.product.id }">
                <text v-if="selectedProductId === item.option.product.id" class="radio-check">✓</text>
              </view>
            </view>
          </button>
        </view>

        <!-- Quantity Stepper -->
        <view class="quantity-divider">
          <view class="quantity-info">
            <text class="compact-title">购买数量</text>
            <text class="quantity-caption">{{ chosen ? '最多可购 ' + maxQuantity + ' ' + (chosen.product.unit || '张') : '请先选择门票区域' }}</text>
          </view>
          <view class="quantity-control">
            <button class="qty-btn" :disabled="!chosen || quantity <= 1" @tap="changeQuantity(-1)">−</button>
            <text class="qty-value">{{ quantity }}</text>
            <button class="qty-btn" :disabled="!chosen || quantity >= maxQuantity" @tap="changeQuantity(1)">＋</button>
          </view>
        </view>
      </view>

      <!-- Sticky Bottom Bar -->
      <view class="booking-bar">
        <view v-if="chosen" class="checkout-summary-bar">
          <text class="checkout-summary">已选：{{ chosenSummary }}</text>
        </view>
        <view class="checkout-row">
          <view class="checkout-total">
            <text class="total-caption">预估总价<text v-if="chosen"> · {{ quantity }}{{ chosen.product.unit || '张' }}</text></text>
            <text v-if="total == null" class="checkout-placeholder">请先选择票档</text>
            <text v-else class="checkout-price"><text class="checkout-symbol">¥</text>{{ displayPrice(total) }}</text>
          </view>
          <button class="next-button" :class="{ pending: !chosen }" :disabled="opening || loading || !!calendarError" :loading="opening" @tap="goConfirm">
            <text>下一步，填取票人</text>
            <text class="next-arrow">›</text>
          </button>
        </view>
      </view>

      <!-- Calendar Bottom Sheet -->
      <view v-if="calendarOpen" class="sheet-overlay" @tap="calendarOpen = false">
        <view class="sheet-panel" @tap.stop>
          <view class="sheet-handle" />
          <view class="sheet-title">
            <text>选择游玩日期</text>
            <text class="sheet-close" @tap="calendarOpen = false">×</text>
          </view>
          <view class="month-control">
            <button class="month-btn" :disabled="loading || month <= today.slice(0, 7)" @tap="turnMonth(-1)">‹</button>
            <text class="month-label">{{ month.replace('-', '年') }}月</text>
            <button class="month-btn" :disabled="loading || month >= lastMonth" @tap="turnMonth(1)">›</button>
          </view>
          <view v-if="loading" class="loading-note sheet-loading">正在加载价格日历…</view>
          <view v-else class="calendar-grid">
            <text v-for="w in ['日', '一', '二', '三', '四', '五', '六']" :key="w" class="weekday">{{ w }}</text>
            <button
              v-for="(cell, index) in calendarDays"
              :key="cell.date || 'blank' + index"
              class="calendar-day"
              :class="{ active: !!cell.date && selectedDate === cell.date, blank: !cell.date }"
              :disabled="!cell.available"
              @tap="chooseDate(cell); calendarOpen = false"
            >
              <text class="day-num">{{ cell.date ? Number(cell.date.slice(-2)) : '' }}</text>
              <text class="calendar-price">{{ cell.available ? '¥' + displayPrice(cell.price) : '' }}</text>
            </button>
          </view>
          <text class="calendar-caption">仅可选择有价格的可售日期</text>
        </view>
      </view>

      <!-- Full Purchase Notice Bottom Sheet -->
      <NoticeSheet :visible="noticeSheetOpen" :product="activeNoticeProduct" @close="noticeSheetOpen = false" />
    </template>
  </view>
</template>

<script setup>
import { ref, computed, watch } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import { usePriceRefresh, usePageReads } from '@/ticket/price-refresh';
import TicketIcon from '@/ticket/TicketIcon.vue';
import TicketCover from '@/ticket/TicketCover.vue';
import NoticeSheet from '@/ticket/NoticeSheet.vue';
import { loadCatalog, loadCalendar, loadCalendars, showError } from '@/ticket/api';
import { relatedCatalogProducts } from '@/ticket/catalog';
import { productMapImages } from '@/ticket/product-maps';
import {
  baseProductTitle,
  ticketName,
  ticketKind,
  parseTicketMeta,
  ticketEligibility,
  displayPrice,
  formatWeekday,
  saveBookingDraft,
} from '@/ticket/booking';

const quantity = ref(1);
const banner = ref('');
const product = ref(null);
const variants = ref([]);
const slots = ref([]);
const selectedDate = ref('');
const selectedTime = ref('');
const selectedProductId = ref(null);
const seatFilter = ref('全部');
const today = ref('');
const month = ref('');
const serverTime = ref('');
const loading = ref(false);
const error = ref('');
const calendarError = ref('');
const calendarOpen = ref(false);
const noticeSheetOpen = ref(false);
const simulatedPayment = ref(false);

let entryId = '';
let incomingSlot = '';
let incomingMonth = '';

const title = computed(() => baseProductTitle(product.value));
const mapImages = computed(() => productMapImages(product.value));
const lastMonth = computed(() => (today.value ? String(Number(today.value.slice(0, 4)) + 1) + today.value.slice(4, 7) : ''));

const usable = s => s.available > 0 && s.saleEndAt > serverTime.value && s.performanceDate >= today.value;

// Index once per refresh, instead of scanning the entire month for each date and ticket.
const byDate = computed(() => {
  const dates = new Map();
  for (const slot of slots.value) {
    if (!usable(slot)) continue;
    let day = dates.get(slot.performanceDate);
    if (!day) {
      day = { minPrice: slot.price, sessions: new Map() };
      dates.set(slot.performanceDate, day);
    }
    day.minPrice = Math.min(day.minPrice, slot.price);
    if (!day.sessions.has(slot.sessionTime)) day.sessions.set(slot.sessionTime, new Map());
    day.sessions.get(slot.sessionTime).set(slot.productId, slot);
  }
  return dates;
});
const daySessions = computed(() => byDate.value.get(selectedDate.value)?.sessions);
const times = computed(() => Array.from(daySessions.value?.keys() || []).sort());

const options = computed(() =>
  variants.value.flatMap(p => {
    if (!p.scheduled) {
      return Number(p.available) > 0 ? [{ product: p, available: Number(p.available), price: p.price, slot: null }] : [];
    }
    const slot = daySessions.value?.get(selectedTime.value)?.get(p.id);
    return slot ? [{ product: p, available: Number(slot.available), price: slot.price, slot }] : [];
  }),
);

const hasTicketTypes = computed(() => new Set(options.value.map(o => ticketKind(o.product)).filter(Boolean)).size > 1);

const decoratedOptions = computed(() =>
  options.value.map(option => ({
    option,
    meta: parseTicketMeta(option.product),
    subtitle: ticketEligibility(option.product, hasTicketTypes.value),
  })),
);

const seatGroups = computed(() => [...new Set(decoratedOptions.value.map(item => item.meta.seat).filter(Boolean))]);
const seatFilterTabs = computed(() => ['全部', ...seatGroups.value]);

watch(seatGroups, groups => {
  if (seatFilter.value !== '全部' && !groups.includes(seatFilter.value)) {
    seatFilter.value = '全部';
  }
});

const visibleOptions = computed(() => {
  if (seatFilter.value === '全部') return decoratedOptions.value;
  return decoratedOptions.value.filter(item => item.meta.seat === seatFilter.value);
});

const chosen = computed(() => options.value.find(o => o.product.id === selectedProductId.value));
const maxQuantity = computed(() => (chosen.value ? Math.min(10, chosen.value.available) : 1));
const total = computed(() => (chosen.value ? chosen.value.price * quantity.value : null));

const activeNoticeProduct = computed(() => chosen.value?.product || product.value);

const chosenSummary = computed(() => {
  if (!chosen.value) return '';
  const parts = [];
  if (selectedDate.value) parts.push(selectedDate.value.slice(5));
  if (selectedTime.value) parts.push(selectedTime.value + '场');
  parts.push(ticketName(chosen.value.product));
  parts.push(quantity.value + (chosen.value.product.unit || '张'));
  return parts.join(' · ');
});

const calendarDays = computed(() => {
  if (!month.value) return [];
  const [year, m] = month.value.split('-').map(Number);
  const offset = new Date(year, m - 1, 1).getDay();
  return [
    ...Array.from({ length: offset }, () => ({ date: '', available: false })),
    ...Array.from({ length: new Date(year, m, 0).getDate() }, (_, i) => {
      const date = month.value + '-' + String(i + 1).padStart(2, '0');
      const day = byDate.value.get(date);
      return { date, available: !!day, price: day?.minPrice ?? null };
    }),
  ];
});

const quickDates = computed(() => calendarDays.value.filter(c => c.date >= today.value && c.available).slice(0, 10));

function weekday(date) {
  return formatWeekday(date, today.value);
}

function previewTicketMap(key) {
  const image = mapImages.value.find(item => item.key === key);
  if (!image) return;
  uni.previewImage({
    urls: mapImages.value.map(item => item.url),
    current: image.url,
    fail: () => showError(new Error(image.label + '暂时无法打开，请稍后重试')),
  });
}

onLoad(({ id, scheduleId, month: requestedMonth }) => {
  entryId = id;
  incomingSlot = scheduleId || '';
  incomingMonth = requestedMonth || '';
});

const reads = usePageReads(() => { loading.value = false; });
const opening = ref(false);

// New servers advertise their limit. Older servers keep the bounded single-ticket path.
async function readSlots(items, requestedMonth, batchSize, scope) {
  const ids = items.filter(p => p.scheduled).map(p => p.id);
  const limit = Number.isInteger(batchSize) && batchSize > 1 ? Math.min(40, batchSize) : 1;
  const chunks = [];
  for (let i = 0; i < ids.length; i += limit) chunks.push(ids.slice(i, i + limit));
  const results = [];
  let index = 0;
  async function worker() {
    while (!scope.cancelled && index < chunks.length) {
      const i = index++;
      const chunk = chunks[i];
      const single = chunk.length === 1;
      const result = single
        ? await loadCalendar(chunk[0], requestedMonth, scope)
        : await loadCalendars(chunk, requestedMonth, scope);
      if (scope.cancelled) return;
      const rows = single ? result.rows.map(row => ({ ...row, productId: chunk[0] })) : result.rows;
      if (!rows.every(row => chunk.includes(row.productId))) throw new Error('场次信息有变，请刷新');
      results[i] = { rows, today: result.today, serverTime: result.serverTime };
    }
  }
  await Promise.all(Array.from({ length: Math.min(3, chunks.length) }, worker));
  return results;
}

usePriceRefresh(load, 120000);

async function load() {
  if (loading.value) return;
  const scope = reads.start();
  loading.value = true;
  const previous = chosen.value;
  let readingCalendar = false;
  try {
    error.value = '';
    calendarError.value = '';
    const c = await loadCatalog(scope);
    if (scope.cancelled) return;
    const found = c.products.find(p => String(p.id) === String(entryId));
    if (!found) throw new Error('门票已下架，请返回重新选票');
    const items = relatedCatalogProducts(c.products, found);
    const currentMonth = c.today.slice(0, 7);
    const requested = month.value || incomingMonth;
    const nextMonth = /^\d{4}-\d{2}$/.test(requested) && requested >= currentMonth ? requested : currentMonth;
    readingCalendar = found.scheduled;
    const results = found.scheduled ? await readSlots(items, nextMonth, c.calendarBatchSize, scope) : [];
    if (scope.cancelled) return;
    product.value = found;
    banner.value = c.home?.bannerUrl || c.channel?.bannerUrl || '';
    simulatedPayment.value = Boolean(c.simulatedPayment);
    today.value = results[0]?.today || c.today;
    month.value = nextMonth;
    variants.value = items;
    slots.value = results.flatMap(result => result.rows);
    serverTime.value = results[0]?.serverTime || '';
    loading.value = false;
    if (found.scheduled) {
      if (incomingSlot) {
        const slot = slots.value.find(s => String(s.id) === String(incomingSlot) && s.productId === found.id && usable(s));
        incomingSlot = '';
        if (slot) {
          selectedDate.value = slot.performanceDate;
          selectedTime.value = slot.sessionTime;
          selectedProductId.value = found.id;
        } else {
          selectedDate.value = '';
          selectedTime.value = '';
          selectedProductId.value = null;
          showError(new Error('原场次已不可订，请重新选择'));
        }
        return;
      }
      if (selectedDate.value && (!times.value.length || (selectedTime.value && !times.value.includes(selectedTime.value)))) {
        if (!times.value.length) selectedDate.value = '';
        selectedTime.value = '';
        selectedProductId.value = null;
        quantity.value = 1;
        showError(new Error('场次已变化，请重新选择'));
        return;
      }
      if (!selectedDate.value && quickDates.value.length) chooseDate(quickDates.value[0]);
    } else if (options.value.length === 1) {
      selectedProductId.value = found.id;
    }
    if (selectedProductId.value != null && (!chosen.value || quantity.value > maxQuantity.value ||
      (previous && previous.slot?.id !== chosen.value.slot?.id))) {
      selectedProductId.value = null;
      quantity.value = 1;
      showError(new Error('所选票档或余票已变化，请重新选择'));
    } else if (previous && chosen.value && previous.price !== chosen.value.price) {
      showError(new Error('票价已更新，请核对最新金额'));
    }
  } catch (e) {
    if (scope.cancelled) return;
    if (readingCalendar && product.value) {
      slots.value = [];
      calendarError.value = e.message || '日历加载失败，请重试';
    } else {
      error.value = e.message || '门票加载失败，请重试';
    }
  } finally {
    reads.finish(scope);
  }
}

function chooseDate(cell) {
  if (loading.value || !cell.available) return;
  quantity.value = 1;
  selectedDate.value = cell.date;
  selectedTime.value = '';
  selectedProductId.value = null;
  if (times.value.length) chooseTime(times.value[0]);
}

function chooseTime(time) {
  if (loading.value || !times.value.includes(time)) return;
  quantity.value = 1;
  selectedTime.value = time;
  selectedProductId.value = options.value.length === 1 ? options.value[0].product.id : null;
}

async function turnMonth(delta) {
  if (loading.value) return;
  const [year, m] = month.value.split('-').map(Number);
  const date = new Date(year, m - 1 + delta, 1);
  const next = date.getFullYear() + '-' + String(date.getMonth() + 1).padStart(2, '0');
  if (next < today.value.slice(0, 7) || next > lastMonth.value) return;
  month.value = next;
  selectedDate.value = '';
  selectedTime.value = '';
  selectedProductId.value = null;
  slots.value = [];
  await load();
}

function selectVariant(id) {
  if (loading.value) return;
  selectedProductId.value = id;
  quantity.value = 1;
}

function changeQuantity(delta) {
  if (loading.value) return;
  const next = quantity.value + delta;
  if (next >= 1 && next <= maxQuantity.value) {
    quantity.value = next;
  }
}

function goConfirm() {
  if (opening.value || loading.value || calendarError.value || error.value) return;
  if (!chosen.value) {
    uni.pageScrollTo({ selector: '#booking-options', duration: 200 });
    showError(
      new Error(
        !selectedDate.value && product.value.scheduled
          ? '请选择出行日期'
          : !selectedTime.value && product.value.scheduled
            ? '请选择演出场次'
            : '请选择票档',
      ),
    );
    return;
  }
  if (!Number.isInteger(quantity.value) || quantity.value < 1 || quantity.value > maxQuantity.value) {
    showError(new Error('请核对购买数量'));
    return;
  }
  const option = chosen.value;
  saveBookingDraft({
    product: option.product,
    slot: option.slot || null,
    price: option.price,
    available: option.available,
    quantity: quantity.value,
    selectedDate: selectedDate.value,
    selectedTime: selectedTime.value,
    today: today.value,
    title: title.value,
    simulatedPayment: simulatedPayment.value,
  });
  const query = [
    'id=' + encodeURIComponent(option.product.id),
    'quantity=' + encodeURIComponent(quantity.value),
    option.slot ? 'scheduleId=' + encodeURIComponent(option.slot.id) : '',
    selectedDate.value ? 'month=' + encodeURIComponent(selectedDate.value.slice(0, 7)) : '',
  ]
    .filter(Boolean)
    .join('&');
  opening.value = true;
  uni.navigateTo({
    url: '/pages/ticket/confirm?' + query,
    complete: () => { opening.value = false; },
    fail: () => showError(new Error('打开确认订单页失败，请重试')),
  });
}
</script>

<style scoped>
.detail-page {
  min-height: 100vh;
  box-sizing: border-box;
  padding: 0 24rpx calc(220rpx + env(safe-area-inset-bottom));
  background: #F6F3EE;
  color: #1F1D1A;
  font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Hiragino Sans GB', 'HarmonyOS Sans SC', 'Noto Sans SC', 'Helvetica Neue', sans-serif;
}

button::after {
  border: 0;
}

.simulation-strip {
  margin: 0 -24rpx;
  padding: 12rpx 24rpx;
  background: #FAF3E6;
  text-align: center;
  border-bottom: 1rpx solid #EADBC2;
}

.sim-text {
  font-size: 21rpx;
  color: #8E6224;
  line-height: 1.4;
}

/* Two-Step Progress Header */
.step-bar {
  margin: 0 -24rpx 20rpx;
  padding: 16rpx 32rpx 18rpx;
  background: #FFFFFF;
  border-bottom: 1rpx solid #EFEAE2;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 20rpx;
}

.step-item {
  display: inline-flex;
  align-items: center;
  gap: 10rpx;
}

.step-dot {
  width: 32rpx;
  height: 32rpx;
  line-height: 32rpx;
  text-align: center;
  border-radius: 50%;
  background: #A82424;
  color: #FFFFFF;
  font-size: 20rpx;
  font-weight: 600;
}

.step-dot.muted {
  background: transparent;
  border: 2rpx solid #D4CBBF;
  color: #9B9389;
  box-sizing: border-box;
  line-height: 28rpx;
}

.step-label {
  font-size: 24rpx;
  font-weight: 600;
  color: #A82424;
}

.step-label.muted {
  font-weight: 400;
  color: #9B9389;
}

.step-line {
  width: 72rpx;
  height: 2rpx;
  background: #E3DACB;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 24rpx;
  text-align: center;
  padding: 120rpx 36rpx;
}

.empty-text {
  color: #8A8177;
  font-size: 26rpx;
  line-height: 1.7;
}

.retry-button {
  margin: 0;
  padding: 0 36rpx;
  height: 68rpx;
  line-height: 68rpx;
  border-radius: 34rpx;
  background: #FDF4F3;
  color: #A82424;
  font-size: 25rpx;
  font-weight: 500;
}

/* 1. Product Header Card */
.product-card {
  display: flex;
  align-items: center;
  gap: 24rpx;
  padding: 24rpx;
  background: #FFFFFF;
  border-radius: 24rpx;
  border: 1rpx solid #EFEAE2;
  box-shadow: 0 4rpx 16rpx rgba(31, 29, 26, 0.035);
}

.product-image {
  overflow: hidden;
  width: 124rpx;
  height: 158rpx;
  flex-shrink: 0;
  border-radius: 18rpx;
  background: #2E1214;
  border: 1rpx solid rgba(230, 213, 186, 0.45);
}

.product-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.product-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12rpx;
}

.product-title {
  flex: 1;
  min-width: 0;
  font-size: 32rpx;
  font-weight: 600;
  color: #1F1D1A;
  line-height: 1.35;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.official-badge {
  flex-shrink: 0;
  padding: 4rpx 16rpx;
  border-radius: 999rpx;
  background: #FAF3E6;
  color: #8E6224;
  font-size: 20rpx;
  font-weight: 500;
}

.product-subtitle {
  display: block;
  font-size: 23rpx;
  color: #7D756C;
  line-height: 1.45;
}

.map-chip-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14rpx;
  margin-top: 4rpx;
}

.map-chip {
  display: inline-flex;
  align-items: center;
  gap: 8rpx;
  margin: 0;
  min-height: 60rpx;
  padding: 12rpx 22rpx;
  box-sizing: border-box;
  border-radius: 12rpx;
  background: #A82424;
  border: 1rpx solid #962020;
  color: #FFFFFF;
  line-height: 1.3;
  box-shadow: 0 4rpx 10rpx rgba(168, 36, 36, 0.12);
}

.map-chip-pressed {
  background: #8F1D1D;
}

.map-chip-text {
  font-size: 24rpx;
  font-weight: 600;
  color: #FFFFFF;
}

.product-meta {
  display: flex;
  align-items: center;
  gap: 14rpx;
  margin-top: 4rpx;
}

.meta-pill {
  display: inline-flex;
  align-items: center;
  gap: 8rpx;
  padding: 4rpx 14rpx;
  border-radius: 8rpx;
  background: #F7F4EE;
  color: #5C5349;
  font-size: 20rpx;
  line-height: 1.45;
}

.meta-dot {
  width: 8rpx;
  height: 8rpx;
  border-radius: 50%;
  background: #A82424;
}

.meta-note {
  font-size: 21rpx;
  color: #8A8177;
}

/* 2. Compact purchase notice entry */
.notice-banner {
  display: block;
  width: 100%;
  box-sizing: border-box;
  margin: 20rpx 0 0;
  padding: 20rpx 24rpx;
  border-radius: 18rpx;
  background: #FCF7ED;
  border: 1rpx solid #EADBC2;
  text-align: left;
  line-height: 1.4;
}

.notice-banner-pressed {
  background: #F5ECD9;
}

.notice-banner-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12rpx;
  min-height: 36rpx;
}

.notice-banner-title-wrap {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 10rpx;
}

.notice-icon-badge {
  width: 32rpx;
  height: 32rpx;
  border-radius: 50%;
  background: #B5894B;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.notice-icon-mark {
  color: #FFFFFF;
  font-size: 22rpx;
  font-weight: 700;
  line-height: 1;
}

.notice-banner-title {
  font-size: 24rpx;
  font-weight: 600;
  color: #5C3D12;
}

.notice-banner-more {
  display: inline-flex;
  align-items: center;
  gap: 4rpx;
  flex-shrink: 0;
}

.notice-more-text {
  font-size: 23rpx;
  font-weight: 500;
  color: #9A6924;
}

.notice-more-arrow {
  font-size: 28rpx;
  color: #9A6924;
  line-height: 1;
}

/* 3. Main Selection Card */
.selection-card {
  background: #FFFFFF;
  border-radius: 24rpx;
  padding: 28rpx 26rpx;
  margin-top: 20rpx;
  border: 1rpx solid #EFEAE2;
  box-shadow: 0 4rpx 16rpx rgba(31, 29, 26, 0.035);
}

.block-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-bottom: 18rpx;
}

.heading-text {
  font-size: 28rpx;
  font-weight: 600;
  color: #1F1D1A;
  line-height: 1.4;
}

.block-hint {
  font-size: 22rpx;
  color: #8A8177;
  text-align: right;
  line-height: 1.4;
}

.tabular {
  font-variant-numeric: tabular-nums;
}

.session-heading,
.ticket-heading {
  margin-top: 32rpx;
}

.ticket-heading.first-block {
  margin-top: 0;
}

/* Date Strip */
.date-picker-row {
  display: flex;
  gap: 12rpx;
  align-items: stretch;
}

.date-strip-wrap {
  position: relative;
  flex: 1;
  min-width: 0;
  width: 0;
}

.date-strip {
  width: 100%;
  white-space: nowrap;
}

.date-strip-inner {
  display: flex;
  gap: 12rpx;
  padding-right: 28rpx;
}

.few-dates .date-strip-inner {
  width: 100%;
  box-sizing: border-box;
  padding-right: 0;
}

.few-dates .date-option {
  flex: 1;
  min-width: 0;
  width: auto;
}

.few-dates .date-fade {
  display: none;
}

.date-fade {
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  width: 36rpx;
  background: linear-gradient(90deg, rgba(255, 255, 255, 0) 0%, rgba(255, 255, 255, 0.96) 100%);
  pointer-events: none;
}

.date-option {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 138rpx;
  box-sizing: border-box;
  min-height: 124rpx;
  padding: 14rpx 8rpx;
  margin: 0;
  background: #FAF8F5;
  border: 2rpx solid transparent;
  border-radius: 18rpx;
  line-height: 1.3;
  color: #1F1D1A;
}

.date-week {
  font-size: 21rpx;
  color: #8A8177;
}

.date-number {
  font-size: 26rpx;
  font-weight: 600;
  color: #1F1D1A;
  margin: 6rpx 0 4rpx;
  font-variant-numeric: tabular-nums;
}

.date-price {
  font-size: 19rpx;
  color: #7D756C;
  font-variant-numeric: tabular-nums;
}

.calendar-entry {
  flex: 0 0 92rpx;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2rpx;
  margin: 0;
  padding: 10rpx 0;
  background: #FAF8F5;
  border: 1rpx solid #EAE3D8;
  border-radius: 18rpx;
  line-height: 1.25;
  color: #6E655C;
}

.calendar-entry-label {
  font-size: 21rpx;
}

.calendar-entry-arrow {
  font-size: 24rpx;
  color: #9B9389;
  margin-top: 2rpx;
}

/* Session Grid */
.session-list {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14rpx;
}

.session-list.two-sessions {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.session-option {
  margin: 0;
  width: 100%;
  height: 80rpx;
  line-height: 80rpx;
  padding: 0 12rpx;
  box-sizing: border-box;
  border: 2rpx solid transparent;
  border-radius: 18rpx;
  background: #FAF8F5;
  color: #1F1D1A;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6rpx;
}

.session-time {
  font-size: 27rpx;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.session-unit {
  font-size: 21rpx;
  color: #8A8177;
}

/* Seat Filter Pills */
.seat-filter {
  display: inline-flex;
  align-items: center;
  padding: 4rpx;
  border-radius: 14rpx;
  background: #F5F2EC;
}

.seat-filter-tab {
  padding: 8rpx 18rpx;
  border-radius: 10rpx;
  font-size: 22rpx;
  color: #7D756C;
  line-height: 1.3;
}

.seat-filter-tab.active {
  background: #FFFFFF;
  color: #A82424;
  font-weight: 600;
  box-shadow: 0 2rpx 6rpx rgba(31, 29, 26, 0.06);
}

/* Structured Full-Width Ticket Cards */
.ticket-list {
  display: flex;
  flex-direction: column;
  gap: 16rpx;
}

.ticket-row-card {
  width: 100%;
  margin: 0;
  padding: 24rpx 22rpx;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
  text-align: left;
  border-radius: 20rpx;
  background: #FAF8F5;
  border: 2rpx solid transparent;
  line-height: 1.4;
}

.ticket-row-left {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8rpx;
}

.ticket-title-line {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10rpx;
}

.seat-badge {
  flex-shrink: 0;
  padding: 5rpx 14rpx;
  border-radius: 8rpx;
  font-size: 28rpx;
  font-weight: 700;
  line-height: 1.35;
}

.seat-badge.vip {
  background: #9A2A2A;
  color: #FFFFFF;
}

.seat-badge.gold {
  background: #81521E;
  color: #FFFFFF;
}

.ticket-name {
  font-size: 34rpx;
  font-weight: 700;
  color: #1F1D1A;
  line-height: 1.4;
  overflow-wrap: anywhere;
}

.ticket-name.with-seat {
  font-size: 30rpx;
}

.ticket-stock {
  padding: 2rpx 10rpx;
  border-radius: 8rpx;
  background: #FCEAEA;
  color: #A82424;
  font-size: 19rpx;
  font-weight: 500;
  flex-shrink: 0;
}

.ticket-sub {
  font-size: 22rpx;
  color: #8A8177;
  line-height: 1.4;
}

.ticket-row-right {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 18rpx;
}

.price-col {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  font-variant-numeric: tabular-nums;
}

.ticket-price {
  color: #1F1D1A;
  line-height: 1.1;
}

.price-symbol {
  font-size: 22rpx;
  margin-right: 2rpx;
}

.price-val {
  font-size: 34rpx;
  font-weight: 600;
}

.price-unit {
  font-size: 20rpx;
  color: #948B80;
  margin-top: 6rpx;
}

.radio-circle {
  width: 38rpx;
  height: 38rpx;
  border-radius: 50%;
  border: 2rpx solid #D4CBBF;
  background: #FFFFFF;
  display: flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  flex-shrink: 0;
}

.radio-circle.checked {
  background: #A82424;
  border-color: #A82424;
}

.radio-check {
  color: #FFFFFF;
  font-size: 22rpx;
  font-weight: 700;
  line-height: 1;
}

/* Active Selection States */
.date-option.active,
.session-option.active,
.ticket-row-card.active {
  border-color: #A82424;
  background: #FDF5F4;
  box-shadow: 0 4rpx 14rpx rgba(168, 36, 36, 0.08);
}

.date-option.active .date-week,
.date-option.active .date-number,
.date-option.active .date-price,
.session-option.active .session-time,
.session-option.active .session-unit,
.ticket-row-card.active .ticket-name,
.ticket-row-card.active .ticket-price {
  color: #A82424;
}

.section-placeholder,
.loading-note {
  font-size: 24rpx;
  color: #8A8177;
  line-height: 1.6;
  padding: 8rpx 4rpx 4rpx;
}

.inline-error {
  font-size: 22rpx;
  line-height: 1.6;
  color: #A82424;
  margin-top: 14rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.inline-retry {
  font-weight: 500;
}

/* Quantity Stepper */
.quantity-divider {
  margin-top: 30rpx;
  padding-top: 26rpx;
  border-top: 1rpx solid #F0EBE3;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
}

.quantity-info {
  flex: 1;
  min-width: 0;
}

.compact-title {
  font-size: 28rpx;
  font-weight: 600;
  color: #1F1D1A;
}

.quantity-caption {
  display: block;
  font-size: 22rpx;
  color: #8A8177;
  margin-top: 4rpx;
}

.quantity-control {
  display: flex;
  align-items: center;
  gap: 8rpx;
  padding: 6rpx;
  background: #F5F2EC;
  border-radius: 999rpx;
}

.qty-btn {
  width: 54rpx;
  height: 54rpx;
  line-height: 54rpx;
  padding: 0;
  margin: 0;
  border-radius: 50%;
  background: #FFFFFF;
  color: #1F1D1A;
  font-size: 28rpx;
  box-shadow: 0 2rpx 6rpx rgba(31, 29, 26, 0.06);
}

.qty-btn[disabled] {
  color: #C7BEB3;
  background: transparent;
  box-shadow: none;
}

.qty-value {
  min-width: 52rpx;
  text-align: center;
  font-size: 28rpx;
  font-weight: 600;
  color: #1F1D1A;
  font-variant-numeric: tabular-nums;
}

/* Sticky Bottom Bar */
.booking-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 20;
  box-sizing: border-box;
  background: #FFFFFF;
  border-top: 1rpx solid #EDE7DE;
  box-shadow: 0 -6rpx 20rpx rgba(31, 29, 26, 0.045);
  padding: 18rpx 28rpx calc(18rpx + env(safe-area-inset-bottom));
}

.checkout-summary-bar {
  margin-bottom: 14rpx;
  padding: 10rpx 18rpx;
  background: #F8F5F0;
  border-radius: 12rpx;
}

.checkout-summary {
  display: block;
  color: #665D53;
  font-size: 22rpx;
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.checkout-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
}

.checkout-total {
  min-width: 0;
  flex: 1;
}

.total-caption {
  display: block;
  font-size: 21rpx;
  color: #8A8177;
  line-height: 1.4;
}

.checkout-placeholder {
  display: block;
  font-size: 28rpx;
  font-weight: 500;
  color: #8A8177;
  line-height: 1.4;
  margin-top: 4rpx;
}

.checkout-price {
  display: block;
  font-size: 42rpx;
  line-height: 1.15;
  color: #A82424;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  margin-top: 2rpx;
}

.checkout-symbol {
  font-size: 24rpx;
  margin-right: 4rpx;
}

.next-button {
  flex-shrink: 0;
  height: 86rpx;
  line-height: 86rpx;
  margin: 0;
  padding: 0 34rpx;
  border-radius: 43rpx;
  background: linear-gradient(135deg, #B52A2A 0%, #8F1B1B 100%);
  color: #FFFFFF;
  font-size: 27rpx;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8rpx;
  box-shadow: 0 8rpx 20rpx rgba(168, 36, 36, 0.25);
  white-space: nowrap;
}

.next-arrow {
  font-size: 32rpx;
  line-height: 1;
  margin-top: -2rpx;
}

.next-button.pending {
  opacity: 0.52;
  box-shadow: none;
}

.next-button:active {
  opacity: 0.9;
}

/* Bottom Sheets */
.sheet-overlay {
  position: fixed;
  inset: 0;
  background: rgba(20, 16, 14, 0.48);
  z-index: 50;
  display: flex;
  align-items: flex-end;
}

.sheet-panel {
  width: 100%;
  background: #FFFFFF;
  border-radius: 32rpx 32rpx 0 0;
  padding: 18rpx 28rpx calc(32rpx + env(safe-area-inset-bottom));
  box-sizing: border-box;
  max-height: 82vh;
  display: flex;
  flex-direction: column;
}

.sheet-handle {
  width: 68rpx;
  height: 8rpx;
  background: #E3DDD4;
  border-radius: 999rpx;
  margin: 0 auto 22rpx;
  flex-shrink: 0;
}

.sheet-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 31rpx;
  font-weight: 600;
  color: #1F1D1A;
  padding: 0 4rpx 20rpx;
  border-bottom: 1rpx solid #F0EBE3;
  flex-shrink: 0;
}

.sheet-close {
  width: 52rpx;
  height: 52rpx;
  line-height: 48rpx;
  text-align: center;
  border-radius: 50%;
  background: #F6F3EE;
  font-size: 36rpx;
  font-weight: 400;
  color: #7D756C;
}

.month-control {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin: 24rpx 0 18rpx;
}

.month-label {
  font-size: 30rpx;
  font-weight: 600;
  color: #1F1D1A;
  font-variant-numeric: tabular-nums;
}

.month-btn {
  margin: 0;
  padding: 0;
  width: 60rpx;
  height: 60rpx;
  line-height: 56rpx;
  border-radius: 50%;
  background: #F6F3EE;
  color: #1F1D1A;
  font-size: 36rpx;
}

.month-btn[disabled] {
  opacity: 0.3;
}

.sheet-loading {
  text-align: center;
  padding: 60rpx 0;
}

.calendar-grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 10rpx;
}

.weekday {
  text-align: center;
  font-size: 22rpx;
  color: #8A8177;
  padding: 8rpx 0 12rpx;
}

.calendar-day {
  min-width: 0;
  width: 100%;
  margin: 0;
  padding: 12rpx 0;
  min-height: 92rpx;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4rpx;
  background: #FAF8F5;
  border: 2rpx solid transparent;
  border-radius: 14rpx;
  line-height: 1.3;
  color: #1F1D1A;
}

.day-num {
  font-size: 27rpx;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
}

.calendar-day[disabled] {
  background: transparent;
  color: #CCC5BC;
}

.calendar-price {
  font-size: 18rpx;
  color: #A82424;
  font-variant-numeric: tabular-nums;
}

.calendar-day.active {
  background: #A82424;
  border-color: #A82424;
  color: #FFFFFF;
}

.calendar-day.active .day-num,
.calendar-day.active .calendar-price {
  color: #FFFFFF;
}

.calendar-day.blank {
  visibility: hidden;
}

.calendar-caption {
  display: block;
  font-size: 22rpx;
  color: #8A8177;
  text-align: center;
  margin-top: 22rpx;
}
</style>
