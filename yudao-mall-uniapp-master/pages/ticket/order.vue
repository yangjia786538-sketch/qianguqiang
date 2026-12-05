<template>
  <view class="page order-page">
    <view v-if="error" class="card empty-card">
      <text class="empty-msg">{{ error }}</text>
      <button class="retry-btn" @tap="refresh">重新加载</button>
    </view>
    <template v-if="order">
      <view class="order-summary">
        <view class="summary-heading">
          <view class="status-line">
            <text class="result-title">{{ paymentPending ? '支付确认中' : statusText(order) }}</text>
            <text v-if="order.simulatedPayment" class="test-badge">测试订单</text>
          </view>
          <button class="refresh-button" :loading="busy" :disabled="busy" @tap="refresh">刷新</button>
        </view>
        <text v-if="order.displayState === 'COMPLETED'" class="result-note">演出时间已过，订单按时间归档。</text>
        <text v-if="paymentPending" class="result-note">请刷新确认最终结果，勿重复付款。</text>
        <text v-if="order.simulatedPayment" class="result-note">未真实扣款 · 不可作为入场凭证</text>
      </view>

      <view class="card ticket-sheet">
        <view class="ticket-upper">
          <text class="ticket-title">{{ orderTicketTitle(order) }}</text>
          <text v-if="orderTicketSpecification(order)" class="ticket-specification">{{ orderTicketSpecification(order) }}</text>
          <text v-if="order.sessionLabel" class="session-label">{{ order.sessionLabel }}</text>
          <view class="amount-row">
            <text class="qty-label">{{ order.quantity }} {{ order.unit || '张' }}<text class="amount-label">{{ order.simulatedPayment ? '测试金额' : order.status === 'WAITING' ? '待付' : order.status === 'CLOSED' ? '订单金额' : '实付' }}</text></text>
            <text class="amount"><text class="amount-symbol">¥</text>{{ money(order.amount) }}</text>
          </view>
          <text v-if="order.unit === '套'" class="muted meta-line">每套 {{ order.adultCount }} 位成人、{{ order.discountCount }} 位优待游客</text>
          <text v-if="order.eligibility" class="muted meta-line">{{ order.eligibility }}</text>
          <text v-if="order.experience" class="muted meta-line">{{ order.experience }}</text>
        </view>
      </view>

      <view class="card section order-details">
        <text class="heading">{{ order.guestNameMasked ? '游客信息' : '订单信息' }}</text>
        <template v-if="order.guestNameMasked">
          <view class="info-row"><text class="info-label">姓名</text><text class="info-val">{{ order.guestNameMasked }}</text></view>
          <view class="info-row"><text class="info-label">手机号</text><text class="info-val tabular">{{ order.guestMobileMasked }}</text></view>
          <view class="info-row"><text class="info-label">身份证</text><text class="info-val tabular">{{ order.guestIdMasked }}</text></view>
        </template>
        <view class="order-number">
          <view class="info-row">
            <text class="info-label">订单编号</text>
            <text class="order-id" selectable>{{ order.id }}</text>
            <button class="copy-button" @tap="copy">复制</button>
          </view>
        </view>
      </view>

      <view class="card section refund-section">
        <view class="section-heading">
          <text class="heading">退款售后</text>
          <button class="support-button" @tap="support">联系客服 <text class="chevron">›</text></button>
        </view>
        <text class="muted rule-copy">{{ !refundInfo?.refund && !refundInfo?.canApply && refundInfo?.unavailableReason || order.refundRuleText || '此订单不支持自助退款，请联系客服' }}</text>
        <text v-if="refundError" class="refund-error">{{ refundError }}</text>
        <template v-if="refundInfo?.refund">
          <view class="refund-box">
            <view class="refund-box-head">
              <text class="refund-state">{{ refundLabels[refundInfo.refund.status] }}</text>
              <text class="refund-amount">¥{{ money(refundInfo.refund.amount) }}</text>
            </view>
            <text class="muted">全额退款，不收手续费 · {{ refundInfo.refund.channelName }}</text>
            <text class="muted">申请原因：{{ refundInfo.refund.reason }}</text>
            <text v-if="refundInfo.refund.reviewNote" class="muted">审核说明：{{ refundInfo.refund.reviewNote }}</text>
            <text v-if="refundInfo.refund.errorMessage" class="refund-error">{{ refundInfo.refund.errorMessage }}</text>
            <text v-if="refundInfo.refund.simulatedPayment" class="muted">模拟退款，无真实资金退回</text>
          </view>
        </template>
        <template v-else-if="refundInfo?.canApply">
          <view v-if="!refundExpanded" class="refund-entry">
            <text class="muted">全额退回 · 不收手续费</text>
            <button class="refund-toggle" :disabled="busy" @tap="refundExpanded = true">申请退款</button>
          </view>
          <template v-else>
            <view class="refund-estimate">
              <text class="estimate-label">预计退回 <text class="estimate-val">¥{{ money(refundInfo.amount) }}</text></text>
              <button class="collapse-button" :disabled="refundBusy" @tap="refundExpanded = false">收起</button>
            </view>
            <textarea v-model="refundReason" class="refund-reason" maxlength="500" placeholder="填写退款原因" :disabled="refundBusy" />
            <button class="refund-apply" :disabled="refundBusy || busy" :loading="refundBusy" @tap="requestRefund">提交退款申请</button>
            <text class="muted refund-hint">审核通过后原路全额退回，不收手续费。</text>
          </template>
        </template>
      </view>

      <button v-if="order.status === 'WAITING' && !paymentPending" class="primary pay-cta" :loading="busy" :disabled="busy" @tap="pay">{{ order.simulatedPayment ? '继续模拟支付' : '继续微信付款' }}</button>

      <text v-if="order.status === 'WAITING' && !paymentPending" class="muted tip">{{ order.simulatedPayment ? '点击模拟支付并确认后，刷新查看测试结果；不会真实扣款。' : '支付结果以订单状态为准。若已扣款，请刷新状态或联系客服。' }}</text>
    </template>
  </view>
</template>
<script setup>
import { ref } from 'vue';
import { onLoad, onShow } from '@dcloudio/uni-app';
import { ensureLogin, loadOrder, payOrder, money, statusText, showError, loadRefund, applyRefund, refundLabels } from '@/ticket/api';
import { orderTicketTitle, orderTicketSpecification } from '@/ticket/presentation';
const refundInfo = ref(); const refundReason = ref(''); const refundBusy = ref(false); const refundError = ref('');
const refundExpanded = ref(false);
const paymentPending = ref(false);
const order = ref(); const error = ref(''); const busy = ref(false); let id;
async function refresh() {
  if (!id || busy.value) return;
  busy.value = true; error.value = '';
  try { await ensureLogin(); order.value = await loadOrder(id, true); if (order.value.status !== 'WAITING') paymentPending.value = false;
    try { refundInfo.value = await loadRefund(id); refundError.value = ''; } catch(e) { refundInfo.value = null; refundError.value = '退款信息加载失败，请刷新重试'; } }
  catch (e) { error.value = e.message; }
  finally { busy.value = false; }
}
async function pay() {
  if (busy.value) return;
  busy.value = true;
  try { await ensureLogin(); const result = await payOrder(id); paymentPending.value = result.pending; if(result.order) order.value = result.order; }
  catch (e) { showError(e); }
  finally { busy.value = false; await refresh(); }
}
async function requestRefund() {
  if (refundBusy.value || busy.value || !refundInfo.value?.canApply) return;
  if (!refundReason.value.trim()) { showError(new Error('请填写退款原因')); return; }
  refundBusy.value = true;
  try {
    const result = await new Promise(resolve => uni.showModal({ title: '确认申请退款', content: `预计退回 ¥${money(refundInfo.value.amount)}，不收手续费。提交后暂停取票，由后台审核。`, success: resolve, fail: () => resolve({confirm:false}) }));
    if (!result.confirm) return;
    await applyRefund(id, refundReason.value.trim()); refundReason.value = ''; uni.showToast({title:'已提交，等待审核',icon:'none'});
  } catch(e) { showError(e); } finally { refundBusy.value = false; await refresh(); }
}
function copy() { uni.setClipboardData({ data: order.value.id }); }
function support() { uni.switchTab({ url: '/pages/ticket/support' }); }
onLoad(params => { id = params.id; paymentPending.value = params.payment === 'pending'; }); onShow(refresh);
</script>
<style scoped>
.order-page.page {
  min-height: 100vh;
  box-sizing: border-box;
  padding: 20rpx 24rpx calc(28rpx + env(safe-area-inset-bottom));
  background: #F5F6F7;
  color: #1D2129;
  font-size: 26rpx;
}

.empty-card {
  padding: 80rpx 36rpx;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 24rpx;
}

.empty-msg {
  color: #86909C;
  font-size: 26rpx;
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

.order-summary {
  padding: 0 4rpx 20rpx;
}

.summary-heading,
.section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
}

.status-line {
  display: flex;
  align-items: center;
  gap: 14rpx;
}

.result-title {
  display: block;
  font-size: 36rpx;
  font-weight: 600;
  line-height: 1.3;
  color: #1D2129;
}

.test-badge {
  font-size: 20rpx;
  color: #86909C;
  background: #FFFFFF;
  padding: 4rpx 14rpx;
  border-radius: 8rpx;
  line-height: 1.4;
}

.result-note {
  display: block;
  font-size: 23rpx;
  line-height: 1.55;
  color: #86909C;
  margin-top: 4rpx;
}

.refresh-button,
.support-button,
.collapse-button {
  flex-shrink: 0;
  margin: 0;
  padding: 8rpx 0 8rpx 16rpx;
  background: transparent;
  color: #86909C;
  font-size: 23rpx;
  line-height: 1.5;
  border-radius: 0;
}

.refresh-button {
  padding: 8rpx 16rpx;
  border: 1rpx solid #E5E6EB;
  border-radius: 10rpx;
}

.support-button {
  color: #4E5969;
}

.chevron {
  padding-left: 4rpx;
  color: #86909C;
}

.order-page .card {
  margin-bottom: 16rpx;
  border-radius: 18rpx;
  box-shadow: none;
}

.ticket-upper {
  padding: 26rpx;
  display: flex;
  flex-direction: column;
  gap: 8rpx;
}

.ticket-title {
  font-size: 31rpx;
  font-weight: 600;
  color: #1D2129;
  line-height: 1.4;
}

.session-label {
  font-size: 24rpx;
  color: #86909C;
  font-variant-numeric: tabular-nums;
}

.ticket-specification {
  color: #4E5969;
  font-size: 25rpx;
  line-height: 1.5;
}

.amount-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-top: 12rpx;
  padding-top: 18rpx;
  border-top: 1rpx solid #F0F1F5;
}

.qty-label {
  color: #86909C;
  font-size: 24rpx;
}

.amount-label {
  margin-left: 14rpx;
  color: #4E5969;
}

.amount {
  font-size: 36rpx;
  font-weight: 600;
  color: #B32424;
  font-variant-numeric: tabular-nums;
}

.amount-symbol {
  font-size: 24rpx;
  margin-right: 4rpx;
}

.meta-line {
  font-size: 22rpx;
  line-height: 1.6;
  color: #86909C;
}

.section {
  padding: 22rpx 26rpx;
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.heading {
  font-size: 27rpx;
  font-weight: 600;
  color: #1D2129;
  line-height: 1.4;
}

.info-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 18rpx;
  min-height: 42rpx;
}

.info-label {
  color: #86909C;
  font-size: 25rpx;
  flex-shrink: 0;
}

.info-val {
  color: #1D2129;
  font-size: 26rpx;
  text-align: right;
  overflow-wrap: anywhere;
}

.tabular {
  font-variant-numeric: tabular-nums;
}

.order-number {
  padding-top: 14rpx;
  border-top: 1rpx solid #F0F1F5;
  margin-top: 8rpx;
}

.order-id {
  display: block;
  flex: 1;
  min-width: 0;
  font-size: 22rpx;
  line-height: 1.55;
  color: #86909C;
  word-break: break-all;
  font-variant-numeric: tabular-nums;
}

.copy-button {
  flex-shrink: 0;
  margin: 0;
  padding: 0 12rpx;
  height: 44rpx;
  line-height: 44rpx;
  border-radius: 8rpx;
  background: #F2F3F5;
  color: #4E5969;
  font-size: 22rpx;
}

.rule-copy {
  font-size: 24rpx;
  line-height: 1.65;
  color: #4E5969;
}

.refund-entry,
.refund-estimate {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
}

.refund-toggle {
  flex-shrink: 0;
  margin: 0;
  padding: 0 22rpx;
  height: 60rpx;
  line-height: 60rpx;
  border-radius: 10rpx;
  border: 1rpx solid #F2CACA;
  background: #FFFFFF;
  color: #B32424;
  font-size: 24rpx;
}

.refund-box {
  padding: 20rpx;
  border-radius: 14rpx;
  background: #F7F8FA;
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.refund-box-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.refund-state {
  color: #B32424;
  font-size: 27rpx;
  font-weight: 600;
}

.refund-amount {
  font-size: 29rpx;
  font-weight: 600;
  color: #1D2129;
  font-variant-numeric: tabular-nums;
}

.estimate-label {
  font-size: 24rpx;
  color: #4E5969;
}

.estimate-val {
  font-size: 28rpx;
  font-weight: 600;
  color: #B32424;
  font-variant-numeric: tabular-nums;
}

.refund-reason {
  width: 100%;
  height: 128rpx;
  box-sizing: border-box;
  padding: 18rpx 20rpx;
  border: 1rpx solid #E5E6EB;
  border-radius: 14rpx;
  font-size: 25rpx;
  color: #1D2129;
  background: #F7F8FA;
}

.refund-apply {
  background: #FDF2F2;
  color: #B32424;
  font-size: 27rpx;
  font-weight: 500;
  height: 76rpx;
  line-height: 76rpx;
  border-radius: 12rpx;
  margin: 4rpx 0 0;
}

.refund-hint {
  font-size: 22rpx;
  color: #86909C;
}

.refund-error {
  color: #B32424;
  font-size: 23rpx;
}

.pay-cta {
  height: 88rpx;
  line-height: 88rpx;
  margin-top: 20rpx;
}

.tip {
  display: block;
  margin-top: 22rpx;
  text-align: center;
  font-size: 22rpx;
  color: #86909C;
  line-height: 1.6;
}
</style>
