<template>
  <div class="visitor-info">
    <template v-if="full">
      <span>{{ full.name }}</span>
      <small v-if="!hideMobile">{{ full.mobile }}</small>
      <small>{{ full.idCard }}</small>
    </template>
    <span v-else-if="loading">正在读取游客信息…</span>
    <template v-else-if="failed"
      ><span>游客信息读取失败</span
      ><el-button link type="primary" @click="load">重试</el-button></template
    >
    <template v-else
      ><span>{{ name || '未登记游客信息' }}</span
      ><small v-if="mobile && !hideMobile">{{ mobile }}</small
      ><small v-if="idCard">{{ idCard }}</small></template
    >
  </div>
</template>
<script setup lang="ts">
import { ref, watch } from 'vue'
import { checkPermi } from '@/utils/permission'
import { revealOrderVisitor } from '@/api/ticket'
const props = defineProps<{
  orderId: string
  name?: string
  mobile?: string
  idCard?: string
  hideMobile?: boolean
  purpose?: string
}>()
const emit = defineEmits<{ loaded: [guest: { name: string; mobile: string; idCard: string }] }>()
const loading = ref(false),
  failed = ref(false)
const full = ref<{ name: string; mobile: string; idCard: string }>()
let request = 0
async function load() {
  const key = ++request
  full.value = undefined
  failed.value = false
  loading.value = false
  if (!props.name || !checkPermi(['ticket:order:visitor'])) return
  loading.value = true
  try {
    const result = await revealOrderVisitor({
      id: props.orderId,
      purpose: props.purpose || '后台订单管理展示游客信息'
    })
    if (key === request) {
      full.value = result
      emit('loaded', result)
    }
  } catch {
    if (key === request) failed.value = true
  } finally {
    if (key === request) loading.value = false
  }
}
watch(() => [props.orderId, props.name], load, { immediate: true })
</script>
<style scoped>
.visitor-info {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  line-height: 1.6;
}
.visitor-info small {
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}
</style>
