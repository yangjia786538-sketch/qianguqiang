import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import vm from 'node:vm'
import test from 'node:test'
const require = createRequire(new URL('../yudao-ui-admin-vue3-master/package.json', import.meta.url))
const ts = require('typescript'), vue = require('vue')
const sfc = readFileSync(new URL('../yudao-ui-admin-vue3-master/src/views/ticket/TicketUserPanel.vue', import.meta.url), 'utf8')
const script = sfc.match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1]
function setup() {
  const pending = [], orderPending = [], props = vue.reactive({ channelId: undefined }), scope = vue.effectScope()
  const api = { getTicketUsers: (args) => new Promise((resolve, reject) => pending.push({ args, resolve, reject })), getTicketUserOrders: (...args) => new Promise((resolve, reject) => orderPending.push({ args, resolve, reject })) }
  const context = vm.createContext({ exports: {}, defineProps: () => props, require: (name) => name === 'vue' ? { ...vue, onBeforeUnmount: () => {} } : name.includes('formatTime') ? { formatDate: () => '' } : api })
  scope.run(() => vm.runInContext(ts.transpileModule(script + '\nglobalThis.state={rows,total,page,pageSize,keyword,loading,error,search,openOrders,orders,ordersError,drawer,ordersPage};', { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText, context))
  return { s: context.state, props, pending, orderPending, stop: () => scope.stop() }
}
async function settle() { await Promise.resolve(); await vue.nextTick() }
test('switching mini programs discards a late response and resets pagination', async () => {
  const h = setup(); h.s.page.value = 4; h.props.channelId = 2; await settle()
  assert.equal(h.pending[1].args.channelId, 2); assert.equal(h.pending[1].args.page, 1)
  h.pending[1].resolve({ list: [{ id: 22 }], total: 1 }); await settle()
  h.pending[0].resolve({ list: [{ id: 11 }], total: 99 }); await settle()
  assert.equal(h.s.rows.value[0].id, 22); assert.equal(h.s.total.value, 1); h.stop()
})
test('keyword search resets page and failures clear prior results', async () => {
  const h = setup(); h.pending[0].resolve({ list: [{ id: 1 }], total: 1 }); await settle()
  h.s.page.value = 3; h.s.keyword.value = '  123  '; h.s.search()
  assert.equal(h.pending[1].args.keyword, '123'); assert.equal(h.pending[1].args.page, 1)
  h.pending[1].reject(Error('network')); await settle()
  assert.equal(h.s.rows.value.length, 0); assert.equal(h.s.total.value, 0); assert.match(h.s.error.value, /加载失败/); h.stop()
})
test('user order drawer binds both user and mini program and ignores stale user results', async () => {
  const h = setup(); h.s.openOrders({ id: 11, channelId: 1 }); h.s.openOrders({ id: 22, channelId: 2 })
  assert.deepEqual(Array.from(h.orderPending[1].args), [2, 22, 1])
  h.orderPending[1].resolve({ list: [{ id: 'new' }], total: 1 }); await settle()
  h.orderPending[0].resolve({ list: [{ id: 'old' }], total: 1 }); await settle()
  assert.equal(h.s.orders.value[0].id, 'new')
  h.props.channelId = 3; await settle(); assert.equal(h.s.drawer.value, false); h.stop()
})
