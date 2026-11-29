<template>
  <section class="calendar-overview"
    ><div class="calendar-heading"
      ><div><h2>价格日历</h2><p>按商品和规格查找排期，调整每日价格、库存或售卖状态。</p></div
      ><el-button :loading="loading" @click="load">刷新</el-button></div
    ><el-alert v-if="error" :title="error" type="error" :closable="false" /><div
      class="calendar-filter"
      ><el-input
        v-model="search"
        placeholder="搜索商品或规格"
        clearable
        style="max-width: 340px"
      /><span>共 {{ entries.length }} 个规格</span></div
    ><el-table v-loading="loading" :data="filtered" class="calendar-products"
      ><el-table-column label="商品 / 规格" min-width="240"
        ><template #default="{ row }"
          ><strong>{{ row.goodsName }}</strong
          ><p>{{ row.label }}</p></template
        ></el-table-column
      ><el-table-column label="售卖方式" width="150"
        ><template #default="{ row }"
          ><el-tag effect="plain">{{
            row.product.scheduled ? '按日期场次' : '固定价格'
          }}</el-tag></template
        ></el-table-column
      ><el-table-column label="操作" width="180"
        ><template #default="{ row }"
          ><el-button v-if="row.product.scheduled" type="primary" plain @click="selected = row"
            >打开价格日历</el-button
          ><span v-else class="muted">在门票商品中编辑</span></template
        ></el-table-column
      ><template #empty
        ><el-empty description="暂无已保存的门票规格，请先在门票商品中添加" /></template></el-table
    ><TicketSchedulePanel
      v-if="selected"
      :key="selected.product.id"
      :product="selected.product"
      :fixed-time="selected.fixedTime"
      @close="selected = undefined"
      @updated="load"
  /></section>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import * as api from '@/api/ticket'
import TicketSchedulePanel from './TicketSchedulePanel.vue'
const props = defineProps<{ channelId: number; legacyProducts: api.Product[] }>()
type Entry = { goodsName: string; label: string; product: api.Product; fixedTime?: string }
const groups = ref<api.Goods[]>([]),
  selected = ref<Entry>(),
  loading = ref(false),
  error = ref(''),
  search = ref('')
let generation = 0
const entries = computed<Entry[]>(() => [
  ...groups.value.flatMap((g) =>
    g.variants
      .filter((v) => v.id)
      .map((v) => ({
        goodsName: g.name,
        label: v.values.join(' / '),
        fixedTime: v.values[g.dimensions.findIndex((d) => d.name === '演出场次')],
        product: {
          id: v.id,
          channelId: g.channelId,
          name: g.name + ' · ' + v.values.join(' / '),
          coverUrl: g.coverUrl,
          description: g.description,
          sessionLabel: v.values.join(' / '),
          price: v.price,
          stock: v.stock,
          scheduled: true,
          enabled: v.enabled,
          unit: v.unit
        }
      }))
  ),
  ...props.legacyProducts.map((p) => ({ goodsName: p.name, label: p.sessionLabel, product: p }))
])
const filtered = computed(() =>
  entries.value.filter((e) => (e.goodsName + ' ' + e.label).includes(search.value))
)
async function load() {
  const id = ++generation
  loading.value = true
  error.value = ''
  try {
    const data = await api.getGoods(props.channelId)
    if (id === generation) groups.value = data
  } catch (e) {
    if (id === generation) error.value = e instanceof Error ? e.message : '价格日历加载失败'
  } finally {
    if (id === generation) loading.value = false
  }
}
watch(
  () => props.channelId,
  () => {
    groups.value = []
    selected.value = undefined
    load()
  },
  { immediate: true }
)
</script>
<style scoped lang="scss">
.calendar-overview {
  background: #fff;
  border: 1px solid #e4f3ee;
  border-radius: 12px;
  padding: 26px;
}
.calendar-heading {
  display: flex;
  justify-content: space-between;
  gap: 20px;
  align-items: center;
}
.calendar-heading h2 {
  font-size: 23px;
  font-weight: 600;
  color: #264d3f;
  margin: 0 0 10px;
}
.calendar-heading p {
  font-size: 13px;
  color: #8ba99e;
  margin: 0;
}
.calendar-filter {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  margin: 26px 0 20px;
}
.calendar-filter > span,
.muted {
  font-size: 12px;
  color: #8ba99e;
}
.calendar-products strong {
  font-size: 13px;
  font-weight: 550;
}
.calendar-products p {
  font-size: 12px;
  color: #8ba99e;
  margin: 4px 0;
}
.calendar-overview :deep(.el-button--primary) {
  --el-color-primary: #17805c;
}
.calendar-overview :deep(th.el-table__cell) {
  background: #f5fcf9;
}
</style>
