<template>
  <el-dialog
    :model-value="true"
    title="同步场次价"
    width="min(890px, 95vw)"
    append-to-body
    :close-on-click-modal="false"
    :close-on-press-escape="!saving"
    :show-close="!saving"
    @close="emit('close')"
  >
    <div class="price-sync">
      <strong>{{ goods.name }}</strong>
      <p>将所选场次改为已保存的票档价。库存、停售时间和已有订单保持不变。</p>
      <div class="scope">
        <span>演出日期</span>
        <el-date-picker
          v-model="dates"
          type="daterange"
          value-format="YYYY-MM-DD"
          format="YYYY-MM-DD"
          range-separator="至"
          :disabled="saving"
          :clearable="false"
          :disabled-date="disabledDate"
        />
        <el-button :loading="loading" :disabled="saving" @click="preview">重新预览</el-button>
      </div>
      <el-alert v-if="error" :title="error" type="error" :closable="false" />
      <template v-if="!error && changes.length">
        <div class="scope">
          <span>保留原价</span>
          <el-select
            v-model="excluded"
            multiple
            filterable
            clearable
            collapse-tags
            collapse-tags-tooltip
            placeholder="选择不改价的日期，如节假日"
            :disabled="saving"
            style="max-width: 350px"
          >
            <el-option v-for="day in days" :key="day" :label="day" :value="day" />
          </el-select>
        </div>
        <p>只列出未停售且价格不同的场次。不同原价分行显示，请勾选需要同步的行。</p>
      </template>
      <el-table
        v-if="!error"
        v-loading="loading"
        :data="groups"
        max-height="350"
        :empty-text="changes.length ? '所选日期均已保留原价' : '这段日期没有需要同步的场次'"
      >
        <el-table-column width="52" align="center">
          <template #header>
            <el-checkbox
              aria-label="全选本次预览"
              :model-value="groups.length > 0 && selected.length === groups.length"
              :indeterminate="selected.length > 0 && selected.length < groups.length"
              :disabled="saving || !groups.length"
              @change="selected = $event ? groups.map((g) => g.key) : []"
            />
          </template>
          <template #default="{ row }">
            <el-checkbox
              :aria-label="row.label"
              :model-value="selected.includes(row.key)"
              :disabled="saving"
              @change="toggle(row.key)"
            />
          </template>
        </el-table-column>
        <el-table-column label="场次与票档" prop="label" min-width="190" />
        <el-table-column label="场次原价" width="116" align="right">
          <template #default="{ row }">¥{{ money(row.oldPrice) }}</template>
        </el-table-column>
        <el-table-column label="同步后" width="116" align="right">
          <template #default="{ row }"
            ><b>¥{{ money(row.targetPrice) }}</b></template
          >
        </el-table-column>
        <el-table-column label="变更日期" min-width="175">
          <template #default="{ row }">
            <el-popover trigger="click" width="320">
              <template #reference>
                <el-button link type="primary">{{ row.slots.length }} 场 · 查看日期</el-button>
              </template>
              <div class="dates">{{ row.slots.map((s) => s.date).join('、') }}</div>
            </el-popover>
          </template>
        </el-table-column>
      </el-table>
    </div>
    <template #footer>
      <el-button :disabled="saving" @click="emit('close')">取消</el-button>
      <el-button
        type="primary"
        :loading="saving"
        :disabled="!chosen.length || loading"
        @click="save"
      >
        同步选中的 {{ chosen.length }} 场
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as api from '@/api/ticket'

const props = defineProps<{ goods: api.Goods }>()
const emit = defineEmits<{ close: []; updated: [] }>()
const today = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(new Date())
const until = new Date(today)
until.setUTCDate(until.getUTCDate() + 29)
const dates = ref([today, until.toISOString().slice(0, 10)])
const selected = ref<string[]>([])
const excluded = ref<string[]>([])
const changes = ref<api.PriceChange[]>([])
const loading = ref(false)
const saving = ref(false)
const error = ref('')
let generation = 0
const money = (price: number) => (price / 100).toFixed(2)
const disabledDate = (date: Date) =>
  new Date(date.getFullYear(), date.getMonth(), date.getDate()) < new Date(today + 'T00:00:00')
const scope = computed(() => ({
  channelId: props.goods.channelId,
  goodsId: props.goods.id!,
  startDate: dates.value[0],
  endDate: dates.value[1]
}))
const days = computed(() => [...new Set(changes.value.map((c) => c.date))].sort())
interface Group {
  key: string
  label: string
  oldPrice: number
  targetPrice: number
  slots: api.PriceChange[]
}
const groups = computed(() => {
  const result = new Map<string, Group>()
  const omitted = new Set(excluded.value)
  const variants = new Map(props.goods.variants.map((v) => [String(v.id), v.values.join(' · ')]))
  for (const c of changes.value) {
    if (omitted.has(c.date)) continue
    const key = [c.productId, c.time, c.oldPrice, c.targetPrice].join('/')
    if (!result.has(key)) {
      result.set(key, {
        key,
        label: variants.get(String(c.productId)) || c.time,
        oldPrice: c.oldPrice,
        targetPrice: c.targetPrice,
        slots: []
      })
    }
    result.get(key)!.slots.push(c)
  }
  return [...result.values()]
})
const chosen = computed(() =>
  groups.value.filter((g) => selected.value.includes(g.key)).flatMap((g) => g.slots)
)
function toggle(key: string) {
  selected.value = selected.value.includes(key)
    ? selected.value.filter((k) => k !== key)
    : [...selected.value, key]
}
async function preview() {
  const token = ++generation
  selected.value = []
  excluded.value = []
  changes.value = []
  error.value = ''
  loading.value = true
  try {
    const { startDate, endDate } = scope.value
    if (!startDate || !endDate || Date.parse(endDate) - Date.parse(startDate) > 92 * 86400000)
      throw new Error('每次最多选择连续 93 天，请缩短日期范围。')
    const rows = await api.previewPrices(scope.value)
    if (token === generation) changes.value = rows
  } catch (e) {
    if (token === generation) error.value = e instanceof Error ? e.message : '预览失败，请重试。'
  } finally {
    if (token === generation) loading.value = false
  }
}
async function save() {
  if (!chosen.value.length || saving.value || loading.value) return
  saving.value = true
  const token = generation
  const data = { ...scope.value, changes: chosen.value }
  try {
    await ElMessageBox.confirm(
      '确认将「' +
        props.goods.name +
        '」选中的 ' +
        data.changes.length +
        ' 场调整为票档价？未选中的行和保留原价的日期不变。',
      '确认同步场次价',
      { confirmButtonText: '确认同步', cancelButtonText: '返回检查', type: 'warning' }
    )
    if (token !== generation) return
    const count = await api.syncPrices(data)
    if (token !== generation) return
    ElMessage.success('已同步 ' + count + ' 场价格，库存和已有订单未修改')
    emit('updated')
    emit('close')
  } catch (e) {
    if (token !== generation || e === 'cancel' || e === 'close') return
    changes.value = []
    selected.value = []
    error.value = e instanceof Error ? e.message : '请重新预览，核对当前场次价格。'
  } finally {
    saving.value = false
  }
}
watch(scope, preview, { immediate: true })
watch(
  excluded,
  () => {
    selected.value = []
  },
  { deep: true }
)
onBeforeUnmount(() => {
  generation++
})
</script>

<style scoped>
.price-sync {
  color: var(--el-text-color-primary);
}
.price-sync p {
  margin: 6px 0 16px;
  line-height: 1.6;
  color: var(--el-text-color-regular);
}
.scope {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
}
.scope :deep(.el-range-editor) {
  flex: 0 1 350px;
}
.price-sync b {
  color: #177657;
  font-variant-numeric: tabular-nums;
}
.dates {
  max-height: 200px;
  overflow-y: auto;
  line-height: 1.8;
}
</style>
