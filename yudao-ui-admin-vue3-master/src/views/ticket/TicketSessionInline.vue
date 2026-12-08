<template>
  <section class="session-inline">
    <div class="session-heading"
      ><strong>添加演出时间</strong><span>默认沿用当天票价，库存单独填写</span
      ><el-button link :disabled="saving" @click="emit('close')">取消添加</el-button></div
    >
    <el-form label-position="top" @submit.prevent>
      <div class="session-fields">
        <el-form-item label="演出日期"
          ><el-date-picker
            v-model="date"
            value-format="YYYY-MM-DD"
            :clearable="false"
            :editable="false"
            :disabled="saving"
        /></el-form-item>
        <el-form-item label="新增时间"
          ><el-time-picker
            v-model="time"
            format="HH:mm"
            value-format="HH:mm"
            placeholder="选择时间"
            :disabled="saving"
        /></el-form-item>
        <el-form-item label="提前停售（分钟）"
          ><el-input-number
            v-model="cutoff"
            :min="0"
            :max="43200"
            :precision="0"
            :disabled="saving"
        /></el-form-item>
      </div>
      <el-alert v-if="error" :title="error" type="error" :closable="false" class="session-error" />
      <div class="session-stock-batch"
        ><span>统一库存</span
        ><el-input-number
          v-model="uniformStock"
          :min="1"
          :max="10000000"
          :precision="0"
          :controls="false"
          placeholder="每票档张数"
          :disabled="saving || loading"
        /><span>张 / 票档</span
        ><el-button
          :disabled="saving || loading || !rows.length || uniformStock == null"
          @click="applyUniformStock"
          >应用到本场全部票档</el-button
        ></div
      >
      <el-table v-loading="loading" :data="rows" class="session-prices">
        <el-table-column prop="label" label="票档" min-width="145" />
        <el-table-column label="售价（元）" min-width="235"
          ><template #default="{ row }">
            <el-select
              v-if="row.source === 'mixed'"
              v-model="row.reference"
              placeholder="选择参考场次"
              :disabled="saving"
              @change="copyPrice(row)"
            >
              <el-option
                v-for="option in row.options"
                :key="option.time"
                :value="option.time"
                :label="`${option.time} 场 · ¥${(option.price / 100).toFixed(2)}`"
              />
            </el-select>
            <el-input-number
              v-model="row.yuan"
              :min="0.01"
              :max="1000000"
              :precision="2"
              :disabled="saving"
              :controls="false"
              placeholder="填写售价"
            />
            <small>{{
              row.source === 'day'
                ? '已沿用当天同票档价格'
                : row.source === 'preset'
                  ? '当天无排期，使用票档预设价格'
                  : '可复制参考场次，也可直接填写价格'
            }}</small>
          </template></el-table-column
        >
        <el-table-column label="本场库存" min-width="150"
          ><template #default="{ row }">
            <el-input-number
              v-model="row.stock"
              :min="1"
              :max="10000000"
              :precision="0"
              :disabled="saving"
              :controls="false"
              placeholder="单独填写"
            /> </template
        ></el-table-column>
      </el-table>
      <p class="session-note">仅新增所选日期的这一场，各票档库存独立。已有场次和订单保持原样。</p>
    </el-form>
  </section>
</template>
<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import * as api from '@/api/ticket'
const props = defineProps<{ goods: api.Goods; initialTime?: string; initialDate?: string }>()
const emit = defineEmits<{ close: []; saved: []; busy: [boolean] }>()
type Row = api.SessionPriceDefault & { yuan?: number; stock?: number; reference?: string }
const date = ref(
  props.initialDate ||
    new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(new Date())
)
const time = ref(props.initialTime || ''),
  cutoff = ref(0),
  rows = ref<Row[]>([])
const uniformStock = ref<number>()
function applyUniformStock() {
  const value = uniformStock.value
  if (value == null || !Number.isInteger(value) || value < 1 || value > 10000000) {
    ElMessage.warning('请输入1至10000000之间的整数库存')
    return
  }
  for (const row of rows.value) row.stock = value
  ElMessage.success(`已填写本场 ${rows.value.length} 个票档库存，保存后生效`)
}
const loading = ref(false),
  saving = ref(false),
  error = ref(''),
  loadError = ref(false)
let request = 0
onBeforeUnmount(() => {
  request++
  emit('busy', false)
})
watch([loading, saving], () => emit('busy', loading.value || saving.value), { immediate: true })
defineExpose({ save })
watch(
  date,
  async (day) => {
    const token = ++request
    rows.value = []
    error.value = ''
    loadError.value = false
    if (!day || !props.goods.id) return
    loading.value = true
    try {
      const data = await api.getSessionPrices(props.goods.channelId, props.goods.id, day)
      if (token === request)
        rows.value = data.map((row) => ({
          ...row,
          yuan: row.price === null ? undefined : row.price / 100
        }))
    } catch (e) {
      if (token === request) {
        error.value = e instanceof Error ? e.message : '价格加载失败，请重新选择日期'
        loadError.value = true
      }
    } finally {
      if (token === request) loading.value = false
    }
  },
  { immediate: true }
)
function copyPrice(row: Row) {
  const option = row.options.find((option) => option.time === row.reference)
  if (option) row.yuan = option.price / 100
}
async function save() {
  if (saving.value || loading.value || loadError.value) return
  error.value = ''
  if (!date.value || !time.value) {
    error.value = '请选择演出日期和新增时间'
    return
  }
  if (
    !rows.value.length ||
    rows.value.some((r) => !r.yuan || r.yuan <= 0 || !r.stock || r.stock <= 0)
  ) {
    error.value = '请为每个票档确认售价，并填写本场独立库存'
    return
  }
  saving.value = true
  try {
    const result = await api.addGoodsSession({
      channelId: props.goods.channelId,
      goodsId: props.goods.id!,
      date: date.value,
      time: time.value,
      cutoffMinutes: cutoff.value,
      basic: {
        name: props.goods.name.trim(),
        coverUrl: props.goods.coverUrl,
        description: props.goods.description.trim(),
        mapUrl: props.goods.mapUrl || '',
        seatMapUrl: props.goods.seatMapUrl || '',
        salesText: props.goods.salesText?.trim() || ''
      },
      prices: rows.value.map((r) => ({
        templateProductId: r.templateProductId,
        price: Math.round(r.yuan! * 100),
        stock: r.stock!
      }))
    })
    ElMessage.success(`已新增 ${time.value} 场，共 ${result.created} 个票档`)
    emit('saved')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '新增失败，请重试'
  } finally {
    saving.value = false
  }
}
</script>
<style scoped>
.session-heading {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin-bottom: 18px;
}
.session-inline {
  min-width: 0;
  padding: 14px;
  border: 1px solid #dce9e1;
  border-radius: 8px;
  background: white;
}
.session-heading .el-button {
  margin-left: auto;
}
.session-heading strong {
  color: #244d40;
  font-size: 17px;
}
.session-heading span,
.session-note,
small {
  color: #84928b;
  font-size: 12px;
}
.session-fields {
  display: grid;
  grid-template-columns: 1.2fr 1fr 1fr;
  gap: 14px;
}
.session-fields :deep(.el-date-editor),
.session-fields :deep(.el-input-number) {
  width: 100%;
}
.session-error {
  margin-bottom: 12px;
}
.session-prices :deep(.el-input-number),
.session-prices :deep(.el-select) {
  width: 100%;
}
.session-prices :deep(.el-select) {
  margin-bottom: 8px;
}
small {
  display: block;
  margin-top: 5px;
  line-height: 1.5;
}
.session-note {
  margin: 14px 0 0;
  line-height: 1.6;
}
@media (max-width: 600px) {
  .session-fields {
    grid-template-columns: 1fr;
    gap: 0;
  }
  .session-heading {
    flex-direction: column;
    gap: 4px;
  }
}
.session-stock-batch {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin: 8px 0 12px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.session-stock-batch :deep(.el-input-number) {
  width: 140px;
}
</style>
