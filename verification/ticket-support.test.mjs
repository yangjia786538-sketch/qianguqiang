import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import vm from 'node:vm'
import test from 'node:test'
const source=readFileSync(new URL('../yudao-mall-uniapp-master/pages/ticket/support.vue',import.meta.url),'utf8')
const script=source.match(/<script setup>([\s\S]*?)<\/script>/)[1].replace(/^import .*;\r?\n/gm,'')
function setup(contacts){
  const calls=[]
  const context=vm.createContext({ref:value=>({value}),onShow:()=>{},onPullDownRefresh:()=>{},loadCatalog:async()=>({supports:contacts}),uni:{stopPullDownRefresh:()=>{},makePhoneCall:args=>calls.push(args)}})
  vm.runInContext(script+'\nglobalThis.state={load,supports,phone,error};',context)
  return {s:context.state,calls}
}
test('mini program only exposes phone and native contacts even when older server data includes QR',async()=>{
  const h=setup([{id:1,kind:'PHONE'},{id:2,kind:'WECHAT_QR'},{id:3,kind:'NATIVE'},{id:4,kind:'UNKNOWN'}]);await h.s.load()
  assert.deepEqual(Array.from(h.s.supports.value,x=>x.id),[1,3])
})
test('empty configuration stays empty and the telephone action calls the configured number',async()=>{
  const h=setup(undefined);await h.s.load();assert.equal(h.s.supports.value.length,0)
  h.s.phone('400-123-4567');assert.equal(h.calls[0].phoneNumber,'400-123-4567')
})
