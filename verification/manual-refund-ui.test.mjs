import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import vm from 'node:vm'
import test from 'node:test'
const require=createRequire(new URL('../yudao-ui-admin-vue3-master/package.json',import.meta.url))
const ts=require('typescript'),vue=require('vue')
const component=readFileSync(new URL('../yudao-ui-admin-vue3-master/src/views/ticket/TicketRefundPanel.vue',import.meta.url),'utf8')
const fixture=()=>({id:'Q1',channelId:1,channelName:'A',appid:'wx1111111111111111',amount:12000,canRefund:true,simulatedPayment:true})
function setup(overrides={}){
 const events=[],props={channelId:1,channelName:'A'}
 const api={getRefundOrder:async(id,channel)=>{events.push(['lookup',id,channel]);return fixture()},getRefunds:async()=>[],manualRefund:async(data)=>{events.push(['refund',JSON.parse(JSON.stringify(data))]);return 'RF1'},...overrides}
 const script=component.match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1]
 const ctx=vm.createContext({exports:{},defineProps:()=>props,require:name=>name==='vue'?{...vue,watch:()=>{}}:name==='element-plus'?{ElMessage:{success:()=>{}},ElMessageBox:{}}:name.includes('permission')?{checkPermi:()=>true}:name.includes('api/ticket')?api:{}})
 vm.runInContext(ts.transpileModule(script+'\nglobalThis.h={orderQuery,refundOrder,manualReason,lookupOrder,invalidateLookup,openManual,manualOpen,manualSelected,submitManual,busy,manualError};',{compilerOptions:{module:ts.ModuleKind.CommonJS}}).outputText,ctx)
 return {h:ctx.h,events,props}
}
test('lookup uses full order number and selected mini-program',async()=>{const {h,events}=setup();h.orderQuery.value=' Q1 ';await h.lookupOrder();assert.deepEqual(events,[['lookup','Q1',1]]);assert.equal(h.refundOrder.value.channelName,'A')})
test('confirmation is required and duplicate taps submit once',async()=>{let finish;const events=[];const {h}=setup({manualRefund:async data=>{events.push(JSON.parse(JSON.stringify(data)));await new Promise(r=>finish=r)}});h.orderQuery.value='Q1';await h.lookupOrder();await h.submitManual();assert.equal(events.length,0);h.manualReason.value='change';h.openManual();assert.equal(h.manualOpen.value,true);const pending=h.submitManual();await h.submitManual();assert.equal(events.length,1);assert.deepEqual(events[0],{orderId:'Q1',channelId:1,amount:12000,reason:'change'});finish();await pending;assert.equal(h.busy.value,false)})
test('editing query or switching scope discards old order and confirmation',async()=>{const {h,props}=setup();h.orderQuery.value='Q1';await h.lookupOrder();h.manualReason.value='change';h.openManual();props.channelId=2;h.invalidateLookup();assert.equal(h.refundOrder.value,undefined);assert.equal(h.manualOpen.value,false);await h.submitManual();assert.equal(h.busy.value,false)})
test('late lookup cannot restore a stale order from another mini-program',async()=>{let finish;const {h}=setup({getRefundOrder:()=>new Promise(r=>finish=r)});h.orderQuery.value='Q1';const pending=h.lookupOrder();h.invalidateLookup();finish(fixture());await pending;assert.equal(h.refundOrder.value,undefined)})
test('uncertain outcome locks confirmation and tells operator to check the order',async()=>{const {h}=setup({manualRefund:async()=>{throw new Error('timeout')}});h.orderQuery.value='Q1';await h.lookupOrder();h.manualReason.value='change';h.openManual();await h.submitManual();assert.equal(h.manualSelected.value.canRefund,false);assert.equal(h.refundOrder.value,undefined);assert.match(h.manualError.value,/重新查单/);await h.submitManual();assert.equal(h.busy.value,false)})
test('ineligible order cannot open confirmation',async()=>{const {h}=setup({getRefundOrder:async()=>({...fixture(),canRefund:false})});h.orderQuery.value='Q1';await h.lookupOrder();h.manualReason.value='change';h.openManual();assert.equal(h.manualOpen.value,false)})
