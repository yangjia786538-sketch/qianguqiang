import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import test from 'node:test'
import vm from 'node:vm'

const root = new URL('../yudao-ui-admin-vue3-master/', import.meta.url)
const require = createRequire(new URL('package.json', root))
const ts = require('typescript'), vue = require('vue')
const source = name => readFileSync(new URL('src/views/ticket/' + name, root), 'utf8')
const script = name => source(name).match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1]
function run(body, dependencies, globals={}) {
  const ctx = vm.createContext({
    exports: {}, require: name => dependencies[name] || {},
    ...globals
  })
  const compiled = ts.transpileModule(body, {compilerOptions: {module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}})
  vm.runInContext(compiled.outputText,ctx)
  return ctx
}
const lifecycle = {...vue,onBeforeUnmount:()=>{}}
test('report combines both fields with date, app and state, and export excludes pagination',async()=>{
  const requests=[]
  const api={
    get: async options => {requests.push(options);return {list:[],total:0}},
    download:async options => {requests.push(options);return new Blob()}
  }
  const scope=vue.effectScope()
  const state=scope.run(()=>run(script('TicketOrderReport.vue')+'\nglobalThis.state={orderNo,productName,page,dates,state,search,load,reset,exportOrders}',{
    vue:lifecycle, '@/config/axios':{__esModule:true,default:api},'@/utils/download':{__esModule:true,default:{excel(){}}}
  },{defineProps:()=>({channelId:9})}).state)
  state.orderNo.value=' QGQ19 '
  state.productName.value=' 桂林 '
  state.dates.value=['2026-12-12','2026-12-15']
  state.state.value='PAID'
  state.page.value=5
  await state.search()
  const query={channelId:9,start:'2026-12-12',end:'2026-12-15',orderNo:'QGQ19',productName:'桂林',state:'PAID'}
  assert.deepEqual({...requests.at(-1).params},{...query,page:1})
  state.page.value=2
  await state.load()
  assert.deepEqual({...requests.at(-1).params},{...query,page:2})
  await state.exportOrders()
  assert.deepEqual({...requests.at(-1).params},query)
  await state.reset()
  assert.deepEqual({...requests.at(-1).params},{channelId:9,start:undefined,end:undefined,orderNo:'',productName:'',state:'ALL',page:1})
  scope.stop()
})

test('one render batches twenty orders, dedupes IDs and does not cache after render',async()=>{
  const calls=[]
  const api={
    revealOrderVisitor:async q=>{calls.push(q);return {name:q.id}},
    revealOrderVisitors:async q=>{calls.push(q);return Object.fromEntries(q.ids.map(id=>[id,{name:id}]))}
  }
  const {loadVisitor}=run(source('visitor-page.ts'),{'@/api/ticket':api}).exports
  const ids=['a','a',...Array.from({length:19},(_,k)=>'Q'+k)]
  const guests=await Promise.all(ids.map(id=>loadVisitor(id,'订单列表')))
  assert.equal(calls.length,1)
  assert.equal(calls[0].ids.length,20)
  assert.deepEqual(guests.map(g=>g.name),ids)
  await loadVisitor('a','订单列表')
  assert.equal(calls.length,2)
  assert.equal(calls[1].id,'a')
  await Promise.all([loadVisitor('q','详情'),loadVisitor('q','退款')])
  assert.equal(calls.length,4)
})

test('visitor access is permission gated and a late reply cannot replace a new order',async()=>{
  const requests=[]
  let allowed=false
  const props=vue.reactive({orderId:'A',name:'甲*'})
  const scope=vue.effectScope()
  const visitor=scope.run(()=>run(script('TicketVisitorInfo.vue')+'\nglobalThis.show={full,load,failed}',{
    vue:lifecycle,'@/utils/permission':{checkPermi:()=>allowed},
    './visitor-page':{loadVisitor:(id)=>new Promise(resolve=>requests.push({id,resolve}))}
  },{defineProps:()=>props,defineEmits:()=>()=>{}}).show)
  assert.equal(requests.length,0)
  allowed=true
  const old=visitor.load()
  props.orderId='B'
  await vue.nextTick()
  assert.equal(requests[1].id,'B')
  requests[1].resolve({name:'第二位',mobile:'test-mobile',idCard:'test-card'})
  await vue.nextTick()
  requests[0].resolve({name:'旧订单'})
  await old
  assert.equal(visitor.full.value.name,'第二位')
  assert.equal(visitor.full.value.mobile,'test-mobile')
  assert.equal(visitor.full.value.idCard,'test-card')
  scope.stop()
})
