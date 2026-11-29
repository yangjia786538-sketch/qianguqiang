<template>
  <section class="user-panel">
    <div class="user-toolbar">
      <div
        ><h2
          >用户管理 <small>{{ total }} 位</small></h2
        ></div
      >
      <el-input
        v-model="keyword"
        clearable
        maxlength="60"
        placeholder="搜索昵称 / 用户编号 / 授权手机号"
        @keyup.enter="search"
        @clear="search"
      />
      <el-button type="primary" :loading="loading" @click="search">查询</el-button>
      <el-button @click="reset">重置</el-button>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-table
      v-loading="loading"
      :data="rows"
      stripe
      row-key="id"
      empty-text="暂无符合条件的用户"
      max-height="calc(100vh - 370px)"
    >
      <el-table-column label="用户编号" prop="id" width="105" />
      <el-table-column label="昵称" min-width="130" show-overflow-tooltip
        ><template #default="{ row }">{{ row.nickname || '微信用户' }}</template></el-table-column
      >
      <el-table-column label="授权手机号" width="145"
        ><template #default="{ row }"
          ><span :class="{ muted: !row.mobile }">{{ row.mobile || '未授权' }}</span></template
        ></el-table-column
      >
      <el-table-column
        label="所属小程序"
        prop="channelName"
        min-width="160"
        show-overflow-tooltip
      />
      <el-table-column label="注册时间" width="170"
        ><template #default="{ row }">{{ date(row.registeredAt) }}</template></el-table-column
      >
      <el-table-column label="订单数" prop="orderCount" width="90" align="right" />
      <el-table-column label="实付金额" width="125" align="right"
        ><template #default="{ row }">¥{{ money(row.paidAmount) }}</template></el-table-column
      >
      <el-table-column label="状态" width="85"
        ><template #default="{ row }"
          ><el-tag size="small" :type="row.status === 0 ? 'success' : 'info'">{{
            row.status === 0 ? '正常' : '停用'
          }}</el-tag></template
        ></el-table-column
      >
      <el-table-column label="操作" width="105" fixed="right"
        ><template #default="{ row }"
          ><el-button type="primary" link @click="openOrders(row)">查看订单</el-button></template
        ></el-table-column
      >
    </el-table>
    <div class="user-footer"
      ><span>首次微信登录即注册；实付金额已扣除成功退款，不含测试订单。</span
      ><el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        :page-sizes="[10, 20, 50]"
        :total="total"
        layout="total, sizes, prev, pager, next"
        @current-change="load"
        @size-change="search"
    /></div>
    <el-drawer v-model="drawer" title="用户订单" size="min(880px, 95vw)">
      <div v-if="selected" class="drawer-user"
        ><strong>{{ selected.nickname || '微信用户' }}</strong
        ><span>编号 {{ selected.id }} · {{ selected.channelName }}</span></div
      >
      <el-alert v-if="ordersError" :title="ordersError" type="error" :closable="false"
        ><el-button link @click="loadOrders">重试</el-button></el-alert
      >
      <el-table v-loading="ordersLoading" :data="orders" stripe empty-text="该用户尚未下单">
        <el-table-column label="门票 / 场次" min-width="185"
          ><template #default="{ row }"
            ><strong>{{ row.productName }}</strong
            ><div class="muted">{{ row.sessionLabel }}</div></template
          ></el-table-column
        >
        <el-table-column label="数量" prop="quantity" width="65" />
        <el-table-column label="金额" width="100"
          ><template #default="{ row }"
            >¥{{ money(row.amount)
            }}<div v-if="row.simulatedPayment" class="muted">测试订单</div></template
          ></el-table-column
        >
        <el-table-column label="状态" width="110"
          ><template #default="{ row }">{{ status(row) }}</template></el-table-column
        >
        <el-table-column label="下单时间" width="170"
          ><template #default="{ row }">{{ date(row.createdAt) }}</template></el-table-column
        >
        <el-table-column label="订单编号" prop="id" min-width="150" show-overflow-tooltip />
      </el-table>
      <el-pagination
        v-model:current-page="ordersPage"
        :total="ordersTotal"
        :page-size="20"
        layout="total, prev, pager, next"
        class="orders-pages"
        @current-change="loadOrders"
      />
    </el-drawer>
  </section>
</template>

<script setup lang="ts">
import { ref, watch, onBeforeUnmount } from 'vue'
import * as api from '@/api/ticket'
import { formatDate } from '@/utils/formatTime'
const props = defineProps<{ channelId?: number }>()
const rows = ref<api.TicketUser[]>([]),
  total = ref(0),
  page = ref(1),
  pageSize = ref(20),
  keyword = ref(''),
  loading = ref(false),
  error = ref('')
const drawer = ref(false),
  selected = ref<api.TicketUser>(),
  orders = ref<api.TicketUserOrder[]>([]),
  ordersTotal = ref(0),
  ordersPage = ref(1),
  ordersLoading = ref(false),
  ordersError = ref('')
let requestId = 0,
  orderRequestId = 0
const money = (value: number) => (Number(value || 0) / 100).toFixed(2)
const date = (value: string | number) => (value ? formatDate(value, 'YYYY-MM-DD HH:mm') : '—')
function status(row: api.TicketUserOrder) {
  if (row.refundStatus === 'SUCCESS' || row.status === 'REFUNDED') return '已退款'
  if (row.refundStatus === 'APPLIED') return '退款待审核'
  if (row.refundStatus === 'PROCESSING') return '退款处理中'
  return row.status === 'PAID'
    ? row.pickedUp
      ? '已取票'
      : '待取票'
    : row.status === 'WAITING'
      ? '待付款'
      : '已关闭'
}
async function load() {
  const id = ++requestId
  loading.value = true
  error.value = ''
  rows.value = []
  try {
    const result = await api.getTicketUsers({
      channelId: props.channelId,
      keyword: keyword.value.trim(),
      page: page.value,
      pageSize: pageSize.value
    })
    if (id !== requestId) return
    rows.value = result.list
    total.value = result.total
  } catch {
    if (id === requestId) {
      error.value = '用户列表加载失败，请重新查询'
      total.value = 0
    }
  } finally {
    if (id === requestId) loading.value = false
  }
}
function search() {
  page.value = 1
  void load()
}
function reset() {
  keyword.value = ''
  search()
}
function openOrders(row: api.TicketUser) {
  selected.value = row
  ordersPage.value = 1
  drawer.value = true
  void loadOrders()
}
async function loadOrders() {
  if (!selected.value) return
  const id = ++orderRequestId
  ordersLoading.value = true
  ordersError.value = ''
  orders.value = []
  ordersTotal.value = 0
  try {
    const result = await api.getTicketUserOrders(
      selected.value.channelId,
      selected.value.id,
      ordersPage.value
    )
    if (id !== orderRequestId) return
    orders.value = result.list
    ordersTotal.value = result.total
  } catch {
    if (id === orderRequestId) ordersError.value = '订单加载失败，请重试'
  } finally {
    if (id === orderRequestId) ordersLoading.value = false
  }
}
watch(
  () => props.channelId,
  () => {
    drawer.value = false
    ++orderRequestId
    search()
  },
  { immediate: true }
)
onBeforeUnmount(() => {
  ++requestId
  ++orderRequestId
})
</script>

<style scoped>
.user-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
  flex-wrap: wrap;
}
.user-toolbar h2 {
  margin: 0;
  font-size: 18px;
  color: #244d40;
}
.user-toolbar small {
  margin-left: 8px;
  font-size: 12px;
  font-weight: 400;
  color: #84928b;
}
.user-toolbar .el-input {
  width: 290px;
  margin-left: auto;
}
.user-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding-top: 14px;
}
.user-footer > span,
.muted {
  color: #84928b;
  font-size: 12px;
}
.drawer-user {
  display: flex;
  gap: 14px;
  align-items: center;
  padding-bottom: 18px;
}
.drawer-user span {
  color: #84928b;
  font-size: 13px;
}
.orders-pages {
  margin-top: 18px;
  justify-content: flex-end;
}
@media (max-width: 700px) {
  .user-toolbar .el-input {
    margin-left: 0;
    width: 100%;
  }
}
</style>
