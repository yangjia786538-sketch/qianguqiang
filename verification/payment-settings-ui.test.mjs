import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import vm from 'node:vm'
import test from 'node:test'
import path from 'node:path'
const require = createRequire(new URL('../yudao-ui-admin-vue3-master/package.json', import.meta.url))
const ts = require('typescript'), vue = require('vue')
function load(component, exposed, extra) {
  const source = readFileSync(new URL(`../yudao-ui-admin-vue3-master/src/views/ticket/${component}.vue`, import.meta.url), 'utf8')
  const script = source.match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1]
  const context = vm.createContext({ exports: {}, location: { protocol: 'https:', origin: 'https://admin.example.com' }, URL, Error, ...extra })
  vm.runInContext(ts.transpileModule(script + `\nglobalThis.h={${exposed}}`, { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText, context)
  return context.h
}
const data = () => ({ revision: 4, merchantName: '商户', merchantId: '1000000001', publicBaseUrl: 'https://admin.example.com', feeRate: .6, publicKeyId: 'PUB_KEY_ID_12345678', ready: true, simulated: true, canActivate: true, activationBlockers: [], merchants: [{merchantId:'1000000001', merchantName:'商户', revision:4, ready:true}, {merchantId:'1000000002', merchantName:'商户二', revision:2, ready:true, publicKeyId:'PUB_KEY_ID_99999999'}], programs: [] })
function page({ rejectLeave = false, rejectActivation = false } = {}) {
  const events = [], hooks = []
  const api = { savePaymentMerchant: async body => { events.push(['save', body]); return {...data(), simulated: !body.activateRealPayment} }, connectPaymentProgram: async (...args) => { events.push(['connect', ...args]); return data() } }
  const h = load('TicketPaymentSettings', 'accept,form,dirty,save,leave,connect,restore,state,busy,chooseMerchant,openBinding,prepareMerchant,bindingOpen,targetId,authorized,adding', {
    defineEmits: () => (...args) => events.push(['emit', ...args]), defineExpose: () => {}, require: name => name === 'vue' ? { ...vue, onMounted: () => {}, onBeforeUnmount: f => hooks.push(f) } : name === 'vue-router' ? { onBeforeRouteLeave: () => {} } : name === 'element-plus' ? { ElMessage: { success: () => {}, info: () => {} }, ElMessageBox: { confirm: async (_body, title) => { if (rejectLeave || rejectActivation && title === '启用真实支付') throw new Error('cancel') } } } : name.includes('permission') ? { checkPermi: () => true } : name.includes('api/ticket') ? api : {}
  }); h.accept(data()); events.length = 0; return { h, events, hooks }
}
test('successful save sends selected credentials once then clears sensitive fields', async () => {
  const { h, events } = page(); h.form.apiV3Key = 'a'.repeat(32); h.form.privateKeyContent = 'fixture-key'; assert.equal(h.dirty.value, true)
  await h.save(); assert.equal(events[0][1].apiV3Key, 'a'.repeat(32)); assert.equal(h.form.apiV3Key, ''); assert.equal(h.form.privateKeyContent, ''); assert.equal(h.dirty.value, false)
})
test('canceling navigation retains edits and restore discards them', async () => {
  const { h } = page({ rejectLeave: true }); h.form.apiV3Key = 'a'.repeat(32); assert.equal(await h.leave(), false); assert.equal(h.form.apiV3Key.length, 32)
  h.restore(); assert.equal(h.form.apiV3Key, ''); assert.equal(h.dirty.value, false)
})
test('a switch requires explicit authorization, a different merchant and the original channel ID', async () => {
  const { h, events } = page()
  const program = { id: 9, name: '小程序', merchantId:'1000000001', paymentChannelId: 41, associated:true }
  h.form.merchantName = '新名称'
  h.openBinding(program)
  assert.equal(h.bindingOpen.value, false)
  h.restore()
  h.openBinding(program)
  h.targetId.value = '1000000001'
  h.authorized.value = true
  await h.connect()
  assert.equal(events.length, 0)
  h.targetId.value = '1000000002'
  assert.equal(h.authorized.value, false)
  await h.connect()
  assert.equal(events.length, 0)
  h.authorized.value = true
  await h.connect()
  assert.deepEqual(events[0], ['connect', 9, 2, '1000000002', 41])
  assert.equal(h.bindingOpen.value, false)
})
test('new merchant starts empty and never activates real payments on save', async () => {
  const {h,events} = page()
  h.form.privateKeyContent='old'
  await h.chooseMerchant('new')
  assert.equal(h.form.merchantId,'')
  assert.equal(h.form.publicKeyId,'')
  assert.equal(h.form.privateKeyContent,'')
  assert.equal(h.state.value.merchantLocked,false)
  h.form.merchantId = '1000000003'
  h.form.merchantName = '第三商户'
  await h.save(true)
  assert.equal(events[0][1].profileId,'new')
  assert.equal(events[0][1].activateRealPayment,false)
  assert.equal(events[0][1].revision,0)
})
test('canceling a profile change leaves unsaved fields intact', async () => {
  const {h} = page({rejectLeave:true})
  h.form.apiV3Key = 'a'.repeat(32)
  await h.chooseMerchant('1000000002')
  assert.equal(h.form.merchantId,'1000000001')
  assert.equal(h.form.apiV3Key.length,32)
})
test('switch dialog leads to an empty new profile when only one merchant exists, without submitting', async () => {
  const {h,events} = page()
  const one = data()
  one.merchants.pop()
  h.accept(one)
  h.openBinding({id:1,merchantId:one.merchantId,associated:true})
  await h.prepareMerchant()
  assert.equal(h.bindingOpen.value,false)
  assert.equal(h.adding.value,true)
  assert.equal(h.form.merchantId,'')
  h.form.merchantId=one.merchantId
  h.form.merchantName='重复'
  await h.save()
  assert.equal(events.length,0)
})
test('unmount clears unsaved credentials from component memory', () => {
  const { h, hooks } = page(); h.form.apiV3Key = 'a'.repeat(32); h.form.merchantCertificate = 'fixture'; hooks.forEach(f => f()); assert.equal(h.form.apiV3Key, ''); assert.equal(h.form.merchantCertificate, '')
})
test('explicit activation saves once, changes the mode and immediately informs the workbench', async () => {
  const {h,events}=page(); await h.save(true)
  assert.equal(events[0][0],'save'); assert.equal(events[0][1].activateRealPayment,true)
  assert.equal(h.state.value.simulated,false); assert.deepEqual(events[1],['emit','mode-change',false]); assert.equal(h.busy.value,false)
})
test('canceling real payment activation preserves unsaved credentials and sends no save request', async () => {
  const {h,events}=page({rejectActivation:true}); h.form.apiV3Key='a'.repeat(32); await h.save(true)
  assert.equal(events.length,0); assert.equal(h.form.apiV3Key.length,32); assert.equal(h.state.value.simulated,true); assert.equal(h.busy.value,false)
})
test('saving configuration alone never requests real payment activation', async () => {
  const {h,events}=page(); await h.save(false)
  assert.equal(events[0][1].activateRealPayment,false); assert.equal(h.state.value.simulated,true)
})
test('system settings omit generic payment routes while retaining unrelated settings', () => {
  const source=readFileSync(new URL('../yudao-ui-admin-vue3-master/src/layout/components/Menu/src/TicketNavigation.vue',import.meta.url),'utf8')
  const script=source.match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1]
  const routes=[{path:'/pay',meta:{title:'微信支付'},children:[{path:'app',meta:{title:'应用配置'}}]},{path:'/system',children:[{path:'user',meta:{title:'账号管理'}},{path:'role',meta:{title:'角色管理'}}]},{path:'/tickets',name:'TicketWorkbench',meta:{title:'票务'}}]
  const context=vm.createContext({exports:{},defineProps:()=>{},require:name=>name==='vue'?vue:name==='vue-router'?{useRoute:()=>({path:'/tickets'}),useRouter:()=>({})}:name.includes('store/modules/permission')?{usePermissionStore:()=>({getRouters:routes})}:name.includes('routerHelper')?{pathResolve:(parent,child)=>path.posix.resolve(parent,child)}:{}})
  vm.runInContext(ts.transpileModule(script+'\nglobalThis.result=settings.value',{compilerOptions:{module:ts.ModuleKind.CommonJS}}).outputText,context)
  assert.deepEqual(Array.from(context.result,x=>x.path),['/system/user','/system/role'])
})
function filePicker() {
  const emitted = [], warnings = [], hooks = []
  const props = { modelValue: '', configured: false, label: '私钥', expectedName: 'apiclient_key.pem', marker: 'PRIVATE KEY-----', disabled: false }
  const h = load('TicketPaymentFile', 'readFile', { defineProps: () => props, defineEmits: () => (...args) => emitted.push(args), require: name => name === 'vue' ? { ...vue, onBeforeUnmount: f => hooks.push(f) } : { ElMessage: { warning: s => warnings.push(s) } } })
  return { h, emitted, warnings, hooks }
}
const fileEvent = (name, size, text) => ({ target: { files: [{ name, size, text }], value: 'selected' } })
test('certificate chooser rejects wrong extensions, oversized files and wrong PEM types before emitting', async () => {
  const { h, emitted, warnings } = filePicker(); await h.readFile(fileEvent('key.txt', 30, async () => '')); await h.readFile(fileEvent('key.pem', 32769, async () => '')); await h.readFile(fileEvent('key.pem', 30, async () => '-----BEGIN CERTIFICATE-----'))
  assert.equal(emitted.length, 0); assert.equal(warnings.length, 3)
})
test('certificate chooser reads valid PEM locally and ignores an unfinished read after unmount', async () => {
  const { h, emitted, hooks } = filePicker(); const fixture = '-----BEGIN PRIVATE KEY-----\nfixture\n-----END PRIVATE KEY-----'; await h.readFile(fileEvent('key.pem', fixture.length, async () => fixture)); assert.equal(emitted[0][1], fixture)
  let finish; const pending = h.readFile(fileEvent('other.pem', 80, () => new Promise(r => { finish = r }))); hooks.forEach(f => f()); finish(fixture); await pending; assert.equal(emitted.length, 1)
})
