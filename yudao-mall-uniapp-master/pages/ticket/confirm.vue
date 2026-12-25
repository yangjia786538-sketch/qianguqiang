<template>
  <view class="confirm-page">
    <view v-if="simulatedPayment && product" class="simulation-strip">
      <text class="sim-text">测试模式 · 模拟支付，不会真实扣款</text>
    </view>

    <view v-if="error" class="empty-state">
      <text class="empty-text">{{ error }}</text>
      <button class="retry-button" :disabled="checking" @tap="verifyQuote()">重新核对</button>
      <button class="retry-button" @tap="backToBuy">返回重新选票</button>
    </view>
    <view v-else-if="!product" class="empty-state">
      <text class="empty-text">正在加载订单信息…</text>
    </view>
    <template v-else>
      <!-- Two-step flow header -->
      <view class="step-bar">
        <view class="step-item done" @tap="backToBuy">
          <text class="step-dot done">✓</text>
          <text class="step-label done">选择票档</text>
        </view>
        <view class="step-line active" />
        <view class="step-item active">
          <text class="step-dot">2</text>
          <text class="step-label">填取票人并付款</text>
        </view>
      </view>

      <!-- 1. Theatre Ticket-Stub Order Summary Card -->
      <view class="stub-card">
        <view class="stub-head">
          <view class="stub-title-wrap">
            <view class="stub-title-line">
              <text class="stub-show-title">{{ title }}</text>
              <text v-if="ticketMeta.seat" class="seat-badge" :class="ticketMeta.isGold ? 'gold' : 'vip'">{{ ticketMeta.seat }}</text>
            </view>
            <text class="stub-ticket-name">{{ ticketMeta.title }}</text>
          </view>
          <button class="modify-btn" @tap="backToBuy">
            <text>修改选票</text>
            <text class="modify-arrow">›</text>
          </button>
        </view>

        <view class="stub-meta-grid" :class="{ 'two-cols': !selectedDate && !selectedTime }">
          <view v-if="selectedDate" class="stub-meta-cell">
            <text class="stub-meta-label">演出日期</text>
            <text class="stub-meta-val tabular">{{ dateLabel }}</text>
          </view>
          <view v-if="selectedTime" class="stub-meta-cell mid">
            <text class="stub-meta-label">演出场次</text>
            <text class="stub-meta-val tabular">{{ selectedTime }} 场</text>
          </view>
          <view v-if="!selectedDate && !selectedTime" class="stub-meta-cell">
            <text class="stub-meta-label">演出场次</text>
            <text class="stub-meta-val">{{ product.sessionLabel || '指定场次' }}</text>
          </view>
          <view class="stub-meta-cell" :class="{ mid: !selectedDate && !selectedTime }">
            <text class="stub-meta-label">购买数量</text>
            <text class="stub-meta-val tabular">{{ quantity }} {{ product.unit || '张' }}</text>
          </view>
        </view>

        <!-- Dashed Perforation with Semicircular Notches -->
        <view class="stub-divider">
          <view class="stub-notch left" />
          <view class="stub-notch right" />
        </view>

        <view class="stub-foot">
          <text class="stub-eligibility">{{ eligibilityText || (product.experience || '演出门票 · 现场领取纸质票') }}</text>
          <view class="stub-price-calc tabular">
            <text class="stub-calc-detail">¥{{ displayPrice(unitPrice) }} × {{ quantity }}</text>
            <text class="stub-calc-total">¥{{ displayPrice(total) }}</text>
          </view>
        </view>
      </view>

      <!-- 2. Real-Name Pickup Info Card -->
      <view id="visitor-info" class="guest-card">
        <view class="guest-heading">
          <view class="guest-heading-left">
            <view class="heading-bar" />
            <text class="guest-title">取票人实名信息</text>
          </view>
          <text class="guest-pill">一证可购多张</text>
        </view>

        <view class="guest-field" :class="{ 'field-invalid': fieldErrors.name }">
          <view class="guest-label">
            <text>姓名</text>
            <text class="required-star">*</text>
          </view>
          <input
            v-model="guest.name"
            placeholder="请输入取票人真实姓名"
            placeholder-class="input-placeholder"
            maxlength="50"
            :disabled="busy"
            :focus="fieldFocus === 'name'"
            @input="editGuest('name')"
            @blur="blurGuest('name')"
          />
        </view>
        <text v-if="fieldErrors.name" class="field-error">{{ fieldErrors.name }}</text>

        <view class="guest-field" :class="{ 'field-invalid': fieldErrors.mobile }">
          <view class="guest-label">
            <text>手机号</text>
            <text class="required-star">*</text>
          </view>
          <input
            v-model="guest.mobile"
            type="number"
            placeholder="用于联系与现场核验取票"
            placeholder-class="input-placeholder"
            maxlength="11"
            :disabled="busy"
            :focus="fieldFocus === 'mobile'"
            @input="editGuest('mobile')"
            @blur="blurGuest('mobile')"
          />
        </view>
        <text v-if="fieldErrors.mobile" class="field-error">{{ fieldErrors.mobile }}</text>

        <view class="guest-field last-field" :class="{ 'field-invalid': fieldErrors.idCard }">
          <view class="guest-label">
            <text>身份证</text>
            <text class="required-star">*</text>
          </view>
          <input
            v-model="guest.idCard"
            type="idcard"
            placeholder="18位身份证号，末位支持X"
            placeholder-class="input-placeholder"
            maxlength="18"
            :disabled="busy"
            :focus="fieldFocus === 'idCard'"
            @input="editGuest('idCard')"
            @blur="blurGuest('idCard')"
          />
        </view>
        <text v-if="fieldErrors.idCard" class="field-error">{{ fieldErrors.idCard }}</text>

        <view class="privacy-box">
          <TicketIcon name="shield" :size="30" active />
          <text class="privacy-text">一个身份证可购买多张门票，每单仅需填写 1 位取票人；信息经服务端加密保存，不默认保存为常用游客。</text>
        </view>
      </view>

      <!-- 3. Prominent Notice & Agreement Reminder Card -->
      <view class="notice-confirm-card">
        <view class="notice-confirm-head">
          <text class="notice-confirm-title">取票与退改提醒</text>
          <text class="notice-confirm-link" @tap="noticeSheetOpen = true">查看完整购票须知 ›</text>
        </view>
        <text class="notice-confirm-copy">
          付款后请至现场凭手机号后6位或身份证后6位领取纸质票；{{ refundText }}
        </text>
        <text v-if="quoteNotice && !agreed" class="quote-notice">{{ quoteNotice }}</text>
        <view class="agree-row" @tap="toggleAgreement">
          <view class="agree-box" :class="{ checked: agreed }">
            <text v-if="agreed" class="agree-mark">✓</text>
          </view>
          <view class="agree-text-wrap">
            <text class="agree-text">我已阅读并同意 </text>
            <text class="agree-link" @tap.stop="noticeSheetOpen = true">《购票须知》</text>
          </view>
        </view>
      </view>

      <!-- Sticky Bottom Payment Bar -->
      <view class="checkout-bar">
        <view class="checkout-row">
          <view class="checkout-total">
            <text class="total-caption">实付金额 · {{ quantity }}{{ product.unit || '张' }}</text>
            <text class="checkout-price"><text class="checkout-symbol">¥</text>{{ displayPrice(total) }}</text>
          </view>
          <button class="pay-button" :disabled="busy || checking" :loading="busy" @tap="reserve">
            {{ busy ? '正在提交' : simulatedPayment ? '确认并模拟付款' : '确认并微信付款' }}
          </button>
        </view>
      </view>

      <!-- Full Purchase Notice Bottom Sheet -->
      <NoticeSheet :visible="noticeSheetOpen" :product="product" @close="noticeSheetOpen = false" />
    </template>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue';
import { onLoad, onHide, onUnload } from '@dcloudio/uni-app';
import { usePriceRefresh } from '@/ticket/price-refresh';
import TicketIcon from '@/ticket/TicketIcon.vue';
import NoticeSheet from '@/ticket/NoticeSheet.vue';
import { loadCatalog, loadCalendar, showError, hasLogin, createOrder, payOrder } from '@/ticket/api';
import { guestErrors, normalizedGuest } from '@/ticket/guest';
import { openLogin } from '@/ticket/presentation';
import {
  baseProductTitle,
  parseTicketMeta,
  ticketEligibility,
  displayPrice,
  formatWeekday,
  readBookingDraft,
  clearBookingDraft,
} from '@/ticket/booking';

const product = ref(null);
const slot = ref(null);
const unitPrice = ref(0);
const quantity = ref(1);
const selectedDate = ref('');
const selectedTime = ref('');
const today = ref('');
const simulatedPayment = ref(false);
const error = ref('');

const guest = ref({ name: '', mobile: '', idCard: '' });
const fieldErrors = ref({});
const fieldFocus = ref('');
const agreed = ref(false);
const noticeSheetOpen = ref(false);
const busy = ref(false);
const checking = ref(false);
const quoteNotice = ref('');

function toggleAgreement() {
  if (busy.value) return;
  agreed.value = !agreed.value;
  if (agreed.value) quoteNotice.value = '';
}

let requestKey = '';
let requestBody = '';
let routeProductId = '';
let routeScheduleId = '';
let routeMonth = '';
let lastPrice;
let ready = false;
let pageRevision = 0;
function cancelPendingSubmit() { pageRevision++; }
onHide(cancelPendingSubmit);
onUnload(() => {
  ready = false;
  cancelPendingSubmit();
});

const title = computed(() => baseProductTitle(product.value));
const ticketMeta = computed(() => parseTicketMeta(product.value));
const eligibilityText = computed(() => ticketEligibility(product.value, true));
const total = computed(() => unitPrice.value * quantity.value);
const refundText = computed(() => product.value?.refundPolicy?.text || '如需退款，请联系客服');
const dateLabel = computed(() => {
  if (!selectedDate.value) return '';
  const wk = formatWeekday(selectedDate.value, today.value);
  return `${selectedDate.value.slice(5)}${wk ? ' ' + wk : ''}`;
});

onLoad(params => {
  const id = params?.id || '';
  const qty = Number(params?.quantity || 0);
  const scheduleId = params?.scheduleId || '';
  const requestedMonth = params?.month || '';
  routeProductId = id;

  const draft = readBookingDraft();
  const draftMatches =
    draft &&
    draft.product &&
    (!id || String(draft.product.id) === String(id)) &&
    (!scheduleId || String(draft.slot?.id || '') === String(scheduleId));

  // Preserve backwards compatibility for legacy deep links that open confirm without selecting a quantity.
  if (!qty && !draftMatches) {
    const query = Object.entries(params || {})
      .filter(([key]) => ['id', 'scheduleId', 'month'].includes(key))
      .map(([key, value]) => key + '=' + encodeURIComponent(value))
      .join('&');
    uni.redirectTo({ url: '/pages/ticket/buy' + (query ? '?' + query : '') });
    return;
  }

  const saved = draftMatches ? draft : null;
  routeProductId = id || saved?.product.id;
  routeScheduleId = scheduleId || saved?.slot?.id || '';
  routeMonth = saved?.slot?.performanceDate?.slice(0, 7) || requestedMonth;
  quantity.value = qty || Number(saved?.quantity) || 1;
  lastPrice = saved?.price ?? saved?.slot?.price ?? saved?.product.price;
  ready = true;
});

usePriceRefresh(() => {
  if (!busy.value) return verifyQuote();
});

async function verifyQuote() {
  if (!ready || checking.value) return false;
  checking.value = true;
  try {
    const catalog = await loadCatalog();
    const found = catalog.products.find(p => String(p.id) === String(routeProductId));
    if (!found) throw new Error('门票已下架，请返回重新选票');
    let current = null;
    if (found.scheduled) {
      const m = /^\d{4}-\d{2}$/.test(routeMonth) ? routeMonth : catalog.today.slice(0, 7);
      const calendar = await loadCalendar(found.id, m);
      current = calendar.rows.find(
        s => String(s.id) === String(routeScheduleId) && s.available > 0 &&
          s.saleEndAt > calendar.serverTime && s.performanceDate >= calendar.today,
      );
      if (!current) throw new Error('所选场次已不可订，请返回重新选择');
      today.value = calendar.today;
    } else {
      if (routeScheduleId) throw new Error('票档已变化，请返回重新选票');
      today.value = catalog.today;
    }
    const offer = current || found;
    const price = Number(offer.price);
    const available = Number(offer.available);
    if (!Number.isSafeInteger(price) || price < 0 || offer.price == null || !String(offer.price).trim()) {
      throw new Error('未能核实票价，请重试');
    }
    if (!Number.isInteger(quantity.value) || quantity.value < 1 || !(quantity.value <= Math.min(10, available))) {
      throw new Error('所选数量已不可订，请返回重新选票');
    }
    const priceChanged = lastPrice != null && Number(lastPrice) !== price;
    const termsChanged = product.value && (product.value.description !== found.description ||
      product.value.refundPolicy?.text !== found.refundPolicy?.text ||
      simulatedPayment.value !== Boolean(catalog.simulatedPayment) ||
      selectedDate.value !== (current?.performanceDate || '') || selectedTime.value !== (current?.sessionTime || ''));
    lastPrice = price;
    error.value = '';
    simulatedPayment.value = Boolean(catalog.simulatedPayment);
    product.value = found;
    slot.value = current;
    unitPrice.value = price;
    selectedDate.value = current?.performanceDate || '';
    selectedTime.value = current?.sessionTime || '';
    if (priceChanged || termsChanged) {
      agreed.value = false;
      quoteNotice.value = priceChanged
        ? '票价已更新为 ¥' + displayPrice(price) + '，请核对金额并重新勾选购票须知'
        : '购票信息已变化，请重新核对并勾选购票须知';
      showError(new Error(priceChanged ? '票价已更新，请重新确认' : '购票信息已更新，请重新确认'));
      return false;
    }
    return true;
  } catch (e) {
    error.value = e.message || '未能核实订单信息，请重试';
    agreed.value = false;
    return false;
  } finally {
    checking.value = false;
  }
}

function editGuest(field) {
  if (field && fieldErrors.value[field]) {
    fieldErrors.value = { ...fieldErrors.value, [field]: '' };
  }
}

function blurGuest(field) {
  if (!guest.value[field]?.trim()) {
    fieldFocus.value = '';
    return;
  }
  if (field === 'idCard') {
    guest.value.idCard = guest.value.idCard.trim().toUpperCase();
  }
  const errors = guestErrors(guest.value);
  fieldErrors.value = { ...fieldErrors.value, [field]: errors[field] || '' };
  fieldFocus.value = '';
}

function backToBuy() {
  const pages = typeof getCurrentPages === 'function' ? getCurrentPages() : [];
  if (pages.length > 1) {
    uni.navigateBack();
  } else {
    const id = product.value?.id || routeProductId;
    uni.redirectTo({ url: id ? '/pages/ticket/buy?id=' + encodeURIComponent(id) : '/pages/ticket/tickets' });
  }
}

async function reserve() {
  if (busy.value || checking.value || error.value || !product.value) return;
  if (!hasLogin()) {
    openLogin();
    return;
  }
  const errors = guestErrors(guest.value);
  fieldErrors.value = errors;
  if (Object.keys(errors).length) {
    const firstKey = Object.keys(errors)[0];
    fieldFocus.value = firstKey;
    uni.pageScrollTo({ selector: '#visitor-info', duration: 200 });
    showError(new Error(errors[firstKey]));
    return;
  }
  if (!agreed.value) {
    showError(new Error('请先勾选并阅读《购票须知》'));
    return;
  }

  const visitor = normalizedGuest(guest.value);
  const data = {
    productId: product.value.id,
    quantity: quantity.value,
    pickupType: 'PHONE',
    pickupSuffix: visitor.mobile.slice(-6),
    guest: visitor,
  };
  if (slot.value) data.scheduleId = slot.value.id;

  const body = JSON.stringify(data);
  if (body !== requestBody) {
    requestKey = `qgq_${Date.now()}_${Math.random().toString(36).slice(2)}`;
    requestBody = body;
  }

  busy.value = true;
  const revision = pageRevision;
  let order;
  let paymentResult;
  try {
    if (!(await verifyQuote()) || !agreed.value || revision !== pageRevision) return;
    order = await createOrder({ ...data, requestKey });
    if (order.amount !== unitPrice.value * quantity.value) {
      throw new Error('价格已更新，请在订单中核对后再付款');
    }
    if (product.value.refundPolicy?.text && order.refundRuleText !== product.value.refundPolicy.text) {
      throw new Error('退票规则已更新，请在订单中核对后再付款');
    }
    if (order.status === 'WAITING' && revision === pageRevision) {
      paymentResult = await payOrder(order.id);
    }
  } catch (e) {
    showError(e);
    // If the server already created an order, show that order before any retry.
    if (!order?.id) return;
  } finally {
    busy.value = false;
  }

  if (order && ready) {
    clearBookingDraft();
    uni.redirectTo({
      url: '/pages/ticket/order?id=' + encodeURIComponent(order.id) + (paymentResult?.pending ? '&payment=pending' : ''),
    });
  }
}
</script>

<style scoped>
.quote-notice {
  display: block;
  color: #A82424;
  font-size: 25rpx;
  line-height: 1.6;
  margin-top: 16rpx;
}

.confirm-page {
  min-height: 100vh;
  box-sizing: border-box;
  padding: 0 24rpx calc(180rpx + env(safe-area-inset-bottom));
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

.step-dot.done {
  background: #EFEAE2;
  color: #A82424;
  font-weight: 700;
}

.step-label {
  font-size: 24rpx;
  font-weight: 600;
  color: #A82424;
}

.step-label.done {
  font-weight: 400;
  color: #7D756C;
}

.step-line {
  width: 72rpx;
  height: 2rpx;
  background: #E3DACB;
}

.step-line.active {
  background: rgba(168, 36, 36, 0.42);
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

/* 1. Ticket-Stub Summary Card */
.stub-card {
  position: relative;
  background: #FFFFFF;
  border-radius: 24rpx;
  padding: 28rpx 28rpx 24rpx;
  border: 1rpx solid #ECE5DA;
  box-shadow: 0 4rpx 18rpx rgba(31, 29, 26, 0.04);
  overflow: hidden;
}

.stub-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16rpx;
}

.stub-title-wrap {
  flex: 1;
  min-width: 0;
}

.stub-title-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12rpx;
}

.stub-show-title {
  font-size: 31rpx;
  font-weight: 600;
  color: #1F1D1A;
  line-height: 1.35;
}

.seat-badge {
  flex-shrink: 0;
  padding: 4rpx 14rpx;
  border-radius: 10rpx;
  font-size: 21rpx;
  font-weight: 500;
  line-height: 1.35;
}

.seat-badge.vip {
  background: #F7EFEF;
  color: #9A2A2A;
}

.seat-badge.gold {
  background: linear-gradient(135deg, #F6E9D2 0%, #ECD7B2 100%);
  color: #7D541E;
}

.stub-ticket-name {
  display: block;
  margin-top: 10rpx;
  font-size: 26rpx;
  font-weight: 500;
  color: #4A423A;
  line-height: 1.4;
}

.modify-btn {
  flex-shrink: 0;
  margin: 0;
  padding: 8rpx 18rpx;
  border-radius: 12rpx;
  background: #F8F5F0;
  color: #8A8177;
  font-size: 22rpx;
  line-height: 1.35;
  display: inline-flex;
  align-items: center;
  gap: 4rpx;
}

.modify-arrow {
  font-size: 26rpx;
  line-height: 1;
}

.stub-meta-grid {
  margin-top: 22rpx;
  padding: 18rpx 8rpx;
  border-radius: 18rpx;
  background: #FAF8F4;
  border: 1rpx solid #F0EAE0;
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  text-align: center;
}

.stub-meta-grid.two-cols {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.stub-meta-cell {
  padding: 0 8rpx;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6rpx;
}

.stub-meta-cell.mid {
  border-left: 1rpx solid #EAE3D8;
  border-right: 1rpx solid #EAE3D8;
}

.stub-meta-grid.two-cols .stub-meta-cell.mid {
  border-right: 0;
}

.stub-meta-label {
  font-size: 20rpx;
  color: #948B80;
}

.stub-meta-val {
  font-size: 24rpx;
  font-weight: 600;
  color: #1F1D1A;
}

.tabular {
  font-variant-numeric: tabular-nums;
}

.stub-divider {
  position: relative;
  border-top: 2rpx dashed #E5DDD0;
  margin: 24rpx -28rpx 20rpx;
}

.stub-notch {
  position: absolute;
  top: -14rpx;
  width: 28rpx;
  height: 28rpx;
  border-radius: 50%;
  background: #F6F3EE;
}

.stub-notch.left {
  left: -14rpx;
  box-shadow: inset -1rpx 0 0 #ECE5DA;
}

.stub-notch.right {
  right: -14rpx;
  box-shadow: inset 1rpx 0 0 #ECE5DA;
}

.stub-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
}

.stub-eligibility {
  flex: 1;
  min-width: 0;
  font-size: 22rpx;
  color: #7D756C;
  line-height: 1.45;
}

.stub-price-calc {
  flex-shrink: 0;
  display: inline-flex;
  align-items: baseline;
  gap: 10rpx;
}

.stub-calc-detail {
  font-size: 22rpx;
  color: #948B80;
}

.stub-calc-total {
  font-size: 28rpx;
  font-weight: 600;
  color: #1F1D1A;
}

/* 2. Real-Name Guest Form Card */
.guest-card {
  margin-top: 20rpx;
  background: #FFFFFF;
  border-radius: 24rpx;
  padding: 28rpx 28rpx 26rpx;
  border: 1rpx solid #ECE5DA;
  box-shadow: 0 4rpx 18rpx rgba(31, 29, 26, 0.04);
}

.guest-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-bottom: 12rpx;
}

.guest-heading-left {
  display: flex;
  align-items: center;
  gap: 12rpx;
}

.heading-bar {
  width: 6rpx;
  height: 28rpx;
  border-radius: 999rpx;
  background: #A82424;
}

.guest-title {
  font-size: 29rpx;
  font-weight: 600;
  color: #1F1D1A;
}

.guest-pill {
  padding: 6rpx 16rpx;
  border-radius: 999rpx;
  background: #F6F3EE;
  color: #7D756C;
  font-size: 21rpx;
}

.guest-field {
  display: flex;
  align-items: center;
  gap: 20rpx;
  min-height: 96rpx;
  border-bottom: 1rpx solid #F2EDE5;
}

.guest-field.last-field {
  border-bottom: 0;
}

.guest-label {
  width: 132rpx;
  flex-shrink: 0;
  font-size: 26rpx;
  font-weight: 500;
  color: #4A423A;
  display: inline-flex;
  align-items: center;
  gap: 4rpx;
}

.required-star {
  color: #A82424;
}

.guest-field input {
  flex: 1;
  min-width: 0;
  font-size: 26rpx;
  color: #1F1D1A;
  height: 76rpx;
}

.input-placeholder {
  color: #BDB5AA;
}

.field-invalid {
  border-bottom-color: #A82424;
}

.field-error {
  display: block;
  font-size: 22rpx;
  color: #A82424;
  line-height: 1.5;
  padding: 8rpx 0 4rpx 152rpx;
}

.privacy-box {
  margin-top: 18rpx;
  padding: 18rpx 20rpx;
  border-radius: 18rpx;
  background: #FAF8F4;
  display: flex;
  align-items: flex-start;
  gap: 12rpx;
}

.privacy-text {
  flex: 1;
  min-width: 0;
  font-size: 21rpx;
  color: #7D756C;
  line-height: 1.6;
}

/* 3. Notice Confirmation Card */
.notice-confirm-card {
  margin-top: 20rpx;
  padding: 24rpx 26rpx;
  border-radius: 24rpx;
  background: linear-gradient(180deg, #FDF9F1 0%, #FAF3E6 100%);
  border: 1rpx solid #EADBC2;
}

.notice-confirm-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-bottom: 12rpx;
}

.notice-confirm-title {
  font-size: 26rpx;
  font-weight: 600;
  color: #5C3D12;
}

.notice-confirm-link {
  font-size: 23rpx;
  font-weight: 500;
  color: #9A6924;
}

.notice-confirm-copy {
  display: block;
  font-size: 23rpx;
  color: #5F503B;
  line-height: 1.65;
}

.agree-row {
  margin-top: 18rpx;
  padding-top: 16rpx;
  border-top: 1rpx solid rgba(234, 219, 194, 0.85);
  display: flex;
  align-items: center;
  gap: 14rpx;
}

.agree-box {
  width: 34rpx;
  height: 34rpx;
  border-radius: 8rpx;
  border: 2rpx solid #C6B69C;
  background: #FFFFFF;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  box-sizing: border-box;
}

.agree-box.checked {
  background: #A82424;
  border-color: #A82424;
}

.agree-mark {
  color: #FFFFFF;
  font-size: 22rpx;
  font-weight: 700;
  line-height: 1;
}

.agree-text-wrap {
  font-size: 23rpx;
  color: #4E463E;
  line-height: 1.4;
}

.agree-link {
  color: #A82424;
  text-decoration: underline;
}

/* Sticky Bottom Payment Bar */
.checkout-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 20;
  box-sizing: border-box;
  background: #FFFFFF;
  border-top: 1rpx solid #EDE7DE;
  box-shadow: 0 -6rpx 20rpx rgba(31, 29, 26, 0.045);
  padding: 20rpx 28rpx calc(20rpx + env(safe-area-inset-bottom));
}

.checkout-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24rpx;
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

.pay-button {
  flex-shrink: 0;
  height: 86rpx;
  line-height: 86rpx;
  margin: 0;
  padding: 0 42rpx;
  border-radius: 43rpx;
  background: linear-gradient(135deg, #B52A2A 0%, #8F1B1B 100%);
  color: #FFFFFF;
  font-size: 27rpx;
  font-weight: 500;
  box-shadow: 0 8rpx 20rpx rgba(168, 36, 36, 0.25);
  white-space: nowrap;
}

.pay-button:active {
  opacity: 0.9;
}

.pay-button[disabled] {
  opacity: 0.5;
}
</style>
