<template>
  <section class="refund-panel">
    <div class="refund-heading"
      ><div><h2>退款记录</h2></div
      ><el-button :loading="loading" @click="load">刷新</el-button></div
    >
    <div class="refund-content">
      <section class="refund-records">
        <el-form class="refund-filters" @submit.prevent="changeStatus">
          <el-input
            v-model="orderQuery"
            clearable
            placeholder="搜索原订单号"
            aria-label="搜索退款订单号"
            maxlength="64"
            style="width: 300px"
          />
          <el-select
            v-model="status"
            clearable
            placeholder="全部退款状态"
            style="width: 190px"
            @change="changeStatus"
            ><el-option
              v-for="(label, key) in labels"
              :key="key"
              :label="label"
              :value="key" /></el-select
          ><el-button type="primary" native-type="submit">查询</el-button></el-form
        >
        <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
        <el-table v-loading="loading" :data="rows" row-key="id" empty-text="暂无退款记录">
          <el-table-column label="来源小程序" min-width="170" fixed="left"
            ><template #default="{ row }"
              ><strong>{{ row.channelName }}</strong></template
            ></el-table-column
          >
          <el-table-column label="门票 / 原订单" min-width="230"
            ><template #default="{ row }"
              ><span>{{ row.productName }}</span
              ><small class="subline">{{ row.sessionLabel }}</small
              ><small class="subline">{{ row.orderId }}</small></template
            ></el-table-column
          >
          <el-table-column label="取票人 / 手机号 / 身份证号" min-width="208">
            <template #default="{ row }">
              <TicketVisitorInfo
                :order-id="row.orderId"
                :name="row.guestNameMasked"
                :mobile="row.guestMobileMasked"
                :id-card="row.guestIdMasked"
                purpose="后台退款记录核对取票人"
              />
            </template>
          </el-table-column>
          <el-table-column label="退款金额" width="145"
            ><template #default="{ row }"
              ><strong>¥{{ yuan(row.amount) }}</strong
              ><small class="subline">实付 ¥{{ yuan(row.paidAmount) }}</small></template
            ></el-table-column
          >
          <el-table-column label="退款原因" prop="reason" min-width="150" show-overflow-tooltip />
          <el-table-column label="状态" width="160"
            ><template #default="{ row }"
              ><el-tag
                :type="
                  row.status === 'SUCCESS' ? 'success' : row.status === 'FAILED' ? 'danger' : 'info'
                "
                >{{ labels[row.status] }}</el-tag
              ><small v-if="row.simulatedPayment" class="subline">模拟退款 · 无真实资金</small
              ><small class="subline">{{ row.errorMessage || row.reviewNote }}</small></template
            ></el-table-column
          >
          <el-table-column label="发起时间" min-width="160"
            ><template #default="{ row }">{{
              ticketDate(row.createdAt, true)
            }}</template></el-table-column
          >
          <el-table-column label="操作" width="190" fixed="right"
            ><template #default="{ row }"
              ><template v-if="row.status === 'APPLIED'"
                ><el-button
                  v-hasPermi="['ticket:refund:review']"
                  link
                  type="primary"
                  :disabled="busy"
                  @click="openReview(row, true)"
                  >同意退款</el-button
                ><el-button
                  v-hasPermi="['ticket:refund:review']"
                  link
                  type="danger"
                  :disabled="busy"
                  @click="openReview(row, false)"
                  >拒绝</el-button
                ></template
              ><el-button
                v-if="['FAILED', 'PROCESSING'].includes(row.status)"
                v-hasPermi="['ticket:refund:review']"
                link
                type="primary"
                :disabled="busy"
                @click="retry(row)"
                >核对 / 重试</el-button
              ><el-button link @click="showLogs(row)">记录</el-button></template
            ></el-table-column
          > </el-table
        ><div v-if="rows.length || page > 1" class="refund-pager"
          ><el-button :disabled="page === 1 || loading" @click="previousPage">上一页</el-button
          ><span>第 {{ page }} 页</span
          ><el-button :disabled="rows.length < 20 || loading" @click="nextPage"
            >下一页</el-button
          ></div
        >
      </section>
    </div>
    <el-dialog
      v-model="reviewOpen"
      :title="approve ? '审核通过并退款' : '拒绝退款申请'"
      width="520px"
      :close-on-click-modal="false"
      :close-on-press-escape="!busy"
      :show-close="!busy"
      :before-close="
        (done) => {
          if (!busy) done()
        }
      "
    >
      <template v-if="selected"
        ><el-descriptions :column="1" border
          ><el-descriptions-item label="来源小程序">{{ selected.channelName }}</el-descriptions-item
          ><el-descriptions-item label="原订单">{{ selected.orderId }}</el-descriptions-item
          ><el-descriptions-item label="退款金额"
            >¥{{ yuan(selected.amount) }}（全额退回，不收手续费）</el-descriptions-item
          ><el-descriptions-item label="申请原因">{{
            selected.reason
          }}</el-descriptions-item></el-descriptions
        >
        <el-alert
          style="margin: 16px 0"
          :title="
            selected.simulatedPayment
              ? '本单为模拟退款，不调用真实资金接口'
              : approve
                ? '同意后将向原支付渠道发起退款，受理不等于到账'
                : '拒绝后会向用户显示原因，并恢复此订单取票资格'
          "
          type="warning"
          :closable="false" /><el-input
          v-model="note"
          type="textarea"
          maxlength="500"
          :placeholder="approve ? '审核备注（选填）' : '请填写拒绝原因（必填）'" /></template
      ><el-alert v-if="reviewError" :title="reviewError" type="error" :closable="false" />
      <template #footer
        ><el-button :disabled="busy" @click="reviewOpen = false">取消</el-button
        ><el-button :type="approve ? 'primary' : 'danger'" :loading="busy" @click="submitReview">{{
          approve ? '确认同意并发起退款' : '确认拒绝'
        }}</el-button></template
      >
    </el-dialog>
    <el-dialog v-model="logOpen" title="退款操作记录" width="620px"
      ><el-alert v-if="logError" :title="logError" type="error" :closable="false" /><el-table
        :data="logs"
        v-loading="logLoading"
        ><el-table-column label="操作" width="130"
          ><template #default="{ row }">{{
            actionLabels[row.action] || row.action
          }}</template></el-table-column
        ><el-table-column prop="operatorId" label="操作人" width="90" /><el-table-column
          prop="note"
          label="说明"
        /><el-table-column label="时间" min-width="165"
          ><template #default="{ row }">{{
            ticketDate(row.createdAt, true)
          }}</template></el-table-column
        ></el-table
      ></el-dialog
    >
  </section>
</template>
<script setup lang="ts">
import { ticketDate } from './order-display'
import TicketVisitorInfo from './TicketVisitorInfo.vue'
import { ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as api from '@/api/ticket'
const actionLabels: Record<string, string> = {
  MANUAL_REFUND: '后台发起退款',
  APPLY: '历史退款申请',
  APPROVE: '审核通过',
  REJECT: '拒绝退款',
  RETRY: '核对 / 重试',
  SUCCESS: '退款成功',
  FAILED: '退款失败',
  CALLBACK: '支付渠道通知',
  DISPATCH: '提交支付渠道'
}
const props = defineProps<{ channelId?: number; channelName?: string }>()
const labels: Record<string, string> = {
  APPLIED: '待处理（历史申请）',
  PROCESSING: '退款处理中',
  SUCCESS: '已退款',
  REJECTED: '已拒绝',
  FAILED: '退款失败'
}
const status = ref(''),
  page = ref(1),
  rows = ref<api.TicketRefund[]>([]),
  loading = ref(false),
  error = ref('')
const orderQuery = ref('')
let request = 0
const yuan = (amount: number) => (amount / 100).toFixed(2)
function changeStatus() {
  page.value = 1
  load()
}
function previousPage() {
  page.value--
  load()
}
function nextPage() {
  page.value++
  load()
}
async function load() {
  const key = ++request
  loading.value = true
  error.value = ''
  try {
    const list = await api.getRefunds({
      channelId: props.channelId,
      status: status.value || undefined,
      page: page.value,
      orderId: orderQuery.value.trim() || undefined
    })
    if (key === request) rows.value = list
  } catch {
    if (key === request) {
      rows.value = []
      error.value = '退款列表加载失败，请重试'
    }
  } finally {
    if (key === request) loading.value = false
  }
}
const selected = ref<api.TicketRefund>(),
  approve = ref(true),
  reviewOpen = ref(false),
  busy = ref(false),
  note = ref(''),
  reviewError = ref('')
function openReview(row: api.TicketRefund, allowed: boolean) {
  selected.value = row
  approve.value = allowed
  note.value = ''
  reviewError.value = ''
  reviewOpen.value = true
}
async function submitReview() {
  if (!selected.value || busy.value) return
  if (!approve.value && !note.value.trim()) {
    reviewError.value = '请填写拒绝原因'
    return
  }
  busy.value = true
  reviewError.value = ''
  try {
    await api.reviewRefund({
      id: selected.value.id,
      approve: approve.value,
      note: note.value.trim()
    })
    reviewOpen.value = false
    ElMessage.success(approve.value ? '审核完成，请以退款结果为准' : '已拒绝申请')
    await load()
  } catch {
    reviewError.value = '审核未完成，请刷新列表核对状态后重试'
  } finally {
    busy.value = false
  }
}
async function retry(row: api.TicketRefund) {
  try {
    await ElMessageBox.confirm('沿用原退款单号核对或重试，不会生成新的退款申请。', '核对退款')
    busy.value = true
    await api.retryRefund(row.id)
    await load()
  } catch {
  } finally {
    busy.value = false
  }
}
const logOpen = ref(false),
  logLoading = ref(false),
  logError = ref(''),
  logs = ref<Record<string, any>[]>([])
async function showLogs(row: api.TicketRefund) {
  logOpen.value = true
  logLoading.value = true
  logError.value = ''
  logs.value = []
  try {
    logs.value = await api.getRefundLogs(row.id)
  } catch {
    logError.value = '记录加载失败'
  } finally {
    logLoading.value = false
  }
}
watch(
  () => props.channelId,
  () => {
    orderQuery.value = ''
    page.value = 1
    load()
  },
  { immediate: true }
)
</script>
<style scoped>
.refund-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin: 0 0 16px;
}
.refund-heading h2 {
  font-size: 20px;
  margin: 0 0 8px;
}
.refund-heading p,
.muted {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.refund-filters {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0 0 16px;
  flex-wrap: wrap;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.subline {
  display: block;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  margin-top: 5px;
  word-break: break-all;
}
.refund-pager {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 14px;
  margin-top: 20px;
}
</style>
