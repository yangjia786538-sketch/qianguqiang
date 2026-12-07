<template>
  <el-dialog
    v-model="visible"
    :title="mode === 'refund' ? '订单退款' : '订单详情'"
    width="min(620px, 94vw)"
    append-to-body
    destroy-on-close
    :close-on-click-modal="false"
    :close-on-press-escape="!busy"
    :show-close="!busy"
    :before-close="closeDialog"
    @closed="discard"
  >
    <div v-if="selected" class="order-dialog" v-loading="loading">
      <div class="order-overview">
        <div
          ><el-tag :type="orderStatusType(selected)">{{ orderStatus(selected) }}</el-tag
          ><el-tag v-if="selected.simulatedPayment" type="warning" effect="plain"
            >测试订单</el-tag
          ></div
        >
        <div class="paid-total"
          ><span>{{ mode === 'refund' ? '原路全额退回' : '订单金额' }}</span
          ><strong>¥{{ ticketMoney(selected.amount) }}</strong></div
        >
      </div>
      <div class="ticket-summary"
        ><h3>{{ selected.productName }}</h3
        ><p
          >{{ performanceText(selected)
          }}<span>共 {{ selected.quantity }}{{ selected.unit || '张' }}</span></p
        ></div
      >
      <dl class="order-facts">
        <div
          ><dt>来源小程序</dt
          ><dd>{{ selected.channelName || '小程序 #' + selected.channelId }}</dd></div
        >
        <div
          ><dt>订单编号</dt
          ><dd class="order-number"
            >{{ selected.id }}<el-button link type="primary" @click="copyOrder">复制</el-button></dd
          ></div
        >
        <div v-if="mode === 'view'"
          ><dt>下单时间</dt><dd>{{ ticketDate(selected.createdAt, true) }}</dd></div
        >
        <div v-if="mode === 'view'"
          ><dt>付款时间</dt><dd>{{ ticketDate(selected.paidAt, true) }}</dd></div
        >
        <div
          ><dt>支付方式</dt><dd>{{ selected.simulatedPayment ? '模拟支付' : '微信支付' }}</dd></div
        >
      </dl>
      <section class="visitor-section"
        ><h4>游客信息</h4
        ><TicketVisitorInfo
          :key="selected.id"
          :order-id="selected.id"
          :name="selected.guestNameMasked"
          :mobile="selected.guestMobileMasked"
          :id-card="selected.guestIdMasked"
          :purpose="mode === 'refund' ? '客服核对订单退款' : '后台查看订单详情'"
      /></section>
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
      <template v-if="mode === 'refund' && preview">
        <template v-if="preview.canRefund && !uncertain">
          <el-form label-position="top" class="refund-reason" @submit.prevent>
            <el-form-item label="退款原因" required>
              <el-select
                v-model="reasonType"
                :disabled="busy || confirming"
                placeholder="请选择退款原因"
              >
                <el-option
                  v-for="reason in reasons"
                  :key="reason"
                  :label="reason"
                  :value="reason"
                />
              </el-select>
            </el-form-item>
            <el-input
              v-if="reasonType === '其他'"
              v-model="reasonNote"
              :disabled="busy || confirming"
              placeholder="请补充退款原因"
              maxlength="500"
              type="textarea"
              :rows="2"
              show-word-limit
            />
          </el-form>
          <p class="refund-note">{{
            selected.simulatedPayment
              ? '仅模拟退款，不涉及真实资金。'
              : '全额退回原付款账户，不收手续费。'
          }}</p>
          <el-alert
            v-if="confirming"
            :title="
              selected.simulatedPayment
                ? '已核对订单，确认模拟退回 ¥' + ticketMoney(selected.amount) + '？'
                : '已核对订单，确认向原付款账户退回 ¥' + ticketMoney(selected.amount) + '？'
            "
            type="warning"
            :closable="false"
            show-icon
          />
        </template>
        <el-alert
          v-else-if="!uncertain"
          :title="preview.unavailableReason || '订单状态已变化，当前无法发起退款'"
          type="info"
          :closable="false"
          show-icon
        />
      </template>
    </div>
    <template #footer>
      <el-button :disabled="busy" @click="visible = false">{{
        mode === 'refund' ? '取消' : '关闭'
      }}</el-button>
      <el-button
        v-if="mode === 'view' && selected && canStartRefund(selected) && canRefund"
        type="primary"
        @click="beginRefund"
        >退款</el-button
      >
      <el-button
        v-if="mode === 'refund' && !preview && !loading && !uncertain"
        type="primary"
        @click="loadPreview"
        >重新加载</el-button
      >
      <template v-if="mode === 'refund' && preview?.canRefund && !uncertain">
        <el-button v-if="confirming" :disabled="busy" @click="confirming = false"
          >返回修改</el-button
        >
        <el-button
          type="primary"
          :loading="busy"
          :disabled="loading || !refundReason || !canRefund"
          @click="confirming ? submitRefund() : prepareRefund()"
          >{{
            confirming
              ? selected?.simulatedPayment
                ? '确认模拟退款'
                : '确认原路退款'
              : '核对并退款'
          }}</el-button
        >
      </template>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { checkPermi } from '@/utils/permission'
import * as api from '@/api/ticket'
import TicketVisitorInfo from './TicketVisitorInfo.vue'
import {
  canStartRefund,
  orderStatus,
  orderStatusType,
  performanceText,
  ticketDate,
  ticketMoney
} from './order-display'

const emit = defineEmits<{ updated: [] }>()
const visible = ref(false),
  loading = ref(false),
  busy = ref(false),
  confirming = ref(false),
  uncertain = ref(false)
const mode = ref<'view' | 'refund'>('view'),
  selected = ref<api.TicketOrder>(),
  preview = ref<api.RefundOrder>()
const error = ref(''),
  reasonType = ref(''),
  reasonNote = ref('')
const reasons = ['游客行程变化', '重复购买', '演出调整', '其他']
const refundReason = computed(() =>
  reasonType.value === '其他' ? reasonNote.value.trim() : reasonType.value
)
const canRefund = computed(
  () => checkPermi(['ticket:refund:query']) && checkPermi(['ticket:refund:review'])
)
let generation = 0
function discard() {
  ++generation
  selected.value = undefined
  preview.value = undefined
  loading.value = false
  error.value = ''
  confirming.value = false
  uncertain.value = false
  reasonType.value = ''
  reasonNote.value = ''
}
function open(order: api.TicketOrder, refund = false) {
  if (busy.value) return
  discard()
  selected.value = { ...order }
  mode.value = 'view'
  visible.value = true
  if (refund) return beginRefund()
}
function closeDialog(done: () => void) {
  if (!busy.value) {
    ++generation
    done()
  }
}
async function beginRefund() {
  if (!selected.value || !canRefund.value || busy.value) return
  mode.value = 'refund'
  await loadPreview()
}
async function loadPreview() {
  if (!selected.value || busy.value) return
  const key = ++generation,
    order = { ...selected.value }
  loading.value = true
  preview.value = undefined
  error.value = ''
  confirming.value = false
  try {
    const result = await api.getRefundOrder(order.id, order.channelId)
    if (key !== generation || !visible.value) return
    if (result.id !== order.id || result.channelId !== order.channelId)
      throw new Error('Order source changed')
    preview.value = result
    selected.value = { ...order, ...result }
  } catch {
    if (key === generation) error.value = '订单核对失败，请重新加载后再办理退款。'
  } finally {
    if (key === generation) loading.value = false
  }
}
function prepareRefund() {
  if (!busy.value && preview.value?.canRefund && refundReason.value && canRefund.value)
    confirming.value = true
}
async function submitRefund() {
  const order = preview.value
  if (
    busy.value ||
    !visible.value ||
    !confirming.value ||
    !order?.canRefund ||
    uncertain.value ||
    !refundReason.value ||
    !canRefund.value
  )
    return
  busy.value = true
  error.value = ''
  try {
    await api.manualRefund({
      orderId: order.id,
      channelId: order.channelId,
      amount: order.amount,
      reason: refundReason.value
    })
    ElMessage.success(
      order.simulatedPayment ? '模拟退款已处理' : '退款已发起，请在退款记录中查看到账状态'
    )
    visible.value = false
  } catch {
    uncertain.value = true
    confirming.value = false
    preview.value = undefined
    error.value = '退款结果尚未确认，请关闭弹窗后刷新订单或查看退款记录，勿重复操作。'
  } finally {
    busy.value = false
    emit('updated')
  }
}
async function copyOrder() {
  try {
    await navigator.clipboard.writeText(selected.value?.id || '')
    ElMessage.success('订单号已复制')
  } catch {
    ElMessage.warning('复制失败，请手动选择订单号复制')
  }
}
onBeforeUnmount(() => {
  ++generation
  visible.value = false
})
defineExpose({ open })
</script>
<style scoped>
.order-dialog {
  color: var(--el-text-color-primary);
}
.order-overview {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 16px;
}
.order-overview .el-tag + .el-tag {
  margin-left: 8px;
}
.paid-total {
  text-align: right;
}
.paid-total span {
  display: block;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.paid-total strong {
  font-size: 26px;
  line-height: 1.4;
  font-variant-numeric: tabular-nums;
}
.ticket-summary {
  padding: 14px 16px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
}
.ticket-summary h3 {
  margin: 0;
  font-size: 16px;
  line-height: 1.6;
}
.ticket-summary p {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.ticket-summary p span {
  margin-left: 16px;
}
.order-facts {
  margin: 16px 0;
  font-size: 13px;
}
.order-facts > div {
  display: grid;
  grid-template-columns: 90px 1fr;
  gap: 12px;
  margin-top: 10px;
  line-height: 1.6;
}
dt {
  color: var(--el-text-color-secondary);
}
dd {
  margin: 0;
  overflow-wrap: anywhere;
}
.order-number {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 12px;
}
.visitor-section {
  border-top: 1px solid var(--el-border-color-lighter);
  padding: 14px 0;
}
.visitor-section h4 {
  margin: 0 0 8px;
  font-size: 13px;
}
.visitor-section :deep(.visitor-info) {
  flex-direction: row;
  flex-wrap: wrap;
  gap: 8px 18px;
  font-size: 13px;
}
.refund-reason {
  margin-top: 8px;
}
.refund-reason :deep(.el-form-item) {
  margin-bottom: 10px;
}
.refund-note {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  margin: 10px 0;
}
.el-alert + .el-alert {
  margin-top: 12px;
}
</style>
