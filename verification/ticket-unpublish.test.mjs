import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {createRequire} from 'node:module';
import vm from 'node:vm';
const require=createRequire(new URL('../yudao-ui-admin-vue3-master/package.json',import.meta.url)),ts=require('typescript'),vue=require('vue');
const source=readFileSync(new URL('../yudao-ui-admin-vue3-master/src/views/ticket/TicketGoodsManager.vue',import.meta.url),'utf8').match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1];
function setup(mode='ok'){
 const calls=[],events=[],errors=[],props={channelId:1,legacyProducts:[]};
 const context=vm.createContext({exports:{},defineProps:()=>props,defineEmits:()=>((...e)=>events.push(e)),defineExpose:()=>{},require:name=>name==='vue'?{...vue,watch:()=>{},onBeforeUnmount:()=>{}}:name==='@/api/ticket'?{saveGoods:async r=>{calls.push(r);if(mode==='fail')throw Error('模拟保存失败');},getGoods:async()=>[]}:name==='element-plus'?{ElMessage:{success:()=>{},error:e=>errors.push(e)},ElMessageBox:{confirm:async()=>{if(mode==='cancel')throw 'cancel';if(mode==='switch')props.channelId=2;}}}:{}});
 vm.runInContext(ts.transpileModule(source+'\nglobalThis.form={unpublish,unpublishing};',{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}}).outputText,context);
 return {form:context.form,calls,events,errors};
}
const goods={id:7,channelId:1,name:'测试票',enabled:true,variants:[{values:['13:00'],price:120,stock:5,enabled:true}]};
test('unpublish preserves variant configuration and never rewrites schedule inventory',async()=>{const s=setup();await s.form.unpublish(goods);assert.equal(s.calls.length,1);const r=s.calls[0];assert.equal(r.enabled,false);assert.equal(r.applySchedule,false);assert.equal(r.overwrite,false);assert.equal(r.variants[0].enabled,true);assert.equal(r.variants[0].stock,5);assert.equal(goods.enabled,true);assert.ok(s.events.some(e=>e[0]==='updated'));assert.equal(s.form.unpublishing.value,undefined);});
test('cancel or switching mini program cannot unpublish the old channel',async()=>{for(const mode of ['cancel','switch']){const s=setup(mode);await s.form.unpublish(goods);assert.equal(s.calls.length,0);assert.equal(s.errors.length,0);assert.equal(s.form.unpublishing.value,undefined);}});
test('a failed unpublish does not emit a successful update and remains retryable',async()=>{const s=setup('fail');await s.form.unpublish(goods);assert.equal(s.events.length,0);assert.equal(s.errors.length,1);assert.equal(s.form.unpublishing.value,undefined);});
