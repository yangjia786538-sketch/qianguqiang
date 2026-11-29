<template>
  <el-dialog
    v-model="visible"
    :title="product.name + ' · 价格日历'"
    width="1060px"
    destroy-on-close
    :close-on-click-modal="false"
    :before-close="close"
  >
    <div class="sale-steps"
      ><span>① 填写票档资料</span><b>② 设置日期和价格</b><span>③ 预览上架</span></div
    >
    <div class="calendar-toolbar">
      <div
        ><h3>哪些日期、哪些场次可以卖？</h3
        ><p>批量设置一段日期；点日历里的场次，可以单独改价或停售。</p></div
      >
      <el-button
        v-hasPermi="['ticket:config:update']"
        type="primary"
        :disabled="busy || loading || !!error"
        @click="openBatch()"
        >批量设置</el-button
      >
    </div>
    <div class="calendar-controls"
      ><el-date-picker
        v-model="month"
        type="month"
        value-format="YYYY-MM"
        :clearable="false"
        :editable="false"
      /><el-button :loading="loading" :disabled="busy" @click="load">刷新日历</el-button
      ><el-tag :type="product.enabled ? 'success' : 'info'">{{
        product.enabled ? '票档已上架' : '票档未上架'
      }}</el-tag></div
    >
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <div v-else v-loading="loading" class="calendar-grid">
      <div
        v-for="day in ['一', '二', '三', '四', '五', '六', '日']"
        :key="day"
        class="week-label"
        >{{ day }}</div
      >
      <div
        v-for="(day, index) in days"
        :key="day || 'blank' + index"
        class="calendar-cell"
        :class="{ blank: !day, past: day && day < today }"
      >
        <template v-if="day"
          ><div class="day-heading"
            ><strong>{{ Number(day.slice(-2)) }}</strong
            ><span v-if="day === today">今天</span
            ><el-button v-if="day >= today" link :disabled="busy || loading" @click="openBatch(day)"
              >设置</el-button
            ></div
          >
          <button
            v-for="slot in rows.filter((s) => s.performanceDate === day)"
            :key="slot.id"
            class="slot"
            :class="{ stopped: !slot.enabled || slot.saleEndAt <= currentTime }"
            :disabled="busy || loading"
            @click="editSlot(slot)"
            ><span
              >{{ slot.sessionTime }} <b>¥{{ money(slot.price) }}</b></span
            ><small>{{
              !slot.enabled
                ? '已停售'
                : slot.saleEndAt <= currentTime
                  ? '已过停售时间'
                  : '剩余 ' + slot.available + ' ' + (product.unit || '张')
            }}</small></button
          >
          <small v-if="!rows.some((s) => s.performanceDate === day)" class="not-set">未设置</small>
        </template>
      </div>
    </div>
    <div class="calendar-help"
      >库存按每个票档、每个日期和场次独立计算，单位为“{{
        product.unit || '张'
      }}”。套餐每售出一套扣减一套库存。</div
    >
    <template #footer
      ><el-button :disabled="busy" @click="visible = false">完成，返回列表</el-button
      ><el-button
        v-hasPermi="['ticket:config:update']"
        type="primary"
        :disabled="
          busy ||
          loading ||
          !!error ||
          !rows.some((s) => s.enabled && s.available > 0 && s.saleEndAt > currentTime)
        "
        @click="preview = true"
        >预览并{{ product.enabled ? '确认' : '上架' }}</el-button
      ></template
    >
  </el-dialog>

  <el-dialog
    v-model="editor"
    :title="editingSlot ? '修改这一场' : '批量设置售卖日期'"
    width="560px"
    append-to-body
    :close-on-click-modal="false"
    :before-close="closeEditor"
  >
    <el-alert v-if="saveError" :title="saveError" type="error" :closable="false" />
    <el-form label-position="top" class="schedule-form" @submit.prevent>
      <el-form-item label="售卖日期"
        ><el-date-picker
          v-if="!editingSlot"
          v-model="dates"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          :disabled="busy"
          :disabled-date="disabledDate"
        /><strong v-else
          >{{ editingSlot.performanceDate }} · {{ editingSlot.sessionTime }} 场</strong
        ></el-form-item
      >
      <el-form-item v-if="!editingSlot" label="每天有哪些场次？"
        ><div class="time-input"
          ><el-time-picker
            v-model="newTime"
            format="HH:mm"
            value-format="HH:mm"
            placeholder="选择演出时间"
            :disabled="busy"
          /><el-button :disabled="!newTime || busy" @click="addTime">添加场次</el-button></div
        ><div class="time-tags"
          ><el-tag
            v-for="time in times"
            :key="time"
            closable
            :disable-transitions="true"
            @close="times = times.filter((t) => t !== time)"
            >{{ time }}</el-tag
          ><small v-if="!times.length">请先选择时间，再点“添加场次”。</small></div
        ></el-form-item
      >
      <el-form-item :label="'每' + (product.unit || '张') + '售价（元）'"
        ><el-input-number
          v-model="price"
          :precision="2"
          :min="0.01"
          :max="1000000"
          :disabled="busy"
      /></el-form-item>
      <el-form-item :label="'每场总共可售多少' + (product.unit || '张') + '？'"
        ><el-input-number
          v-model="stock"
          :min="editingSlot ? editingSlot.held + editingSlot.sold : 0"
          :max="10000000"
          :precision="0"
          :disabled="busy"
        /><small v-if="editingSlot"
          >已售 {{ editingSlot.sold }}，付款中暂占
          {{ editingSlot.held }}；总库存包含这两部分。</small
        ></el-form-item
      >
      <el-collapse
        ><el-collapse-item title="更多设置：周几售卖、提前停售、覆盖已有价格" name="more">
          <el-form-item v-if="!editingSlot" label="每周哪些天售卖？"
            ><el-radio-group v-model="dayPreset" :disabled="busy" @change="applyDays"
              ><el-radio-button value="all">每天</el-radio-button
              ><el-radio-button value="work">周一至周五</el-radio-button
              ><el-radio-button value="weekend">周六、周日</el-radio-button
              ><el-radio-button value="custom">自选</el-radio-button></el-radio-group
            ><el-checkbox-group v-if="dayPreset === 'custom'" v-model="weekdays"
              ><el-checkbox
                v-for="(label, i) in ['一', '二', '三', '四', '五', '六', '日']"
                :key="i"
                :value="i + 1"
                >周{{ label }}</el-checkbox
              ></el-checkbox-group
            ></el-form-item
          >
          <el-form-item label="开演前多少分钟停止售卖？"
            ><el-input-number
              v-model="cutoff"
              :min="0"
              :max="43200"
              :precision="0"
              :disabled="busy"
          /></el-form-item>
          <el-form-item label="是否开放这些场次？"
            ><el-switch
              v-model="enabled"
              active-text="开放售卖"
              inactive-text="停售"
              :disabled="busy"
          /></el-form-item>
          <el-checkbox v-if="!editingSlot" v-model="overwrite" :disabled="busy"
            >同时修改已有场次的价格和总库存</el-checkbox
          >
        </el-collapse-item></el-collapse
      >
      <el-alert
        v-if="overwrite && !editingSlot"
        title="已存在的同日期、同场次也会修改；库存不能低于已售与暂占之和。历史订单价格保持不变。"
        type="warning"
        :closable="false"
      />
      <p class="calendar-help"
        >每次最多设置连续93天。勾选开放售卖时，已经超过停售时间的场次会跳过。</p
      >
    </el-form>
    <template #footer
      ><el-button :disabled="busy" @click="editor = false">取消</el-button
      ><el-button type="primary" :loading="busy" @click="save">{{
        editingSlot ? '保存这一场' : '确认生成排期'
      }}</el-button></template
    >
  </el-dialog>

  <el-dialog
    v-model="preview"
    title="游客看到的票档"
    width="500px"
    append-to-body
    :close-on-click-modal="false"
  >
    <div class="ticket-preview"
      ><el-image v-if="product.coverUrl" :src="product.coverUrl" fit="cover" /><h2>{{
        product.name
      }}</h2
      ><p>{{ product.description }}</p
      ><p v-if="product.unit === '套'"
        >每套包含：{{ product.adultCount }}位成人、{{ product.discountCount }}位优待游客</p
      ><p v-if="product.eligibility">优待条件：{{ product.eligibility }}</p
      ><p v-if="product.experience">包含体验：{{ product.experience }}</p
      ><strong
        >可选场次：{{
          [
            ...new Set(
              rows
                .filter((s) => s.enabled && s.available > 0 && s.saleEndAt > currentTime)
                .map((s) => s.sessionTime)
            )
          ].join('、')
        }}</strong
      ><p>游客选择日期、场次后，按你设置的对应价格购买。</p
      ><el-alert v-if="saveError" :title="saveError" type="error" :closable="false"
    /></div>
    <template #footer
      ><el-button :disabled="busy" @click="preview = false">返回检查</el-button
      ><el-button type="primary" :loading="busy" @click="publish">{{
        product.enabled ? '确认完成' : '确认上架'
      }}</el-button></template
    >
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import * as api from '@/api/ticket'

const props = defineProps<{ product: api.Product; fixedTime?: string }>()
const emit = defineEmits<{ updated: []; close: [] }>()
const today = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit'
}).format(new Date())
const currentTime = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hour12: false
})
  .format(new Date())
  .replace(' ', 'T')
const month = ref(today.slice(0, 7))
const visible = ref(true),
  editor = ref(false),
  preview = ref(false),
  loading = ref(false),
  busy = ref(false)
const error = ref(''),
  saveError = ref(''),
  rows = ref<api.Schedule[]>([])
const editingSlot = ref<api.Schedule>()
const dates = ref<string[]>([]),
  times = ref<string[]>([]),
  newTime = ref<string>()
const price = ref<number>(),
  stock = ref<number>(),
  cutoff = ref(30),
  enabled = ref(true),
  overwrite = ref(false)
const weekdays = ref([1, 2, 3, 4, 5, 6, 7]),
  dayPreset = ref('all')
let request = 0
const money = (fen: number) => (fen / 100).toFixed(2)
const days = computed(() => {
  const [year, m] = month.value.split('-').map(Number)
  const first = new Date(year, m - 1, 1)
  return [
    ...Array((first.getDay() + 6) % 7).fill(''),
    ...Array.from(
      { length: new Date(year, m, 0).getDate() },
      (_, i) => `${month.value}-${String(i + 1).padStart(2, '0')}`
    )
  ] as string[]
})
function disabledDate(date: Date) {
  return (
    date.getTime() < new Date(today + 'T00:00:00').getTime() ||
    date.getTime() >
      new Date(
        Number(today.slice(0, 4)) + 1,
        Number(today.slice(5, 7)) - 1,
        Number(today.slice(8))
      ).getTime()
  )
}
async function load() {
  const key = ++request
  loading.value = true
  error.value = ''
  rows.value = []
  try {
    const result = await api.getSchedules(props.product.channelId, props.product.id!, month.value)
    if (key === request) rows.value = result
  } catch {
    if (key === request) error.value = '日历暂时没有加载成功，请点刷新重试。'
  } finally {
    if (key === request) loading.value = false
  }
}
function openBatch(day?: string) {
  editingSlot.value = undefined
  dates.value = [day || today, day || today]
  times.value = props.fixedTime ? [props.fixedTime] : []
  newTime.value = undefined
  price.value = undefined
  stock.value = undefined
  cutoff.value = 30
  enabled.value = true
  overwrite.value = false
  dayPreset.value = 'all'
  applyDays()
  saveError.value = ''
  editor.value = true
}
function applyDays() {
  weekdays.value =
    dayPreset.value === 'work'
      ? [1, 2, 3, 4, 5]
      : dayPreset.value === 'weekend'
        ? [6, 7]
        : [1, 2, 3, 4, 5, 6, 7]
}
function addTime() {
  if (props.fixedTime && newTime.value !== props.fixedTime) {
    ElMessage.warning('此规格的场次固定为 ' + props.fixedTime)
    return
  }
  if (newTime.value && !times.value.includes(newTime.value) && times.value.length < 8)
    times.value = [...times.value, newTime.value].sort()
  newTime.value = undefined
}
function editSlot(slot: api.Schedule) {
  if (slot.performanceDate < today) {
    ElMessage.info('过去的场次仅供查看。')
    return
  }
  openBatch(slot.performanceDate)
  editingSlot.value = slot
  times.value = [slot.sessionTime]
  price.value = slot.price / 100
  stock.value = slot.stock
  cutoff.value = Math.round(
    (new Date(slot.performanceDate + 'T' + slot.sessionTime).getTime() -
      new Date(slot.saleEndAt).getTime()) /
      60000
  )
  enabled.value = slot.enabled
  overwrite.value = true
}
async function save() {
  if (busy.value) return
  saveError.value = ''
  if (
    dates.value?.length !== 2 ||
    dates.value[1] < dates.value[0] ||
    (new Date(dates.value[1]).getTime() - new Date(dates.value[0]).getTime()) / 86400000 > 92
  ) {
    saveError.value = '请选择开始与结束日期，每次最多连续93天。'
    return
  }
  if (!times.value.length || !weekdays.value.length) {
    saveError.value = '请添加至少一个场次，并选择售卖星期。'
    return
  }
  if (
    !Number.isFinite(price.value) ||
    price.value! < 0.01 ||
    !Number.isInteger(stock.value) ||
    stock.value! < 0
  ) {
    saveError.value = '请填写售价和总库存。'
    return
  }
  busy.value = true
  try {
    const result = await api.saveSchedules({
      channelId: props.product.channelId,
      productId: props.product.id!,
      startDate: dates.value[0],
      endDate: dates.value[1],
      times: times.value,
      weekdays: weekdays.value,
      price: Math.round(price.value! * 100),
      stock: stock.value!,
      cutoffMinutes: cutoff.value,
      enabled: enabled.value,
      overwrite: overwrite.value
    })
    editor.value = false
    const nextMonth = dates.value[0].slice(0, 7)
    if (month.value === nextMonth) await load()
    else month.value = nextMonth
    emit('updated')
    ElMessage.success(
      `已新增 ${result.created} 场，修改 ${result.updated} 场，跳过 ${result.skipped} 场`
    )
  } catch (e) {
    saveError.value = e instanceof Error ? e.message : '保存未完成，请检查连接后重试。'
  } finally {
    busy.value = false
  }
}
async function publish() {
  if (busy.value) return
  if (props.product.enabled) {
    preview.value = false
    return
  }
  busy.value = true
  saveError.value = ''
  try {
    await api.saveProduct({ ...props.product, enabled: true })
    emit('updated')
    preview.value = false
    ElMessage.success('票档已上架，游客可以按日历选择购买。')
  } catch (e) {
    saveError.value = e instanceof Error ? e.message : '上架未完成，请重试。'
  } finally {
    busy.value = false
  }
}
function close(done: () => void) {
  if (!busy.value) {
    ++request
    done()
    emit('close')
  }
}
function closeEditor(done: () => void) {
  if (!busy.value) done()
}
watch(month, load)
watch(visible, (value) => {
  if (!value) {
    ++request
    emit('close')
  }
})
onMounted(load)
</script>

<style scoped>
.sale-steps {
  display: flex;
  gap: 24px;
  padding: 14px 18px;
  background: #f4fcf9;
  border-radius: 10px;
  color: #89a99d;
  font-size: 13px;
}
.sale-steps b {
  color: #4dca9c;
}
.calendar-toolbar,
.calendar-controls {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin: 20px 0;
}
.calendar-toolbar h3 {
  margin: 0 0 8px;
  font-size: 18px;
  color: #255242;
}
.calendar-toolbar p,
.calendar-help {
  font-size: 12px;
  color: #7ea395;
  line-height: 1.8;
  margin: 8px 0;
}
.calendar-controls {
  justify-content: flex-start;
}
.calendar-grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  border-top: 1px solid #e8f5f0;
  border-left: 1px solid #e8f5f0;
}
.week-label {
  text-align: center;
  padding: 12px;
  background: #fafdfc;
}
.calendar-cell,
.week-label {
  border-bottom: 1px solid #e8f5f0;
  border-right: 1px solid #e8f5f0;
}
.calendar-cell {
  min-height: 100px;
  padding: 8px;
  min-width: 0;
}
.blank {
  background: #fafcfb;
}
.past {
  background: #f8fbfa;
}
.day-heading {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-bottom: 8px;
}
.day-heading strong {
  font-size: 14px;
}
.day-heading > span {
  font-size: 10px;
  color: #4dca9c;
}
.day-heading .el-button {
  margin-left: auto;
  font-size: 11px;
}
.slot {
  display: block;
  width: 100%;
  text-align: left;
  border: 1px solid #e3f7f0;
  background: #f4fcf9;
  border-radius: 6px;
  padding: 6px;
  color: #34916f;
  cursor: pointer;
  margin: 5px 0;
}
.slot > span {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  justify-content: space-between;
  font-size: 12px;
}
.slot small {
  display: block;
  margin-top: 4px;
  font-size: 10px;
  color: #78b29d;
}
.stopped {
  background: #f5f8f7;
  border-color: #e8f0ed;
  color: #9ab1a9;
}
.not-set {
  font-size: 11px;
  color: #acc2ba;
}
.schedule-form {
  margin-top: 16px;
}
.schedule-form :deep(.el-form-item__content) {
  gap: 8px;
}
.schedule-form small {
  display: block;
  width: 100%;
  color: #85a599;
  font-size: 12px;
}
.time-input,
.time-tags {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  width: 100%;
}
.ticket-preview > .el-image {
  width: 100%;
  height: 170px;
  border-radius: 12px;
}
.ticket-preview p {
  white-space: pre-wrap;
  line-height: 1.8;
  color: #648b7d;
}
.ticket-preview h2 {
  font-size: 22px;
  color: #255242;
}
@media (max-width: 700px) {
  .sale-steps {
    gap: 10px;
    font-size: 11px;
  }
  .calendar-cell {
    padding: 3px;
  }
  .slot {
    padding: 4px;
  }
  .slot > span {
    font-size: 10px;
  }
  .calendar-toolbar {
    align-items: flex-start;
  }
  .calendar-controls {
    flex-wrap: wrap;
  }
}
</style>
