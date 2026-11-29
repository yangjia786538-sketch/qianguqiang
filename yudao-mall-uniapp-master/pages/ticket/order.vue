<template>
  <view class="page order-page">
    <view v-if="error" class="empty"><text>{{ error }}</text><button @tap="refresh">重新加载</button></view>
    <template v-if="order">
      <view class="order-summary">
        <view class="status-line"><text class="result-title">{{ paymentPending ? '支付确认中' : order.status === 'PAID' && !order.pickedUp && ['NONE','REJECTED'].includes(order.refundStatus || 'NONE') ? '待取票' : statusText(order) }}</text><text v-if="order.simulatedPayment" class="test-badge">测试订单</text></view>
        <text v-if="paymentPending" class="result-note">请刷新确认最终结果，勿重复付款。</text>
        <text v-if="order.simulatedPayment" class="result-note">未真实扣款 · 不可作为入场凭证</text>
      </view>
      <view class="card section ticket-sheet"><text class="heading ticket-title">{{ order.productName }}</text><text v-if="order.sessionLabel" class="session-label">{{ order.sessionLabel }}</text><view class="amount-row"><text>{{ order.quantity }} {{ order.unit || '张' }}</text><text class="amount">¥{{ money(order.amount) }}</text></view><text v-if="order.unit === '套'" class="muted">每套 {{ order.adultCount }} 位成人、{{ order.discountCount }} 位优待游客</text><text v-if="order.eligibility" class="muted">{{ order.eligibility }}</text><text v-if="order.experience" class="muted">{{ order.experience }}</text>
        <view v-if="order.status === 'PAID' && !order.pickedUp && ['NONE','REJECTED'].includes(order.refundStatus || 'NONE')" class="pickup"><view class="pickup-heading"><text>现场取票</text><text>{{ order.pickupType === 'PHONE' ? '手机号' : '身份证' }}后六位</text></view><text class="digits">{{ order.pickupSuffix }}</text><text class="muted">{{ order.simulatedPayment ? '仅供测试取票流程' : '报此号码取票，重号时出示订单编号' }}</text></view>
      </view>
      <view class="card section order-details"><text class="heading">订单信息</text><template v-if="order.guestNameMasked"><view class="info-row"><text>取票人</text><text>{{ order.guestNameMasked }}</text></view><view class="info-row"><text>手机号</text><text>{{ order.guestMobileMasked }}</text></view><view class="info-row"><text>身份证</text><text>{{ order.guestIdMasked }}</text></view></template><view class="order-number"><view class="info-row"><text>订单编号</text><button class="copy-button" @tap="copy">复制</button></view><text class="order-id" selectable>{{ order.id }}</text></view></view>
      <view class="card section refund-section"><text class="heading">退票与售后</text><text class="muted">{{ order.refundRuleText || '此订单不支持自助退款，请联系客服' }}</text>
        <text v-if="refundError" class="refund-error">{{ refundError }}</text>
        <template v-if="refundInfo?.refund"><text class="muted">所属小程序：{{ refundInfo.refund.channelName }}</text><text class="refund-state">{{ refundLabels[refundInfo.refund.status] }}</text><text>申请退款 ¥{{ money(refundInfo.refund.amount) }} · 全额退款，不收手续费</text><text class="muted">申请原因：{{ refundInfo.refund.reason }}</text><text v-if="refundInfo.refund.reviewNote" class="muted">审核说明：{{ refundInfo.refund.reviewNote }}</text><text v-if="refundInfo.refund.errorMessage" class="muted">{{ refundInfo.refund.errorMessage }}</text><text v-if="refundInfo.refund.simulatedPayment" class="muted">模拟退款，无真实资金退回</text></template>
        <template v-else-if="refundInfo?.canApply"><text>预计退回 ¥{{ money(refundInfo.amount) }}<text class="muted">（全额退回，不收手续费）</text></text><textarea v-model="refundReason" class="refund-reason" maxlength="500" placeholder="请填写退款原因（最多500字）" :disabled="refundBusy" /><button class="refund-apply" :disabled="refundBusy || busy" :loading="refundBusy" @tap="requestRefund">申请整单退款</button><text class="muted">提交后暂停取票，审核通过后原路退回。</text></template>
        <text v-else-if="refundInfo?.unavailableReason && refundInfo.unavailableReason !== (order.refundRuleText || '此订单不支持自助退款，请联系客服')" class="muted">{{ refundInfo.unavailableReason }}</text>
      </view>
      <button v-if="order.status === 'WAITING' && !paymentPending" class="primary" :loading="busy" :disabled="busy" @tap="pay">{{ order.simulatedPayment ? '继续模拟支付' : '继续微信付款' }}</button>
      <view class="order-actions"><button :disabled="busy" @tap="refresh">刷新状态</button><button @tap="support">联系客服</button></view>
      <text v-if="order.status === 'WAITING' && !paymentPending" class="muted tip">{{ order.simulatedPayment ? '点击模拟支付并确认后，刷新查看测试结果；不会真实扣款。' : '支付结果以订单状态为准。若已扣款，请刷新状态或联系客服。' }}</text>
    </template>
  </view>
</template>
<script setup>
import { ref } from 'vue';
import { onLoad, onShow } from '@dcloudio/uni-app';
import { ensureLogin, loadOrder, payOrder, money, statusText, showError, loadRefund, applyRefund, refundLabels } from '@/ticket/api';
const refundInfo = ref(); const refundReason = ref(''); const refundBusy = ref(false); const refundError = ref('');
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
.order-page.page { min-height:100vh;box-sizing:border-box;padding:24rpx 28rpx calc(32rpx + env(safe-area-inset-bottom));background:#f8f5ef;color:#403a34;font-size:26rpx; }
.order-summary { padding:8rpx 4rpx 24rpx; }
.status-line { display:flex;align-items:center;gap:16rpx; }
.result-title { display:block;font-family:'Songti SC','STSong',serif;font-size:40rpx;font-weight:600;line-height:1.5;color:#654038;letter-spacing:2rpx; }
.test-badge { font-size:19rpx;color:#9b805e;padding:3rpx 12rpx;border:1rpx solid #e3d5bf;border-radius:6rpx;line-height:1.5; }
.result-note { display:block;font-size:21rpx;line-height:1.6;color:#92877d;margin-top:6rpx; }
.order-page .card { background:#fffcf8;border:1rpx solid #ece3d7;border-radius:20rpx;box-shadow:none;margin-bottom:18rpx; }
.section { padding:26rpx;display:flex;flex-direction:column;gap:14rpx;line-height:1.6; }
.order-page .heading { font-size:28rpx;font-weight:600;color:#403a34;line-height:1.6; }
.session-label { color:#8c8177;font-size:24rpx; }
.amount-row { display:flex;align-items:center;justify-content:space-between;padding-top:4rpx;color:#8c8177;font-size:23rpx; }
.amount { font-size:30rpx;font-weight:600;color:#8d4239;font-variant-numeric:tabular-nums; }
.pickup { text-align:center;margin:6rpx -26rpx -26rpx;padding:22rpx 26rpx 24rpx;border-top:1rpx dashed #dfcfba;background:#f9f0e3; }
.pickup-heading { display:flex;align-items:center;justify-content:space-between;font-size:22rpx;color:#937e66; }
.pickup-heading > text:first-child { color:#654038;font-weight:600; }
.digits { display:block;font-size:62rpx;line-height:1.4;letter-spacing:10rpx;padding-left:10rpx;font-weight:600;color:#754334;font-variant-numeric:tabular-nums;margin:8rpx 0 2rpx; }
.order-page .muted { font-size:22rpx;line-height:1.7;color:#95897e; }
.info-row { display:flex;justify-content:space-between;align-items:center;gap:24rpx; }
.info-row > text:first-child:not(.heading) { color:#91867c;font-size:24rpx; }
.info-row > text:last-child { text-align:right;overflow-wrap:anywhere; }
.order-details .info-row { min-height:40rpx; }
.order-number { padding-top:14rpx;border-top:1rpx solid #eee5d9;margin-top:2rpx; }
.order-number .info-row > text:first-child { font-size:22rpx; }
.order-id { display:block;font-size:21rpx;line-height:1.6;color:#8c8177;word-break:break-all; }
button { margin:0;font-size:25rpx;border-radius:16rpx; }
.copy-button { background:transparent;color:#8d4239;font-size:22rpx;padding:4rpx 0 4rpx 24rpx;line-height:1.5; }
.order-actions { display:flex;justify-content:center;gap:32rpx;margin-top:20rpx; }
.order-actions button { background:transparent;color:#8c8177;line-height:60rpx;padding:0 24rpx;font-size:23rpx; }
.order-page .primary { line-height:84rpx;margin-top:24rpx; }
.tip { display:block;margin-top:20rpx;text-align:center; }
.refund-state { color:#8d4239;font-weight:600; }
.refund-reason { width:100%;height:150rpx;box-sizing:border-box;padding:20rpx;border:1rpx solid #eee7de;border-radius:12rpx;font-size:25rpx;background:#faf8f5; }
.refund-apply { background:#8d4239;color:#fff;font-size:26rpx;border-radius:16rpx;margin:0; }
.refund-error { color:#a52a2a;font-size:23rpx; }
</style>
