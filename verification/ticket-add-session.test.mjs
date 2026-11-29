import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import vm from 'node:vm'
import test from 'node:test'
const require = createRequire(new URL('../yudao-ui-admin-vue3-master/package.json', import.meta.url))
const ts = require('typescript'), vue = require('vue')
const sfc = readFileSync(new URL('../yudao-ui-admin-vue3-master/src/views/ticket/TicketSessionInline.vue', import.meta.url), 'utf8')
const script = sfc.match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1]
function setup(getPrices) {
  const calls = [], events = [], scope = vue.effectScope()
  let reject = false
  const context = vm.createContext({ exports: {}, Intl, Error, defineExpose: () => {}, defineProps: () => ({ goods: { id: 9, channelId: 2, name: '千古情', coverUrl: '', description: '现场取票' } }), defineEmits: () => (...args) => events.push(args),
    require: (name) => name === 'vue' ? { ...vue, onBeforeUnmount: () => {} } : name === 'element-plus' ? { ElMessage: { success: () => {} } } : {
      getSessionPrices: getPrices,
      addGoodsSession: async (data) => { calls.push(data); if (reject) throw Error('保存失败'); return { created: data.prices.length } }
    } })
  scope.run(() => vm.runInContext(ts.transpileModule(script + '\nglobalThis.state={date,time,rows,error,loading,copyPrice,save};', { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText, context))
  return { s: context.state, calls, events, stop: () => scope.stop(), fail: () => { reject = true } }
}
const uniform = () => [{ templateProductId: 11, label: '贵宾区 · 成人票', price: 15000, source: 'day', options: [{ time: '13:00', price: 15000 }] }]
async function settle() { await Promise.resolve(); await vue.nextTick() }
test('same-day price is copied but a new session never copies inventory', async () => {
  const h = setup(async () => uniform()); await settle()
  assert.equal(h.s.rows.value[0].yuan, 150); assert.equal(h.s.rows.value[0].stock, undefined)
  h.s.time.value = '19:30'; await h.s.save(); assert.equal(h.calls.length, 0); assert.match(h.s.error.value, /库存/)
  h.stop()
})
test('mixed price stays blank until reference selection or explicit override', async () => {
  const h = setup(async () => [{ ...uniform()[0], price: null, source: 'mixed', options: [{ time: '13:00', price: 15000 }, { time: '17:30', price: 18000 }] }]); await settle()
  const row = h.s.rows.value[0]; assert.equal(row.yuan, undefined)
  h.s.time.value = '19:30'; row.stock = 7; await h.s.save(); assert.equal(h.calls.length, 0)
  row.reference = '17:30'; h.s.copyPrice(row); assert.equal(row.yuan, 180)
  row.yuan = 188.25; await h.s.save()
  assert.equal(h.calls[0].prices[0].price, 18825); assert.equal(h.calls[0].prices[0].stock, 7)
  assert.equal(h.calls[0].goodsId, 9); assert.equal(h.calls[0].channelId, 2)
  assert.equal(h.calls[0].basic.name, '千古情'); assert.equal(h.calls[0].basic.description, '现场取票')
  assert.ok(h.events.some((e) => e[0] === 'saved')); h.stop()
})
test('late response from previous date cannot overwrite the selected day', async () => {
  const pending = []; const h = setup(() => new Promise((resolve) => pending.push(resolve)))
  h.s.date.value = '2027-01-02'; await vue.nextTick()
  pending[1]([{ ...uniform()[0], price: 20000 }]); await settle()
  pending[0](uniform()); await settle(); assert.equal(h.s.rows.value[0].yuan, 200); h.stop()
})
test('save errors keep edited price and stock for retry', async () => {
  const h = setup(async () => uniform()); await settle(); h.fail()
  h.s.time.value = '19:30'; h.s.rows.value[0].yuan = 168; h.s.rows.value[0].stock = 12
  await h.s.save(); assert.equal(h.s.error.value, '保存失败')
  assert.equal(h.s.rows.value[0].yuan, 168); assert.equal(h.s.rows.value[0].stock, 12)
  assert.equal(h.events.some((e) => e[0] === 'saved'), false); h.stop()
})
