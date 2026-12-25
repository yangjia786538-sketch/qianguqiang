<template>
  <section class="order-report">
    <div class="report-heading"
      ><h2>订单查看</h2
      ><el-button :loading="exporting" @click="exportOrders">导出 Excel</el-button></div
    >
    <el-form class="report-filters" @submit.prevent="search">
      <el-input
        v-model="orderNo"
        aria-label="搜索订单号"
        clearable
        placeholder="订单号（支持部分匹配）"
        maxlength="80"
        class="order-search"
      />
      <el-input
        v-model="productName"
        aria-label="搜索门票名称"
        clearable
        placeholder="门票名称（支持关键词）"
        maxlength="80"
        class="product-search"
      />
      <el-date-picker
        v-model="dates"
        aria-label="下单日期范围"
        type="daterange"
        value-format="YYYY-MM-DD"
        start-placeholder="下单开始日期"
        end-placeholder="结束日期"
      />
      <el-select v-model="state" aria-label="筛选订单状态" class="state-filter"
        ><el-option label="全部订单" value="ALL" /><el-option
          label="已付款"
          value="PAID" /><el-option label="已退款" value="REFUNDED"
      /></el-select>
      <el-button type="primary" native-type="submit" :loading="loading">查询</el-button
      ><el-button @click="reset">重置</el-button>
    </el-form>
    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
    <el-table
      :data="rows"
      v-loading="loading"
      row-key="id"
      class="report-table"
      empty-text="暂无符合条件的订单"
    >
      <el-table-column label="门票 / 订单" min-width="220"
        ><template #default="{ row }"
          ><el-button class="product-link" link @click="openOrder(row)">{{
            row.productName
          }}</el-button
          ><small class="order-id">{{ row.id }}</small></template
        ></el-table-column
      >
      <el-table-column label="来源小程序" min-width="118"
        ><template #default="{ row }">{{
          row.channelName || channelName(row.channelId)
        }}</template></el-table-column
      >
      <el-table-column label="演出时间" width="142"
        ><template #default="{ row }"
          ><span>{{ performanceText(row) }}</span
          ><small>{{ row.quantity }}{{ row.unit || '张' }}</small></template
        ></el-table-column
      >
      <el-table-column label="取票人 / 手机号 / 身份证号" width="208">
        <template #default="{ row }">
          <TicketVisitorInfo
            :order-id="row.id"
            :name="row.guestNameMasked"
            :mobile="row.guestMobileMasked"
            :id-card="row.guestIdMasked"
            purpose="后台订单查询核对取票人"
          />
        </template>
      </el-table-column>
      <el-table-column label="订单金额" width="108" align="right"
        ><template #default="{ row }"
          ><strong class="amount">¥{{ ticketMoney(row.amount) }}</strong
          ><small>{{ row.simulatedPayment ? '模拟支付' : '微信支付' }}</small></template
        ></el-table-column
      >
      <el-table-column label="状态" width="103"
        ><template #default="{ row }"
          ><el-tag :type="orderStatusType(row)" size="small">{{
            orderStatus(row)
          }}</el-tag></template
        ></el-table-column
      >
      <el-table-column label="下单时间" width="108">
        <template #default="{ row }">
          <span>{{ ticketDate(row.createdAt) }}</span>
          <small>{{ ticketDate(row.createdAt, true).slice(11) }}</small>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="110" fixed="right"
        ><template #default="{ row }"
          ><el-button link type="primary" @click="openOrder(row)">详情</el-button
          ><el-button
            v-if="canStartRefund(row) && canRefund"
            link
            type="primary"
            @click="openOrder(row, true)"
            >退款</el-button
          ></template
        ></el-table-column
      >
    </el-table>
    <el-pagination
      v-if="total > 0"
      class="report-pagination"
      v-model:current-page="page"
      :page-size="20"
      :total="total"
      layout="total, prev, pager, next"
      @current-change="load"
    />
    <TicketOrderDialog :key="channelId || 'all'" ref="orderDialog" @updated="load" />
  </section>
</template>
<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import request from '@/config/axios'
import download from '@/utils/download'
import { checkPermi } from '@/utils/permission'
import type { Channel, TicketOrder } from '@/api/ticket'
import TicketOrderDialog from './TicketOrderDialog.vue'
import TicketVisitorInfo from './TicketVisitorInfo.vue'
import {
  canStartRefund,
  orderStatus,
  orderStatusType,
  performanceText,
  ticketDate,
  ticketMoney
} from './order-display'
const props = defineProps<{ channelId?: number; channels?: Channel[] }>()
const dates = ref<string[]>([]),
  orderNo = ref(''),
  productName = ref(''),
  state = ref('ALL'),
  page = ref(1)
const rows = ref<TicketOrder[]>([]),
  total = ref(0),
  loading = ref(false),
  exporting = ref(false),
  error = ref('')
const orderDialog = ref<InstanceType<typeof TicketOrderDialog>>()
const canRefund = computed(
  () => checkPermi(['ticket:refund:query']) && checkPermi(['ticket:refund:review'])
)
const channelName = (id: number) =>
  props.channels?.find((c) => c.id === id)?.name || '小程序 #' + id
let generation = 0
const params = () => ({
  channelId: props.channelId,
  start: dates.value?.[0],
  end: dates.value?.[1],
  orderNo: orderNo.value.trim(),
  productName: productName.value.trim(),
  state: state.value
})
function openOrder(row: TicketOrder, refund = false) {
  const channel = props.channels?.find((c) => c.id === row.channelId)
  orderDialog.value?.open(
    { ...row, channelName: row.channelName || channel?.name, appid: channel?.appid },
    refund
  )
}
async function load() {
  const current = ++generation
  loading.value = true
  error.value = ''
  try {
    const result = await request.get({
      url: '/ticket/order-report/list',
      params: { ...params(), page: page.value }
    })
    if (current === generation) {
      rows.value = result.list
      total.value = result.total
    }
  } catch {
    if (current === generation) {
      rows.value = []
      total.value = 0
      error.value = '订单加载失败，请重试。'
    }
  } finally {
    if (current === generation) loading.value = false
  }
}
function search() {
  page.value = 1
  return load()
}
function reset() {
  dates.value = []
  orderNo.value = ''
  productName.value = ''
  state.value = 'ALL'
  return search()
}
async function exportOrders() {
  if (exporting.value) return
  exporting.value = true
  try {
    download.excel(
      await request.download({ url: '/ticket/order-report/export', params: params() }),
      '订单.xlsx'
    )
  } finally {
    exporting.value = false
  }
}
watch(() => props.channelId, search, { immediate: true })
onBeforeUnmount(() => {
  ++generation
})
</script>
<style scoped>
.report-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}
h2 {
  margin: 0;
  font-size: 20px;
}
.report-filters {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;
}
.order-search {
  width: 238px;
}
.product-search {
  width: 210px;
}
.state-filter {
  width: 130px;
}
.report-filters :deep(.el-date-editor) {
  flex: 0 1 275px;
}
.report-filters :deep(.el-button + .el-button) {
  margin-left: 0;
}
.report-table {
  font-size: 13px;
}
.report-table :deep(.el-table__cell) {
  padding: 12px 0;
}
.report-table :deep(.cell) {
  line-height: 1.6;
  word-break: normal;
  overflow-wrap: anywhere;
}
.report-table :deep(.el-button + .el-button) {
  margin-left: 8px;
}
.product-link {
  height: auto;
  max-width: 100%;
  font-size: 13px;
  font-weight: 600;
  text-align: left;
  white-space: normal;
  line-height: 1.6;
}
.report-table small {
  display: block;
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.order-id {
  white-space: normal;
  overflow-wrap: anywhere;
  user-select: text;
  font-variant-numeric: tabular-nums;
}
.amount {
  font-size: 15px;
  font-variant-numeric: tabular-nums;
}
.report-pagination {
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
