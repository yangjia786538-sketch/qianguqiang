import test from 'node:test'
import assert from 'node:assert/strict'
import { createRequire } from 'node:module'
import { readFileSync } from 'node:fs'
import vm from 'node:vm'
const fromAdmin = createRequire(new URL('../yudao-ui-admin-vue3-master/package.json',import.meta.url))
const ts = fromAdmin('typescript'), vue = fromAdmin('vue')
const source = readFileSync(new URL('../yudao-ui-admin-vue3-master/src/views/ticket/TicketPriceSync.vue',import.meta.url),'utf8')
const script = source.match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1]
const js = ts.transpileModule(script+'\nglobalThis.form={dates,groups,chosen,excluded,selected,save,preview,toggle,error}', {
  compilerOptions: {module: ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}
}).outputText
const rows = [1,2,3,4].map(n=>({
  scheduleId:n,productId:n===4?38:37,date:'2026-12-1'+(4+n),time:'16:00',
  oldPrice:n===3?21900:n===4?2:1,targetPrice:n===4?28000:26000
}))
async function setup(config={}) {
  const calls=[],events=[]
  let dispose
  const api={
    previewPrices:async () => rows,
    syncPrices:async data => { calls.push(data); if(config.fail)throw new Error('请重新预览');return data.changes.length }
  }
  const ctx=vm.createContext({
    exports:{}, Error,
    defineProps:()=>({goods:{id:3,channelId:2,name:'桂林门票',variants:[{id:37,values:['16:00','贵宾区']},{id:38,values:['16:00','尊宾区']}]}}),
    defineEmits:()=>name=>events.push(name),
    require: name=>name==='vue'?{...vue,onBeforeUnmount:cb=>{dispose=cb}}:name==='@/api/ticket'?api:{
      ElMessage:{success:()=>{}}, ElMessageBox:{confirm:async()=>{if(config.cancel) throw 'cancel';if(config.switch)dispose()}}
    }
  })
  vm.runInContext(js,ctx)
  await new Promise(resolve=>setImmediate(resolve))
  return {form:ctx.form,calls,events,api}
}
test('explicit opt in, separate old prices and skip exceptions without submitting stock',async()=>{
  const {form:f,calls,events}=await setup()
  assert.equal(f.groups.value.length,3)
  assert.equal(f.groups.value[0].slots.length,2)
  await f.save()
  assert.equal(calls.length,0)
  f.excluded.value=['2026-12-16']
  await vue.nextTick()
  f.toggle(f.groups.value[0].key)
  await Promise.all([f.save(),f.save()])
  assert.equal(calls.length,1)
  assert.equal(calls[0].channelId,2)
  assert.equal(calls[0].goodsId,3)
  assert.deepEqual(JSON.parse(JSON.stringify(calls[0].changes)),[rows[0]])
  assert.deepEqual(events,['updated','close'])
})
test('invalid range clears selection, stale response cannot replace the new result',async()=>{
  const {form:f,api}=await setup()
  f.toggle(f.groups.value[0].key)
  let finish
  api.previewPrices=()=>new Promise(resolve=>{finish=resolve})
  const old=f.preview()
  f.dates.value=['2026-12-14','2027-05-01']
  await vue.nextTick()
  finish(rows)
  await old
  assert.equal(f.chosen.value.length,0)
  assert.equal(f.groups.value.length,0)
  assert.match(f.error.value,/93/)
})
test('cancel or changing channel during confirmation makes no update',async()=>{
  for (const config of [{cancel:true},{switch:true}]) {
    const {form:f,calls,events}=await setup(config)
    f.toggle(f.groups.value[0].key)
    await f.save()
    assert.equal(calls.length,0)
    assert.equal(events.length,0)
  }
})
test('failed sync discards stale preview and keeps dialog open',async()=>{
  const {form:f,events}=await setup({fail:true})
  f.toggle(f.groups.value[0].key)
  await f.save()
  assert.equal(events.length,0)
  assert.equal(f.groups.value.length,0)
  assert.match(f.error.value,/重新预览/)
})
