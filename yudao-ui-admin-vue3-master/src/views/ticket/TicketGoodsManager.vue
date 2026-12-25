<template>
  <section class="goods-manager">
    <div v-if="!editing" class="goods-toolbar"
      ><div
        ><h2
          >门票商品 <em>{{ goods.length }}</em></h2
        ></div
      ><el-button
        v-hasPermi="['ticket:config:update']"
        type="primary"
        size="large"
        :icon="Plus"
        :disabled="loading || !!error"
        @click="open()"
        >新增门票</el-button
      ></div
    >
    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon
      ><el-button link @click="load">重新加载</el-button></el-alert
    >
    <div v-if="!editing" class="collection-summary"
      ><span
        >共 <b>{{ goods.length }}</b> 款商品</span
      ><span
        ><i class="live-dot"></i>上架中 <b>{{ goods.filter((g) => g.enabled).length }}</b></span
      ><span
        >未上架 <b>{{ goods.filter((g) => !g.enabled).length }}</b></span
      ><el-button link :loading="loading" @click="load">刷新列表</el-button></div
    >
    <div v-if="!editing" class="goods-filters"
      ><el-input
        v-model="search"
        placeholder="搜索商品名称"
        clearable
        style="max-width: 300px"
      /><el-radio-group v-model="filter"
        ><el-radio-button value="all">全部</el-radio-button
        ><el-radio-button value="live">上架中</el-radio-button
        ><el-radio-button value="draft">未上架 / 已下架</el-radio-button></el-radio-group
      ></div
    >
    <div v-if="!editing" v-loading="loading" class="goods-list">
      <el-empty
        v-if="!loading && !error && !filtered.length"
        :description="goods.length ? '没有找到符合条件的商品' : '先添加门票，再设置规格和可售日期'"
        ><el-button v-if="goods.length" @click="resetFilters">清除筛选</el-button
        ><el-button v-else v-hasPermi="['ticket:config:update']" type="primary" @click="open()"
          >新增门票</el-button
        ></el-empty
      >
      <article v-for="g in filtered" :key="g.id" class="goods-card"
        ><el-image v-if="g.coverUrl" :src="g.coverUrl" fit="cover" class="goods-cover" /><div
          v-else
          class="goods-cover cover-empty"
          ><Ticket /></div
        ><div class="goods-info"
          ><div class="goods-title"
            ><h3>{{ g.name }}</h3
            ><el-tag :type="g.enabled ? 'success' : 'info'" effect="light">{{
              g.enabled ? '上架中' : '未上架'
            }}</el-tag></div
          ><p>{{
            g.dimensions.find((d) => d.name === '演出场次')?.values.join('、') || '暂未设置场次'
          }}</p
          ><div class="goods-meta"
            ><strong v-if="g.saleFromPrice != null">在售 ¥{{ (g.saleFromPrice / 100).toFixed(2) }}<small> 起</small></strong
            ><strong v-else-if="g.differentPrices != null">暂无可售场次</strong
            ><span>票档价 ¥{{ minPrice(g) }} 起</span
            ><span
              >{{
                g.dimensions.find((d) => d.name === '门票类别')?.values.length || g.variants.length
              }}
              种票</span
            ><el-tag v-if="g.differentPrices" type="warning" size="small">{{ g.differentPrices }} 场价格不同</el-tag></div
          ></div
        ><div class="goods-actions"
          ><el-button v-hasPermi="['ticket:config:update']" type="primary" plain @click="open(g)"
            >编辑</el-button
          ><el-button
            v-if="g.differentPrices"
            v-hasPermi="['ticket:config:update']"
            @click="syncGoods = g"
            >同步场次价</el-button
          ><el-popover trigger="click" width="300" placement="bottom-end">
            <template #reference
              ><el-button :disabled="!g.variants.some((v) => v.id)">价格日历</el-button></template
            >
            <div class="calendar-picker"
              ><el-button
                v-for="variant in g.variants.filter((v) => v.id)"
                :key="variant.id"
                link
                @click="openPriceCalendar(g, variant)"
                >{{ variant.values.join(' · ') }}</el-button
              ></div
            > </el-popover
          ><el-button
            v-if="g.enabled"
            v-hasPermi="['ticket:config:update']"
            type="danger"
            plain
            :loading="unpublishing === g.id"
            :disabled="unpublishing !== undefined"
            @click="unpublish(g)"
            >下架</el-button
          ><el-button
            v-else
            v-hasPermi="['ticket:config:update']"
            type="success"
            plain
            :disabled="unpublishing !== undefined"
            @click="open(g, 3)"
            >检查并上架</el-button
          ></div
        ></article
      >
    </div>
    <el-collapse v-if="!editing && legacyProducts.length" class="legacy"
      ><el-collapse-item :title="'原有票档 · ' + legacyProducts.length + ' 个'" name="legacy"
        ><p class="muted">原有票档仍可正常售卖，可继续编辑资料和价格日历。</p
        ><el-table :data="legacyProducts"
          ><el-table-column prop="name" label="票档名称" /><el-table-column label="状态" width="100"
            ><template #default="{ row }">{{
              row.enabled ? '上架中' : '未上架'
            }}</template></el-table-column
          ><el-table-column label="操作" width="200"
            ><template #default="{ row }"
              ><el-button link type="primary" @click="$emit('editLegacy', row)">编辑资料</el-button
              ><el-button
                v-if="row.scheduled"
                link
                type="primary"
                @click="$emit('scheduleLegacy', row)"
                >价格日历</el-button
              ></template
            ></el-table-column
          ></el-table
        ></el-collapse-item
      ></el-collapse
    >
    <TicketPriceSync
      v-if="syncGoods"
      :goods="syncGoods"
      @close="syncGoods = undefined"
      @updated="calendarUpdated"
    />
    <TicketSchedulePanel
      v-if="calendarSelection"
      :key="calendarSelection.product.id"
      :product="calendarSelection.product"
      :fixed-time="calendarSelection.fixedTime"
      @close="calendarSelection = undefined"
      @updated="calendarUpdated"
    />
    <TicketGoodsEditor
      ref="editorRef"
      v-if="editing"
      :key="editorKey"
      :goods="editing"
      :initial-step="initialStep"
      @close="editing = undefined"
      @saved="onSaved"
    />
  </section>
</template>
<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { Plus, Ticket } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as api from '@/api/ticket'
import TicketGoodsEditor from './TicketGoodsEditor.vue'
import TicketSchedulePanel from './TicketSchedulePanel.vue'
import TicketPriceSync from './TicketPriceSync.vue'
const props = defineProps<{ channelId: number; legacyProducts: api.Product[] }>()
const emit = defineEmits<{
  editLegacy: [api.Product]
  scheduleLegacy: [api.Product]
  updated: []
  editingChange: [boolean]
}>()
const goods = ref<api.Goods[]>([]),
  loading = ref(false),
  error = ref(''),
  search = ref(''),
  filter = ref('all')
const editing = ref<api.Goods>(),
  initialStep = ref(0),
  editorKey = ref(0)
watch(editing, (value) => emit('editingChange', !!value))
onBeforeUnmount(() => emit('editingChange', false))
const editorRef = ref<InstanceType<typeof TicketGoodsEditor>>()
const calendarSelection = ref<{ product: api.Product; fixedTime?: string }>()
const syncGoods = ref<api.Goods>()
watch(
  () => props.channelId,
  () => {
    calendarSelection.value = undefined
    syncGoods.value = undefined
  }
)
async function calendarUpdated() {
  await load()
  emit('updated')
}
function openPriceCalendar(g: api.Goods, variant: api.GoodsVariant) {
  calendarSelection.value = {
    fixedTime: variant.values[g.dimensions.findIndex((d) => d.name === '演出场次')],
    product: {
      id: variant.id,
      channelId: g.channelId,
      name: g.name + ' · ' + variant.values.join(' / '),
      coverUrl: g.coverUrl,
      description: g.description,
      sessionLabel: variant.values.join(' / '),
      price: variant.price,
      stock: variant.stock,
      scheduled: true,
      enabled: variant.enabled,
      unit: variant.unit,
      adultCount: variant.adultCount,
      discountCount: variant.discountCount,
      eligibility: variant.eligibility
    }
  }
}
const unpublishing = ref<number>()

async function unpublish(g: api.Goods) {
  if (!g.id || !g.enabled || unpublishing.value !== undefined) return
  const channelId = props.channelId
  unpublishing.value = g.id
  try {
    await ElMessageBox.confirm(
      `确认下架「${g.name}」？下架后小程序将停止展示和接受新购买，已有订单及日期库存保留。`,
      '下架门票',
      { confirmButtonText: '确认下架', cancelButtonText: '取消', type: 'warning' }
    )
    if (props.channelId !== channelId) return
    await api.saveGoods({
      ...JSON.parse(JSON.stringify(g)),
      enabled: false,
      applySchedule: false,
      overwrite: false,
      cutoffMinutes: 120
    })
    ElMessage.success('门票已下架，已有订单仍可正常查询和取票')
    if (props.channelId === channelId) {
      await load()
      emit('updated')
    }
  } catch (e) {
    if (e !== 'cancel' && e !== 'close')
      ElMessage.error(e instanceof Error ? e.message : '下架失败，请刷新后重试')
  } finally {
    unpublishing.value = undefined
  }
}

defineExpose({ leaveEditor: async () => !editing.value || (await editorRef.value?.close()) })
let request = 0
const filtered = computed(() =>
  goods.value.filter(
    (g) =>
      g.name.toLowerCase().includes(search.value.trim().toLowerCase()) &&
      (filter.value === 'all' || g.enabled === (filter.value === 'live'))
  )
)
const minPrice = (g: api.Goods) =>
  (
    (g.variants.some((v) => v.enabled)
      ? Math.min(...g.variants.filter((v) => v.enabled).map((v) => v.price))
      : 0) / 100
  ).toFixed(2)
function resetFilters() {
  search.value = ''
  filter.value = 'all'
}
async function load() {
  const token = ++request
  loading.value = true
  error.value = ''
  try {
    const data = await api.getGoods(props.channelId)
    if (token === request) goods.value = data
  } catch (e) {
    if (token === request) error.value = e instanceof Error ? e.message : '商品加载失败，请重试'
  } finally {
    if (token === request) loading.value = false
  }
}
function open(g?: api.Goods, step = 0) {
  initialStep.value = step
  editorKey.value++
  editing.value = g
    ? JSON.parse(JSON.stringify(g))
    : {
        channelId: props.channelId,
        name: '',
        coverUrl: '',
        description: '',
        dimensions: [
          { name: '演出场次', values: [] },
          { name: '区域位置', values: ['贵宾区', '尊宾区', '至尊区', '豪华区'] },
          { name: '门票类别', values: ['成人票'] }
        ],
        variants: [],
        enabled: false
      }
}
async function onSaved(syncGoodsId?: number) {
  const channel = props.channelId
  editing.value = undefined
  await load()
  if (channel !== props.channelId) return
  if (syncGoodsId && !error.value && !editing.value) {
    const saved = goods.value.find(g => g.id === syncGoodsId)
    if (saved?.differentPrices) syncGoods.value = saved
  }
  emit('updated')
}
watch(
  () => props.channelId,
  () => {
    goods.value = []
    editing.value = undefined
    load()
  },
  { immediate: true }
)
</script>
<style scoped lang="scss">
.goods-manager {
  --brand: var(--el-color-primary);
  --ink: #204336;
  color: var(--ink);
}
.goods-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin: 0 0 12px;
}
.kicker {
  font-size: 10px;
  letter-spacing: 2px;
  color: #89aa9e;
  font-weight: 600;
}
.goods-toolbar h2 {
  font-size: 20px;
  font-weight: 650;
  margin: 4px 0;
}
.goods-toolbar em {
  font-style: normal;
  font-size: 14px;
  color: #8aa69c;
  margin-left: 10px;
}
.goods-toolbar p,
.muted {
  font-size: 13px;
  color: #7a9b8f;
  margin: 0;
}
.goods-filters {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}
.goods-list {
  min-height: 140px;
  display: grid;
  gap: 10px;
}
.goods-card {
  display: flex;
  align-items: center;
  gap: 14px;
  background: white;
  padding: 12px 14px;
  border: 1px solid #e8f4f0;
  border-radius: 8px;
  transition: box-shadow 0.2s;
}
.goods-card:hover {
  box-shadow: 0 8px 28px #256d530a;
}
.goods-cover {
  width: 58px;
  height: 72px;
  border-radius: 10px;
  flex-shrink: 0;
}
.cover-empty {
  display: grid;
  place-items: center;
  background: linear-gradient(135deg, #f3fbf8, #e8f8f2);
  color: #71d4b0;
}
.cover-empty svg {
  width: 32px;
}
.goods-info {
  flex: 1;
  min-width: 0;
}
.goods-title {
  display: flex;
  align-items: center;
  gap: 12px;
}
.goods-title h3 {
  font-size: 15px;
  margin: 0;
  font-weight: 600;
}
.goods-info p {
  color: #84a599;
  font-size: 12px;
  margin: 6px 0 8px;
}
.goods-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 16px;
  font-size: 12px;
  color: #81a698;
}
.goods-meta strong {
  font-size: 18px;
  color: var(--el-color-primary);
  font-weight: 600;
}
.goods-meta small {
  font-size: 12px;
  font-weight: 400;
}
.goods-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.goods-actions .el-button {
  margin: 0;
}
.calendar-picker {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 6px;
  max-height: 300px;
  overflow-y: auto;
}
.calendar-picker .el-button {
  justify-content: flex-start;
  margin: 0;
  padding: 7px 4px;
  height: auto;
  white-space: normal;
  text-align: left;
}
.legacy {
  margin-top: 32px;
  border: 0;
}
.goods-manager :deep(.el-button--primary) {
  --el-color-primary: #17805c;
}
.goods-manager :deep(.el-input__wrapper) {
  border-radius: 8px;
}
@media (max-width: 1000px) {
  .goods-card {
    flex-wrap: wrap;
  }
  .goods-actions {
    width: 100%;
    justify-content: flex-end;
  }
  .goods-meta {
    gap: 12px;
  }
  .goods-toolbar {
    align-items: flex-start;
  }
}
.collection-summary {
  display: flex;
  align-items: center;
  gap: 24px;
  font-size: 12px;
  color: #8caa9f;
  margin: 0 0 12px;
  padding: 8px 12px;
  background: #f7fdfb;
  border: 1px solid #eaf7f2;
  border-radius: 10px;
}
.collection-summary b {
  font-weight: 550;
  color: #4f796a;
  margin-left: 4px;
}
.collection-summary .el-button {
  margin-left: auto;
}
.live-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #62b789;
  margin-right: 7px;
}
.goods-title h3 {
  overflow-wrap: anywhere;
}
.goods-info p {
  line-height: 1.8;
}
.goods-cover {
  object-fit: cover;
}
.goods-card {
  transition:
    border-color 0.15s,
    box-shadow 0.15s;
}
.goods-card:hover {
  border-color: #d6f3e8;
}
@media (max-width: 760px) {
  .collection-summary {
    gap: 14px;
    padding: 12px;
    flex-wrap: wrap;
  }
  .goods-filters {
    flex-wrap: wrap;
  }
  .goods-filters > .el-input {
    max-width: none !important;
  }
  .goods-toolbar {
    gap: 12px;
  }
  .goods-toolbar h2 {
    font-size: 22px;
  }
}
.goods-actions {
  display: grid;
  grid-template-columns: auto auto auto;
  gap: 8px;
  flex-shrink: 0;
}
.goods-actions .el-button {
  min-width: 76px;
  border-radius: 8px;
}
.goods-card {
  border-color: #e8edf2;
  border-radius: 12px;
  box-shadow: 0 2px 8px #263a5003;
}
.goods-toolbar p {
  line-height: 1.8;
}
.goods-info p {
  margin: 10px 0 12px;
}
.goods-meta {
  gap: 16px;
}
.goods-title h3 {
  font-size: 16px;
}
.goods-manager :deep(.el-radio-button__inner) {
  padding: 9px 16px;
}
@media (max-width: 1000px) {
  .goods-actions {
    display: flex;
    flex-wrap: wrap;
  }
}
</style>
