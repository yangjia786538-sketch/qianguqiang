<template>
  <view class="order-page">
    <view v-if="needsLogin" class="empty-card">
      <text class="empty-msg">登录后可查看订单详情</text>
      <button class="retry-btn" @tap="openLogin()">立即登录</button>
    </view>
    <view v-else-if="error" class="empty-card">
      <text class="empty-msg">{{ error }}</text>
      <button class="retry-btn" @tap="refresh">重新加载</button>
    </view>
    <view v-else-if="!order" class="empty-card">
      <text class="empty-msg">正在加载订单…</text>
    </view>
    <template v-else>
      <!-- 1. Calm Status Header -->
      <view class="status-header">
        <view class="status-top">
          <view class="status-title-wrap">
            <view class="status-dot" :class="statusTone" />
            <text class="status-title">{{ paymentPending ? '支付确认中' : statusText(order) }}</text>
            <text v-if="order.simulatedPayment" class="test-pill">测试订单</text>
          </view>
          <button class="refresh-pill" :loading="busy" :disabled="busy" @tap="refresh">刷新</button>
        </view>
        <text v-if="statusNote" class="status-note">{{ statusNote }}</text>
        <text v-if="order.simulatedPayment" class="status-note subtle">未真实扣款 · 不可作为入场凭证</text>
      </view>

      <!-- 2. Theatre Ticket-Stub Summary Card -->
      <view class="stub-card">
        <view class="stub-top">
          <text class="ticket-title">{{ orderTicketTitle(order) }}</text>
          <view v-if="orderTicketSpecification(order) || order.sessionLabel" class="ticket-meta-row">
            <text v-if="orderTicketSpecification(order)" class="spec-pill">{{ orderTicketSpecification(order) }}</text>
            <text v-if="order.sessionLabel" class="session-text tabular">{{ order.sessionLabel }}</text>
          </view>
          <view v-if="extraNotes.length" class="extra-notes">
            <text v-for="(note, idx) in extraNotes" :key="idx" class="extra-note">{{ note }}</text>
          </view>
        </view>

        <!-- Ticket-stub Perforation -->
        <view class="stub-divider">
          <view class="stub-notch left" />
          <view class="stub-notch right" />
        </view>

        <view class="stub-bottom">
          <view class="qty-wrap">
            <text class="qty-num tabular">{{ order.quantity }} {{ order.unit || '张' }}</text>
            <text class="qty-dot">·</text>
            <text class="amount-label">{{ amountCaption }}</text>
          </view>
          <view class="amount-val tabular">
            <text class="amount-symbol">¥</text>
            <text>{{ displayPrice(order.amount) }}</text>
          </view>
        </view>
      </view>

      <!-- 3. Visitor & Order Details Card -->
      <view class="info-card">
        <view class="card-head">
          <view class="card-head-left">
            <view class="accent-bar" />
            <text class="card-title">{{ order.guestNameMasked ? '取票人信息' : '订单信息' }}</text>
          </view>
          <text v-if="showPickupHint" class="pickup-tag">凭后6位现场取票</text>
        </view>

        <view v-if="order.guestNameMasked" class="info-list">
          <view class="info-row">
            <text class="info-label">姓名</text>
            <text class="info-val">{{ order.guestNameMasked }}</text>
          </view>
          <view class="info-row">
            <text class="info-label">手机号</text>
            <text class="info-val tabular">{{ order.guestMobileMasked }}</text>
          </view>
          <view class="info-row">
            <text class="info-label">身份证</text>
            <text class="info-val tabular">{{ order.guestIdMasked }}</text>
          </view>
        </view>

        <view class="order-no-row" :class="{ 'no-divider': !order.guestNameMasked }">
          <text class="info-label">订单编号</text>
          <text class="order-id tabular" selectable>{{ order.id }}</text>
          <button class="copy-pill" @tap="copy">复制</button>
        </view>
      </view>

      <!-- 4. Refund & After-Sale Card -->
      <view class="info-card">
        <view class="card-head">
          <view class="card-head-left">
            <view class="accent-bar muted" />
            <text class="card-title">退款售后</text>
          </view>
          <button class="support-link" @tap="support">
            <text>{{ hasCompletedRefund ? '联系客服' : '联系客服退款' }}</text>
            <text class="chevron">›</text>
          </button>
        </view>

        <text v-if="!hasCompletedRefund" class="rule-copy">如需退款，请复制订单号发给客服，客服核实后办理。</text>
        <text v-if="refundError" class="refund-error">{{ refundError }}</text>

        <view v-if="refundInfo?.refund" class="refund-panel">
          <view class="refund-head">
            <view class="refund-state-wrap">
              <view class="refund-dot" :class="{ rejected: refundInfo.refund.status === 'REJECTED' || refundInfo.refund.status === 'FAILED' }" />
              <text class="refund-state">{{ refundLabels[refundInfo.refund.status] || refundInfo.refund.status }}</text>
            </view>
            <text class="refund-amount tabular">¥{{ displayPrice(refundInfo.refund.amount) }}</text>
          </view>

          <view class="refund-rows">
            <view class="refund-row">
              <text class="refund-label">退款方式</text>
              <text class="refund-val">全额退款，不收手续费{{ refundInfo.refund.channelName ? ' · ' + refundInfo.refund.channelName : '' }}</text>
            </view>
            <view v-if="refundInfo.refund.reason" class="refund-row">
              <text class="refund-label">退款原因</text>
              <text class="refund-val">{{ refundInfo.refund.reason }}</text>
            </view>
            <view v-if="refundInfo.refund.reviewNote" class="refund-row">
              <text class="refund-label">处理说明</text>
              <text class="refund-val">{{ refundInfo.refund.reviewNote }}</text>
            </view>
            <view v-if="refundInfo.refund.simulatedPayment" class="refund-row">
              <text class="refund-label">退款说明</text>
              <text class="refund-val">模拟退款，无真实资金退回</text>
            </view>
          </view>

          <text v-if="refundInfo.refund.errorMessage" class="refund-error inline">{{ refundInfo.refund.errorMessage }}</text>
        </view>
      </view>

      <!-- 5. Pending Payment CTA -->
      <view v-if="order.status === 'WAITING' && !paymentPending" class="pay-section">
        <button class="pay-cta" :loading="busy" :disabled="busy" @tap="pay">
          {{ order.simulatedPayment ? '继续模拟支付' : '继续微信付款' }}
        </button>
        <text class="pay-tip">
          {{ order.simulatedPayment ? '点击模拟支付并确认后，刷新查看测试结果；不会真实扣款。' : '支付结果以订单状态为准。若已扣款，请刷新状态或联系客服。' }}
        </text>
      </view>
    </template>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue';
import { onLoad, onShow } from '@dcloudio/uni-app';
import {
  hasLogin,
  loadOrder,
  payOrder,
  statusText,
  showError,
  loadRefund,
  refundLabels,
  canShowPickup,
} from '@/ticket/api';
import { openLogin, orderTicketTitle, orderTicketSpecification } from '@/ticket/presentation';
import { displayPrice } from '@/ticket/booking';

const refundInfo = ref(null);
const refundError = ref('');
const paymentPending = ref(false);
const order = ref(null);
const error = ref('');
const busy = ref(false);
const needsLogin = ref(false);
let id = '';

const showPickupHint = computed(() => Boolean(order.value && canShowPickup(order.value)));
const hasCompletedRefund = computed(() => refundInfo.value?.refund?.status === 'SUCCESS' || order.value?.status === 'REFUNDED');

const amountCaption = computed(() => {
  if (!order.value) return '';
  if (order.value.simulatedPayment) return '测试金额';
  if (order.value.status === 'WAITING') return '待付金额';
  if (order.value.status === 'CLOSED') return '订单金额';
  if (order.value.status === 'REFUNDED') return '原付金额';
  return '实付金额';
});

const statusTone = computed(() => {
  if (!order.value) return 'neutral';
  if (paymentPending.value || order.value.status === 'WAITING') return 'crimson';
  if (order.value.refundStatus && !['NONE', 'SUCCESS'].includes(order.value.refundStatus)) return 'gold';
  if (order.value.status === 'PAID' && order.value.displayState !== 'COMPLETED') return 'gold';
  return 'neutral';
});

const statusNote = computed(() => {
  if (!order.value) return '';
  if (paymentPending.value) return '请刷新确认最终结果，切勿重复付款。';
  if (order.value.displayState === 'COMPLETED') return '演出时间已过，订单已按时间归档。';
  if (showPickupHint.value) return '付款成功，请凭取票人手机号或身份证后 6 位至现场领取纸质票。';
  return '';
});

const extraNotes = computed(() => {
  if (!order.value) return [];
  const list = [];
  if (order.value.unit === '套' && (order.value.adultCount || order.value.discountCount)) {
    list.push(`每套含 ${order.value.adultCount} 位成人、${order.value.discountCount} 位优待游客`);
  }
  if (order.value.eligibility) list.push(order.value.eligibility);
  if (order.value.experience) list.push(order.value.experience);
  return list;
});

async function refresh() {
  if (!id || busy.value) return;
  needsLogin.value = !hasLogin();
  if (needsLogin.value) return;
  busy.value = true;
  error.value = '';
  try {
    order.value = await loadOrder(id, true);
    if (order.value.status !== 'WAITING') paymentPending.value = false;
    try {
      refundInfo.value = await loadRefund(id);
      refundError.value = '';
    } catch {
      refundInfo.value = null;
      refundError.value = '退款信息加载失败，请刷新重试';
    }
  } catch (e) {
    needsLogin.value = !hasLogin();
    error.value = e.message;
  } finally {
    busy.value = false;
  }
}

async function pay() {
  if (busy.value) return;
  if (!hasLogin()) return openLogin();
  busy.value = true;
  try {
    const result = await payOrder(id);
    paymentPending.value = result.pending;
    if (result.order) order.value = result.order;
  } catch (e) {
    showError(e);
  } finally {
    busy.value = false;
    await refresh();
  }
}

function copy() {
  uni.setClipboardData({ data: order.value.id });
}

function support() {
  uni.switchTab({ url: '/pages/ticket/support' });
}

onLoad(params => {
  id = params.id;
  paymentPending.value = params.payment === 'pending';
});

onShow(refresh);
</script>

<style scoped>
.order-page {
  min-height: 100vh;
  box-sizing: border-box;
  padding: 20rpx 24rpx calc(44rpx + env(safe-area-inset-bottom));
  background: #F6F3EE;
  color: #1F1D1A;
  font-size: 26rpx;
  font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Hiragino Sans GB', 'HarmonyOS Sans SC', 'Noto Sans SC', 'Helvetica Neue', sans-serif;
}

button::after {
  border: 0;
}

.tabular {
  font-variant-numeric: tabular-nums;
}

.empty-card {
  margin-top: 24rpx;
  padding: 96rpx 36rpx;
  border-radius: 24rpx;
  background: #FFFFFF;
  border: 1rpx solid #ECE5DA;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 24rpx;
}

.empty-msg {
  color: #8A8177;
  font-size: 26rpx;
}

.retry-btn {
  margin: 0;
  padding: 0 38rpx;
  height: 70rpx;
  line-height: 70rpx;
  border-radius: 35rpx;
  background: #FDF4F3;
  color: #A82424;
  font-size: 25rpx;
  font-weight: 500;
}

/* 1. Status Header */
.status-header {
  padding: 8rpx 6rpx 24rpx;
}

.status-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
}

.status-title-wrap {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14rpx;
  min-width: 0;
}

.status-dot {
  width: 14rpx;
  height: 14rpx;
  border-radius: 50%;
  flex-shrink: 0;
  background: #9B9389;
}

.status-dot.crimson {
  background: #A82424;
}

.status-dot.gold {
  background: #B5894B;
}

.status-title {
  font-size: 38rpx;
  font-weight: 600;
  line-height: 1.25;
  color: #1F1D1A;
  letter-spacing: 0.5rpx;
}

.test-pill {
  padding: 4rpx 16rpx;
  border-radius: 999rpx;
  background: #FAF3E6;
  border: 1rpx solid #EADBC2;
  color: #8E6224;
  font-size: 20rpx;
  font-weight: 500;
  line-height: 1.4;
}

.refresh-pill {
  flex-shrink: 0;
  margin: 0;
  padding: 0 24rpx;
  height: 54rpx;
  line-height: 52rpx;
  border-radius: 999rpx;
  background: #FFFFFF;
  border: 1rpx solid #E6DFD5;
  color: #6E655C;
  font-size: 23rpx;
  box-shadow: 0 2rpx 8rpx rgba(31, 29, 26, 0.03);
}

.status-note {
  display: block;
  margin-top: 12rpx;
  font-size: 23rpx;
  line-height: 1.6;
  color: #6E655C;
}

.status-note.subtle {
  margin-top: 6rpx;
  color: #948B80;
}

/* 2. Ticket-Stub Summary Card */
.stub-card {
  position: relative;
  background: #FFFFFF;
  border-radius: 24rpx;
  padding: 30rpx 28rpx 26rpx;
  border: 1rpx solid #ECE5DA;
  box-shadow: 0 4rpx 18rpx rgba(31, 29, 26, 0.038);
  overflow: hidden;
}

.stub-top {
  display: flex;
  flex-direction: column;
  gap: 14rpx;
}

.ticket-title {
  font-size: 31rpx;
  font-weight: 600;
  color: #1F1D1A;
  line-height: 1.4;
}

.ticket-meta-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14rpx;
}

.spec-pill {
  padding: 6rpx 16rpx;
  border-radius: 10rpx;
  background: #FAF6F0;
  color: #5C5349;
  font-size: 23rpx;
  font-weight: 500;
  line-height: 1.35;
}

.session-text {
  font-size: 24rpx;
  color: #8A8177;
  line-height: 1.4;
}

.extra-notes {
  display: flex;
  flex-direction: column;
  gap: 6rpx;
  padding-top: 4rpx;
}

.extra-note {
  font-size: 22rpx;
  color: #8A8177;
  line-height: 1.55;
}

.stub-divider {
  position: relative;
  border-top: 2rpx dashed #E6DED2;
  margin: 26rpx -28rpx 22rpx;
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

.stub-bottom {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 16rpx;
}

.qty-wrap {
  display: inline-flex;
  align-items: center;
  gap: 10rpx;
}

.qty-num {
  font-size: 25rpx;
  font-weight: 500;
  color: #4A423A;
}

.qty-dot {
  color: #C4BCB2;
  font-size: 22rpx;
}

.amount-label {
  font-size: 23rpx;
  color: #8A8177;
}

.amount-val {
  display: inline-flex;
  align-items: baseline;
  font-size: 40rpx;
  font-weight: 600;
  color: #A82424;
  line-height: 1.1;
}

.amount-symbol {
  font-size: 24rpx;
  font-weight: 500;
  margin-right: 4rpx;
}

/* 3. Info & Refund Cards */
.info-card {
  margin-top: 20rpx;
  background: #FFFFFF;
  border-radius: 24rpx;
  padding: 26rpx 28rpx;
  border: 1rpx solid #ECE5DA;
  box-shadow: 0 4rpx 18rpx rgba(31, 29, 26, 0.038);
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-bottom: 18rpx;
}

.card-head-left {
  display: flex;
  align-items: center;
  gap: 12rpx;
}

.accent-bar {
  width: 6rpx;
  height: 26rpx;
  border-radius: 999rpx;
  background: #A82424;
}

.accent-bar.muted {
  background: #B5894B;
}

.card-title {
  font-size: 28rpx;
  font-weight: 600;
  color: #1F1D1A;
  line-height: 1.35;
}

.pickup-tag {
  padding: 4rpx 14rpx;
  border-radius: 999rpx;
  background: #FDF5F4;
  color: #A82424;
  font-size: 21rpx;
  font-weight: 500;
}

.info-list {
  display: flex;
  flex-direction: column;
  gap: 18rpx;
}

.info-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
}

.info-label {
  flex-shrink: 0;
  font-size: 25rpx;
  color: #8A8177;
}

.info-val {
  flex: 1;
  min-width: 0;
  text-align: right;
  font-size: 26rpx;
  font-weight: 500;
  color: #1F1D1A;
  overflow-wrap: anywhere;
}

.order-no-row {
  margin-top: 22rpx;
  padding-top: 20rpx;
  border-top: 1rpx solid #F2EDE5;
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.order-no-row.no-divider {
  margin-top: 0;
  padding-top: 0;
  border-top: 0;
}

.order-id {
  flex: 1;
  min-width: 0;
  font-size: 22rpx;
  line-height: 1.5;
  color: #8A8177;
  word-break: break-all;
}

.copy-pill {
  flex-shrink: 0;
  margin: 0;
  padding: 0 20rpx;
  height: 46rpx;
  line-height: 46rpx;
  border-radius: 999rpx;
  background: #F6F3EE;
  color: #5C5349;
  font-size: 22rpx;
  font-weight: 500;
}

/* 4. Refund Section */
.support-link {
  flex-shrink: 0;
  margin: 0;
  padding: 4rpx 0 4rpx 12rpx;
  background: transparent;
  color: #8A8177;
  font-size: 23rpx;
  line-height: 1.4;
  display: inline-flex;
  align-items: center;
  gap: 4rpx;
}

.chevron {
  font-size: 28rpx;
  color: #A49B90;
  line-height: 1;
}

.rule-copy {
  display: block;
  font-size: 24rpx;
  line-height: 1.65;
  color: #6E655C;
}

.refund-panel {
  margin-top: 16rpx;
  padding: 24rpx;
  border-radius: 18rpx;
  background: #FAF8F4;
  border: 1rpx solid #EFE8DC;
}

.refund-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  padding-bottom: 18rpx;
  margin-bottom: 18rpx;
  border-bottom: 1rpx solid #EFE8DC;
}

.refund-state-wrap {
  display: inline-flex;
  align-items: center;
  gap: 10rpx;
}

.refund-dot {
  width: 12rpx;
  height: 12rpx;
  border-radius: 50%;
  background: #B5894B;
}

.refund-dot.rejected {
  background: #A82424;
}

.refund-state {
  font-size: 27rpx;
  font-weight: 600;
  color: #1F1D1A;
}

.refund-amount {
  font-size: 31rpx;
  font-weight: 600;
  color: #1F1D1A;
}

.refund-rows {
  display: flex;
  flex-direction: column;
  gap: 14rpx;
}

.refund-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20rpx;
}

.refund-label {
  flex-shrink: 0;
  font-size: 23rpx;
  color: #948B80;
  line-height: 1.55;
}

.refund-val {
  flex: 1;
  min-width: 0;
  text-align: right;
  font-size: 23rpx;
  color: #5C5349;
  line-height: 1.55;
}

.refund-error {
  display: block;
  margin-top: 12rpx;
  color: #A82424;
  font-size: 23rpx;
  line-height: 1.5;
}

.refund-error.inline {
  margin-top: 16rpx;
  padding-top: 14rpx;
  border-top: 1rpx solid #EFE8DC;
}

/* 5. Pending Payment CTA */
.pay-section {
  margin-top: 28rpx;
}

.pay-cta {
  width: 100%;
  height: 88rpx;
  line-height: 88rpx;
  margin: 0;
  border-radius: 44rpx;
  background: linear-gradient(135deg, #B52A2A 0%, #8F1B1B 100%);
  color: #FFFFFF;
  font-size: 28rpx;
  font-weight: 500;
  box-shadow: 0 8rpx 20rpx rgba(168, 36, 36, 0.24);
}

.pay-cta[disabled] {
  opacity: 0.5;
}

.pay-tip {
  display: block;
  margin-top: 20rpx;
  text-align: center;
  font-size: 22rpx;
  color: #948B80;
  line-height: 1.6;
}
</style>
