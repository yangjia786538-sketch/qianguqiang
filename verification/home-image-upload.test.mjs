import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import vm from 'node:vm'
import test from 'node:test'
const require = createRequire(new URL('../yudao-ui-admin-vue3-master/package.json', import.meta.url))
const ts = require('typescript'), vue = require('vue')
const source = readFileSync(new URL('../yudao-ui-admin-vue3-master/src/components/UploadFile/src/UploadImg.vue', import.meta.url), 'utf8')
const script = source.match(/<script lang="ts" setup>([\s\S]*?)<\/script>/)[1]
function setup({ width = 750, height = 1624, fail = false, constrained = true } = {}) {
  const warnings = [], revoked = [], created = [], events = []
  class Image {
    naturalWidth = width
    naturalHeight = height
    set src(value) { queueMicrotask(() => fail ? this.onerror() : this.onload()) }
  }
  const context = vm.createContext({
    exports: {}, Image, computed: vue.computed, ref: vue.ref,
    URL: { createObjectURL: file => { created.push(file); return 'blob:test' }, revokeObjectURL: url => revoked.push(url) },
    defineOptions: () => {}, defineProps: () => ({ fileType: ['image/jpeg', 'image/png'], fileSize: 2, imageWidth: constrained ? 750 : 0, imageHeight: constrained ? 1624 : 0 }),
    defineEmits: () => (...args) => events.push(args),
    useI18n: () => ({ t: key => key }), useMessage: () => ({ notifyWarning: text => warnings.push(text) }),
    require: name => name === '@/utils' ? { generateUUID: () => 'test' } : name.includes('ImageViewer') ? {} : { useUpload: () => ({}) }
  })
  vm.runInContext(ts.transpileModule(script + '\nglobalThis.before=beforeUpload;', { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText, context)
  return { before: context.before, warnings, revoked, created, events }
}
const file = (size = 1024, type = 'image/jpeg') => ({ size, type })
test('a matching poster exactly at the 2MB limit is accepted and its object URL is released', async () => {
  const h = setup(); assert.equal(await h.before(file(2 * 1024 * 1024)), true); assert.deepEqual(h.revoked, ['blob:test']); assert.equal(h.warnings.length, 0)
})
test('a wrong-size poster is rejected before upload with required and actual pixel sizes', async () => {
  const h = setup({ height: 1334 }); assert.equal(await h.before(file()), false); assert.match(h.warnings[0], /750 × 1624/); assert.match(h.warnings[0], /750 × 1334/); assert.equal(h.events.length, 0); assert.deepEqual(h.revoked, ['blob:test'])
})
test('unsupported formats and files over 2MB are rejected without decoding', async () => {
  const h = setup(); assert.equal(await h.before(file(1024, 'image/gif')), false); assert.equal(await h.before(file(2 * 1024 * 1024 + 1, 'image/png')), false); assert.equal(h.created.length, 0)
})
test('an unreadable image is rejected and still releases its object URL', async () => {
  const h = setup({ fail: true }); assert.equal(await h.before(file()), false); assert.match(h.warnings[0], /无法读取/); assert.deepEqual(h.revoked, ['blob:test'])
})
test('other upload fields retain unrestricted image dimensions when no constraint is supplied', async () => {
  const h = setup({ constrained: false, width: 100, height: 100 }); assert.equal(await h.before(file()), true); assert.equal(h.created.length, 0)
})
test('replacing a home poster resets alignment to center while loading old settings preserves them', () => {
  const source = readFileSync(new URL('../yudao-ui-admin-vue3-master/src/views/ticket/TicketHomeSettings.vue', import.meta.url), 'utf8')
  const script = source.match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1]
  const context = vm.createContext({ exports: {}, defineProps: () => ({ channelId: 1 }), require: name => name === 'vue' ? { ...vue, onMounted: () => {} } : {} })
  vm.runInContext(ts.transpileModule(script + '\nglobalThis.state={accept,setBanner,form,dirty};', { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText, context)
  const h = context.state
  h.accept({ draft: { bannerUrl: 'old.jpg', imagePosition: 80 }, published: {}, revision: 1, publishedVersion: 1, hasDraftChanges: false })
  assert.equal(h.form.value.imagePosition, 80); assert.equal(h.dirty.value, false)
  h.setBanner('new.jpg'); assert.equal(h.form.value.bannerUrl, 'new.jpg'); assert.equal(h.form.value.imagePosition, 50); assert.equal(h.dirty.value, true)
})
