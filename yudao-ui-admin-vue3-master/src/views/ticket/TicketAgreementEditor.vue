<template>
  <div class="agreement-editor">
    <Toolbar :editor="instance" :default-config="toolbar" />
    <Editor
      :model-value="modelValue"
      :default-config="config"
      style="height: 390px; overflow-y: hidden"
      @on-created="created"
      @custom-paste="paste"
      @update:model-value="emit('update:modelValue', $event)"
    />
  </div>
</template>
<script setup lang="ts">
import { onBeforeUnmount, shallowRef } from 'vue'
import { Editor, Toolbar } from '@wangeditor-next/editor-for-vue'
import type { IDomEditor, IEditorConfig } from '@wangeditor-next/editor'
import '@wangeditor-next/editor/dist/css/style.css'
defineProps<{ modelValue: string }>()
const emit = defineEmits<{ (e: 'update:modelValue', value: string): void }>()
const instance = shallowRef<IDomEditor>()
const toolbar = {
  toolbarKeys: [
    'headerSelect',
    '|',
    'bold',
    'italic',
    'underline',
    '|',
    'bulletedList',
    'numberedList',
    'blockquote',
    '|',
    'undo',
    'redo'
  ]
}
const config: Partial<IEditorConfig> = {
  placeholder: '输入协议正文，或粘贴已有文本…',
  autoFocus: false
}
function paste(editor: IDomEditor, event: ClipboardEvent, allow: (value: boolean) => void) {
  const text = event.clipboardData?.getData('text/plain')
  if (text) editor.insertText(text)
  allow(false)
}
function created(editor: IDomEditor) {
  instance.value = editor
}
onBeforeUnmount(() => instance.value?.destroy())
</script>
<style scoped>
.agreement-editor {
  border: 1px solid #dbe6e1;
  border-radius: 9px;
  position: relative;
  z-index: 1;
}
.agreement-editor :deep(.w-e-bar) {
  border-bottom: 1px solid #e6edea;
  border-radius: 9px 9px 0 0;
}
</style>
