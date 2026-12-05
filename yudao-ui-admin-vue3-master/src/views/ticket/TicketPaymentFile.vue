<template>
  <div class="payment-file">
    <div class="file-state"
      ><el-tag v-if="modelValue" type="warning" size="small">待保存</el-tag
      ><el-tag v-else-if="configured" type="success" size="small">已保存</el-tag
      ><el-tag v-else type="info" size="small">未选择</el-tag
      ><span>{{ fileName || expectedName }}</span></div
    >
    <label class="file-button"
      ><input
        type="file"
        accept=".pem"
        :aria-label="label"
        :disabled="disabled"
        @change="readFile"
      />{{ modelValue || configured ? '更换文件' : '选择文件' }}</label
    >
  </div>
</template>
<script setup lang="ts">
import { ref, watch, onBeforeUnmount } from 'vue'
import { ElMessage } from 'element-plus'
const props = defineProps<{
  modelValue: string
  configured: boolean
  label: string
  expectedName: string
  marker: string
  disabled: boolean
}>()
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()
const fileName = ref('')
let generation = 0
onBeforeUnmount(() => generation++)
watch(
  () => props.modelValue,
  (value) => {
    if (!value) {
      fileName.value = ''
      generation++
    }
  }
)
async function readFile(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || props.disabled) return
  const current = ++generation
  try {
    if (!file.name.toLowerCase().endsWith('.pem') || file.size > 32768)
      throw new Error('请选择32KB以内的PEM文件')
    const value = (await file.text()).replace(/^\uFEFF/, '').trim()
    if (!value.includes(props.marker))
      throw new Error(`文件类型不匹配，请选择 ${props.expectedName}`)
    if (current !== generation || props.disabled) return
    fileName.value = file.name
    emit('update:modelValue', value)
  } catch (error) {
    ElMessage.warning(error instanceof Error ? error.message : '文件读取失败，请重新选择')
  }
}
</script>
<style scoped>
.payment-file {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  min-height: 42px;
  padding: 8px 12px;
  border: 1px solid #dce9e3;
  border-radius: 8px;
  box-sizing: border-box;
  background: #fbfdfc;
}
.file-state {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.file-state > span {
  font-size: 12px;
  color: #71847b;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.file-button {
  position: relative;
  flex-shrink: 0;
  font-size: 12px;
  color: #17805c;
  cursor: pointer;
}
.file-button input {
  position: absolute;
  inset: 0;
  opacity: 0;
  width: 100%;
  cursor: pointer;
}
</style>
