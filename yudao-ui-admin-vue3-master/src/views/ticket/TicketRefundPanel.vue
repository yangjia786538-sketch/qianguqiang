<template>
  <section class="refund-panel">
    <div class="refund-heading"
      ><div><h2>退票 / 退款订单</h2><p>按来源小程序审核，退款始终关联原支付订单。</p></div
      ><el-button :loading="loading" @click="load">刷新</el-button></div
    >
    <el-tabs v-model="section" class="refund-tabs">
      <el-tab-pane label="退款申请" name="requests">
        <div class="refund-filters"
          ><el-select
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
          ><span>当前范围：{{ channelName || '全部小程序' }}</span></div
        >
        <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
        <el-table v-loading="loading" :data="rows" row-key="id" empty-text="暂无退款申请">
          <el-table-column label="来源小程序" min-width="170" fixed="left"
            ><template #default="{ row }"
              ><strong>{{ row.channelName }}</strong
              ><small class="subline">{{ row.appid }}</small></template
            ></el-table-column
          >
          <el-table-column label="门票 / 原订单" min-width="230"
            ><template #default="{ row }"
              ><span>{{ row.productName }}</span
              ><small class="subline">{{ row.sessionLabel }}</small
              ><small class="subline">{{ row.orderId }}</small></template
            ></el-table-column
          >
          <el-table-column label="取票人" min-width="170"
            ><template #default="{ row }"
              ><TicketVisitorInfo
                :order-id="row.orderId"
                :name="row.guestNameMasked"
                :mobile="row.guestMobileMasked"
                :id-card="row.guestIdMasked"
                purpose="退票退款审核与游客联系" /></template
          ></el-table-column>
          <el-table-column label="申请金额" width="145"
            ><template #default="{ row }"
              ><strong>¥{{ yuan(row.amount) }}</strong
              ><small class="subline">实付 ¥{{ yuan(row.paidAmount) }}</small
              ><small class="subline">全额退款 · 不收手续费</small></template
            ></el-table-column
          >
          <el-table-column label="申请原因" prop="reason" min-width="150" show-overflow-tooltip />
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
          <el-table-column label="申请时间" prop="createdAt" min-width="175" />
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
        ><div class="refund-pager"
          ><el-button :disabled="page === 1 || loading" @click="previousPage">上一页</el-button
          ><span>第 {{ page }} 页</span
          ><el-button :disabled="rows.length < 20 || loading" @click="nextPage"
            >下一页</el-button
          ></div
        >
      </el-tab-pane>
      <el-tab-pane v-if="canConfig" label="退票规则" name="rules">
        <el-empty v-if="!channelId" description="请在上方选择要配置的小程序" />
        <template v-else
          ><el-alert
            title="新规则仅影响之后创建的订单，旧订单继续按下单时规则处理。未取票才可申请，全部申请均需人工审核。"
            type="info"
            :closable="false"
            show-icon
          />
          <el-alert v-if="ruleError" :title="ruleError" type="error" :closable="false" />
          <el-form class="rule-form" label-position="top" v-loading="ruleLoading"
            ><el-form-item label="适用范围"
              ><el-select v-model="target" filterable style="width: 100%" @change="selectRule"
                ><el-option label="这个小程序的默认规则" :value="0" /><el-option
                  v-for="p in products"
                  :key="p.id"
                  :label="p.name + ' / ' + p.sessionLabel"
                  :value="p.id" /></el-select
            ></el-form-item>
            <p v-if="target && !rules.some((r) => r.productId === target)" class="muted"
              >该规格当前继承小程序默认规则。保存后将使用独立规则。</p
            >
            <el-form-item label="允许用户申请退款"
              ><el-switch v-model="form.enabled" /></el-form-item
            ><el-form-item label="至少提前多少分钟申请（0 表示演出开始前；无日期门票仅限取票前）"
              ><el-input-number
                v-model="form.beforeMinutes"
                :min="0"
                :max="525600"
                :precision="0"
                :disabled="!form.enabled"
            /></el-form-item>

            <el-button
              v-hasPermi="['ticket:config:update']"
              type="primary"
              :loading="saving"
              :disabled="ruleLoading || !!ruleError"
              @click="saveRule"
              >保存退票规则</el-button
            ></el-form
          >
        </template>
      </el-tab-pane>
    </el-tabs>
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
        ><el-table-column prop="action" label="操作" width="110" /><el-table-column
          prop="operatorId"
          label="操作人"
          width="90" /><el-table-column prop="note" label="说明" /><el-table-column
          prop="createdAt"
          label="时间"
          min-width="165" /></el-table
    ></el-dialog>
  </section>
</template>
<script setup lang="ts">
import TicketVisitorInfo from './TicketVisitorInfo.vue'
import { ref, reactive, computed, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { checkPermi } from '@/utils/permission'
import * as api from '@/api/ticket'
const props = defineProps<{ channelId?: number; channelName?: string }>()
const canConfig = computed(() => checkPermi(['ticket:config:query']))
const labels: Record<string, string> = {
  APPLIED: '待审核',
  PROCESSING: '退款处理中',
  SUCCESS: '已退款',
  REJECTED: '已拒绝',
  FAILED: '退款失败'
}
const section = ref('requests'),
  status = ref(''),
  page = ref(1),
  rows = ref<api.TicketRefund[]>([]),
  loading = ref(false),
  error = ref('')
let request = 0,
  ruleRequest = 0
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
      page: page.value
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
const rules = ref<api.RefundRule[]>([]),
  products = ref<{ id: number; name: string; sessionLabel: string }[]>([]),
  target = ref(0),
  ruleLoading = ref(false),
  ruleError = ref(''),
  saving = ref(false)
const form = reactive({ enabled: false, beforeMinutes: 0, note: '' })
function selectRule() {
  const r =
    rules.value.find((r) => r.productId === target.value) ||
    rules.value.find((r) => r.productId === 0)
  form.enabled = r?.enabled || false
  form.beforeMinutes = r?.beforeMinutes || 0
  form.note = r?.note || ''
}
async function loadRules() {
  const key = ++ruleRequest
  ruleError.value = ''
  rules.value = []
  products.value = []
  target.value = 0
  if (!props.channelId || !canConfig.value) return
  ruleLoading.value = true
  try {
    const [r, p] = await Promise.all([
      api.getRefundRules(props.channelId),
      api.getRefundProducts(props.channelId)
    ])
    if (key === ruleRequest) {
      rules.value = r
      products.value = p
      selectRule()
    }
  } catch {
    if (key === ruleRequest) ruleError.value = '退票规则加载失败，请重试'
  } finally {
    if (key === ruleRequest) ruleLoading.value = false
  }
}
async function saveRule() {
  if (!props.channelId || saving.value || ruleLoading.value) return
  const channel = props.channelId
  saving.value = true
  try {
    await api.saveRefundRule({
      channelId: channel,
      productId: target.value,
      ...form,
      feeBps: 0
    })
    ElMessage.success('规则已保存，仅对新订单生效')
    if (channel === props.channelId) await loadRules()
  } catch {
    ElMessage.error('保存失败，请核对规则后重试')
  } finally {
    saving.value = false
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
    page.value = 1
    load()
    loadRules()
  },
  { immediate: true }
)
</script>
<style scoped>
.refund-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin: 8px 0 24px;
}
.refund-heading h2 {
  font-size: 22px;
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
  gap: 18px;
  margin: 18px 0;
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
.rule-form {
  max-width: 620px;
  padding: 24px 0;
}
.refund-tabs :deep(.el-tabs__header) {
  display: block !important;
}
.refund-tabs :deep(.el-tabs__content) {
  overflow: visible;
}
</style>
