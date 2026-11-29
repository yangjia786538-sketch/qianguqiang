const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const vm = require('node:vm')
const ts = require('../yudao-ui-admin-vue3-master/node_modules/typescript')
const source = fs.readFileSync(require('node:path').join(__dirname, '../yudao-ui-admin-vue3-master/src/views/ticket/TicketSchedulePanel.vue'), 'utf8')
const code = ts.transpileModule(source.match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1].replace(/^import .*\r?\n/gm, ''), { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText
function setup(overrides = {}) {
  const sent = [], events = [], messages = []
  const product = { id: 1, channelId: 2, name: '票档', price: 1, scheduled: true, unit: '套', enabled: false }
  const context = vm.createContext({ Error, Intl, Date, Set,
    ref: value => ({ value }), computed: fn => ({ get value() { return fn() } }), onMounted() {}, watch() {},
    defineProps: () => ({ product }), defineEmits: () => (...args) => events.push(args),
    ElMessage: Object.fromEntries(['success','info'].map(key => [key, message => messages.push(message)])),
    api: { getSchedules: async () => [], saveSchedules: async data => { sent.push(data); return { created:1,updated:0,skipped:0 } }, saveProduct: async data => { sent.push(data); return 1 }, ...overrides }
  })
  vm.runInContext(code + '\nglobalThis.screen={load,openBatch,addTime,editSlot,save,publish,rows,month,dates,times,newTime,price,stock,enabled,overwrite,cutoff,dayPreset,applyDays,weekdays,busy,saveError,error,editor,preview,days};', context)
  return { s: context.screen, product, sent, events, messages }
}
test('batch scheduling starts without invented performance times or prices and skips existing slots by default', async () => {
  const { s, sent } = setup(); s.openBatch('2026-12-01')
  assert.equal(s.times.value.length,0); assert.equal(s.price.value,undefined); assert.equal(s.overwrite.value,false)
  await s.save(); assert.equal(sent.length,0); assert.ok(s.saveError.value)
  s.newTime.value='19:30'; s.addTime(); s.newTime.value='19:30'; s.addTime()
  assert.equal(s.times.value.length,1); s.price.value=639; s.stock.value=20; await s.save()
  assert.equal(sent[0].price,63900); assert.equal(sent[0].channelId,2); assert.equal(sent[0].productId,1); assert.equal(sent[0].overwrite,false)
})
test('single-slot edits preserve the date, time, existing occupied stock and cutoff', async () => {
  const { s, sent } = setup(); const day=String(new Date().getFullYear()+1)+'-01-01'
  const slot={id:3,performanceDate:day,sessionTime:'16:00',price:26000,stock:50,held:2,sold:3,saleEndAt:day+'T15:30:00',enabled:true}
  s.editSlot(slot); assert.equal(s.cutoff.value,30); assert.equal(s.overwrite.value,true)
  s.price.value=280; await s.save()
  assert.equal(sent[0].startDate,day); assert.equal(sent[0].endDate,day); assert.equal(sent[0].times[0],'16:00'); assert.equal(sent[0].stock,50)
})
test('backend save failure retains the filled form and permits a retry', async () => {
  const { s }=setup({saveSchedules:async()=>{throw Error('库存不能低于已占用')}})
  s.openBatch('2026-12-01'); s.times.value=['16:00']; s.price.value=260; s.stock.value=1
  await s.save(); assert.match(s.saveError.value,/库存/); assert.equal(s.editor.value,true); assert.equal(s.stock.value,1); assert.equal(s.busy.value,false)
})
test('out-of-order month reads never replace the current calendar', async () => {
  const pending=[]; const {s}=setup({getSchedules:()=>new Promise(resolve=>pending.push(resolve))})
  const a=s.load(); s.month.value='2026-12'; const b=s.load()
  pending[1]([{id:2}]); await b; pending[0]([{id:1}]); await a; assert.equal(s.rows.value[0].id,2)
})
test('publishing preserves product details and does not claim success after a server rejection', async () => {
  const {s,events}=setup({saveProduct:async()=>{throw Error('请先设置排期')}})
  s.preview.value=true; await s.publish(); assert.equal(s.preview.value,true); assert.match(s.saveError.value,/排期/); assert.equal(events.length,0)
  const good=setup(); await good.s.publish(); assert.equal(good.sent[0].enabled,true); assert.equal(good.sent[0].unit,'套'); assert.equal(good.events[0][0],'updated')
})
