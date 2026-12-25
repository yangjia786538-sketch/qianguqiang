import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {createRequire} from 'node:module';
import vm from 'node:vm';
import test from 'node:test';
const require=createRequire(new URL('../yudao-ui-admin-vue3-master/package.json',import.meta.url));
const ts=require('typescript'), vue=require('vue');
const compile=(source)=>ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS}}).outputText;
const specs={};vm.runInNewContext(compile(readFileSync(new URL('../yudao-ui-admin-vue3-master/src/views/ticket/goods-specs.ts',import.meta.url),'utf8')),{exports:specs});
const sfc=readFileSync(new URL('../yudao-ui-admin-vue3-master/src/views/ticket/TicketGoodsEditor.vue',import.meta.url),'utf8');
const script=sfc.match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1];
function setup(savedGoods){
 const calls=[],events=[],messages=[];let rejectSave=false,cancelClose=false;
 const goods=savedGoods||{channelId:1,name:'千古情演出门票',description:'现场领取纸质票',coverUrl:'',dimensions:[{name:'演出场次',values:[]},{name:'区域位置',values:[]},{name:'门票类别',values:[]}],variants:[],enabled:false};
 const context=vm.createContext({exports:{},defineProps:()=>({goods,initialStep:0}),defineEmits:()=>((...args)=>events.push(args)),defineExpose:()=>{},require:(name)=>name==='vue'?vue:name==='./goods-specs'?specs:name==='@/api/ticket'?{saveGoods:async data=>{calls.push(data);if(rejectSave)throw Error('保存失败测试');return 7;}}:name==='element-plus'?{ElMessage:{warning:x=>messages.push(x),success:x=>messages.push(x)},ElMessageBox:{confirm:async()=>{if(cancelClose)throw Error('cancel');}}}:{}});
 vm.runInContext(compile(script+'\nglobalThis.state={defaultAreas,addDefaultArea,addDefaultAreas,areaPriceGroups,enablePriceUpdate,setScheduleUpdate,ticketRows,uniformTicketSettings,updateTicketGroup,reviewPublish,publishSummary,readyCount,simple,toggleEditingMode,model,step,error,inputs,rows,selected,batchPrice,batchStock,dateRange,applySchedule,previewSelection,previewVariant,addValue,removeValue,go,confirmSpecs,selectionChange,batch,save,close};'),context);
 Object.assign(context.state,vm.runInContext('({advancedSettings,priceTab,toggleAdvancedSettings,areaPriceRows,sessionOpen,sessionBusy,sessionRef,sessionInitialTime,openSessionInline,priceOnly})',context));
 return {s:context.state,calls,events,messages,fail:()=>{rejectSave=true;},cancel:()=>{cancelClose=true;}};
}
test('price-only edit opens preview after saving the base price without overwriting inventory or package details',async()=>{
 const ticket=savedTicket();
 Object.assign(ticket.variants[0],{unit:'套',adultCount:2,discountCount:0});
 const {s,calls,events}=setup(ticket);
 s.priceOnly.value=true;
 s.updateTicketGroup(s.areaPriceRows.value[0].key,'yuan',260);
 await s.save(true);
 assert.equal(calls.length,1);
 assert.equal(calls[0].variants[0].price,26000);
 assert.equal(calls[0].variants[0].unit,'套');
 assert.equal(calls[0].variants[0].adultCount,2);
 assert.equal(calls[0].variants[0].stock,ticket.variants[0].stock);
 assert.equal(calls[0].applySchedule,false);
 assert.equal(calls[0].overwrite,false);
 assert.ok(events.some(e=>e[0]==='saved' && e[1]===ticket.id));
});
async function configure(s){s.go(1);assert.equal(s.step.value,1);for(const [i,value] of [[0,'13:00'],[0,'15:00'],[1,'贵宾席'],[1,'尊宾席'],[2,'成人票'],[2,'儿童票']]){s.inputs.value[i]=value;s.addValue(i);await vue.nextTick();}s.go(2);assert.equal(s.rows.value.length,8);s.selectionChange(s.rows.value);s.batchPrice.value=180;s.batch('price');s.batchStock.value=100;s.batch('stock');s.dateRange.value=['2026-12-01','2026-12-31'];await vue.nextTick();}
function savedTicket(){return {id:9,channelId:1,name:'千古情',description:'现场取票',coverUrl:'',dimensions:[{name:'演出场次',values:['13:00']},{name:'区域位置',values:['贵宾席']},{name:'门票类别',values:['成人票']}],variants:[{id:11,values:['13:00','贵宾席','成人票'],price:18000,stock:10,enabled:true,unit:'张',adultCount:1,discountCount:0,eligibility:''}],enabled:true};}

test('sales display is restored, trimmed on save, and can be cleared without changing prices',async()=>{const run=setup({...savedTicket(),salesText:'300+'});assert.equal(run.s.model.salesText,'300+');run.s.model.salesText=' 1.2万+ ';await run.s.save(true);assert.equal(run.calls[0].salesText,'1.2万+');assert.equal(run.calls[0].applySchedule,false);assert.equal(run.calls[0].variants[0].price,18000);const cleared=setup({...savedTicket(),salesText:'300+'});cleared.s.model.salesText='';await cleared.s.save(true);assert.equal(cleared.calls[0].salesText,'');});
test('invalid sales text is blocked before a save request',async()=>{const run=setup(savedTicket());run.s.model.salesText='已售很多';await run.s.save(true);assert.equal(run.calls.length,0);assert.match(run.s.error.value,/已售展示/);});
test('saved ticket adds a time inside the editor and central save delegates without bulk overwrites',async()=>{const {s,calls}=setup(savedTicket());s.model.name='新版千古情';s.inputs.value[0]='19:30';s.addValue(0);assert.equal(s.sessionOpen.value,true);assert.equal(s.sessionInitialTime.value,'19:30');assert.equal(s.model.dimensions[0].values.join(','),'13:00');let saved=0;s.sessionRef.value={save:async()=>{saved++;}};await s.save(true);assert.equal(saved,1);assert.equal(calls.length,0);});
test('adding a time cannot silently discard pending stock changes or an in-flight save',async()=>{const {s,messages}=setup(savedTicket());s.rows.value[0].stock=12;s.openSessionInline();assert.equal(s.sessionOpen.value,false);assert.ok(messages.some(m=>m.includes('先保存')));s.rows.value[0].stock=10;s.openSessionInline();assert.equal(s.sessionOpen.value,true);s.sessionBusy.value=true;assert.equal(await s.close(),false);});
test('reference flow: edit, specs, batch pricing, return product, preview, publish',async()=>{const {s,calls,events}=setup();await configure(s);s.confirmSpecs();assert.equal(s.step.value,0);assert.equal(s.model.name,'千古情演出门票');s.go(3);assert.equal(s.step.value,3);assert.equal(s.previewVariant.value.yuan,180);await s.save(true);assert.equal(calls.length,1);assert.equal(calls[0].variants.length,8);assert.equal(calls[0].variants[0].price,18000);assert.equal(calls[0].variants[0].stock,100);assert.equal(calls[0].enabled,true);assert.equal(calls[0].overwrite,false);assert.equal(calls[0].applySchedule,true);assert.ok(events.some(e=>e[0]==='saved'));});
test('closing optional settings returns to the visible pricing tab and table groups stay editable',async()=>{const {s}=setup();await configure(s);assert.equal(s.areaPriceRows.value.length,4);assert.equal(new Set(s.areaPriceRows.value.map(r=>r.key)).size,4);const row=s.areaPriceRows.value[0];s.updateTicketGroup(row.key,'yuan',188);assert.equal(s.areaPriceRows.value.find(r=>r.key===row.key).price,188);s.toggleAdvancedSettings();s.priceTab.value='dates';s.toggleAdvancedSettings();assert.equal(s.advancedSettings.value,false);assert.equal(s.priceTab.value,'prices');});
test('missing date blocks confirmation and preview sends user back to pricing',async()=>{const {s,calls}=setup();await configure(s);s.dateRange.value=[];s.confirmSpecs();assert.equal(s.step.value,2);assert.match(s.error.value,/日期/);s.go(3);assert.equal(s.step.value,2);await s.save(true);assert.equal(calls.length,0);});
test('returning to specs preserves edited prices and form values',async()=>{const {s}=setup();await configure(s);s.rows.value[0].yuan=228;s.go(1);s.inputs.value[0]='17:30';s.addValue(0);await vue.nextTick();assert.equal(s.rows.value.length,12);assert.equal(s.rows.value[0].yuan,228);assert.equal(s.model.description,'现场领取纸质票');});
test('invalid time is rejected and failed save keeps user input available',async()=>{const run=setup();run.s.inputs.value[0]='25:00';run.s.addValue(0);assert.equal(run.s.model.dimensions[0].values.length,0);await configure(run.s);run.fail();await run.s.save(true);assert.match(run.s.error.value,/保存失败/);assert.equal(run.s.rows.value.length,8);assert.ok(!run.events.some(e=>e[0]==='saved'));});
test('basic draft can be saved before entering specs',async()=>{const {s,calls}=setup();await s.save(false);assert.equal(calls.length,1);assert.equal(calls[0].enabled,false);assert.equal(calls[0].applySchedule,false);assert.equal(calls[0].variants.length,0);});

test('canceling leave keeps unsaved editor and does not emit close',async()=>{const run=setup();await configure(run.s);run.cancel();assert.equal(await run.s.close(),false);assert.equal(run.s.rows.value.length,8);assert.ok(!run.events.some(e=>e[0]==='close'));});
test('sidebar waits for editor leave decision before changing menus',async()=>{
 const source=readFileSync(new URL('../yudao-ui-admin-vue3-master/src/views/ticket/index.vue',import.meta.url),'utf8').match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1];
 const ast=ts.createSourceFile('ticket.ts',source,ts.ScriptTarget.Latest,true);
 const fn=ast.statements.find(n=>ts.isFunctionDeclaration(n)&&n.name?.text==='navigateMenu');
 let allow=false,requests=0;const tab=vue.ref('products'),goodsEditing=vue.ref(true),goodsManagerRef=vue.ref({leaveEditor:async()=>{requests++;return allow;}});
 const context=vm.createContext({saving:vue.ref(false),channelId:vue.ref(1),channels:vue.ref([]),tab,goodsEditing,goodsManagerRef,showApps:()=>{tab.value='channels';},loadOrders:async()=>{},showAllOrders:()=>{tab.value='orders';}});
 vm.runInContext(compile(fn.getText(ast)+'\nglobalThis.navigate=navigateMenu;'),context);
 await context.navigate('calendar');assert.equal(tab.value,'products');assert.equal(requests,1);
 allow=true;await context.navigate('calendar');assert.equal(tab.value,'calendar');
 await context.navigate('orders');assert.equal(tab.value,'orders');await context.navigate('supports');assert.equal(tab.value,'supports');
});

test('specifications can be configured before completing product description',async()=>{const {s}=setup();s.model.name='';s.model.description='';s.go(1);assert.equal(s.step.value,1);assert.equal(s.error.value,'');s.go(3);assert.equal(s.step.value,0);assert.match(s.error.value,/商品名称/);});
test('removing and restoring a specification value retains edited price and stock',async()=>{const {s}=setup();await configure(s);s.rows.value[0].yuan=268;s.rows.value[0].stock=77;s.removeValue(0,'13:00');await vue.nextTick();assert.equal(s.rows.value.length,4);s.inputs.value[0]='13:00';s.addValue(0);await vue.nextTick();const restored=s.rows.value.find(r=>r.values[0]==='13:00');assert.equal(restored.yuan,268);assert.equal(restored.stock,77);});
test('reverting changes does not ask to discard unchanged content',async()=>{const run=setup();const original=run.s.model.name;run.s.model.name='临时名称';run.s.model.name=original;await vue.nextTick();run.cancel();assert.equal(await run.s.close(),true);assert.ok(run.events.some(e=>e[0]==='close'));});
test('existing schedule pricing cannot be batch edited without explicit date update',async()=>{const run=setup();await configure(run.s);run.s.model.id=5;run.s.applySchedule.value=false;run.s.batchPrice.value=999;run.s.batch('price');assert.equal(run.s.rows.value[0].yuan,180);assert.ok(run.messages.some(x=>x.includes('更新排期')));});


test('one-page publishing does not require visiting specification or preview steps',async()=>{const {s,calls}=setup();assert.equal(s.simple.value,true);for(const [i,value] of [[0,'13:00'],[1,'通用席'],[2,'成人票']]){s.inputs.value[i]=value;s.addValue(i);await vue.nextTick();}s.rows.value[0].yuan=128;s.rows.value[0].stock=30;s.dateRange.value=['2026-12-01','2026-12-02'];assert.equal(s.step.value,0);s.toggleEditingMode();s.toggleEditingMode();assert.equal(s.rows.value[0].stock,30);await s.save(true);assert.equal(calls.length,1);assert.equal(calls[0].variants[0].price,12800);assert.equal(calls[0].applySchedule,true);assert.equal(calls[0].enabled,true);});


test('one ticket price applies to every session and new sessions inherit it',async()=>{const {s,calls}=setup();for(const [i,value] of [[0,'13:00'],[0,'17:30'],[1,'通用席'],[2,'成人票']]){s.inputs.value[i]=value;s.addValue(i);await vue.nextTick();}assert.equal(s.ticketRows.value.length,1);const key=s.ticketRows.value[0].key;s.updateTicketGroup(key,'yuan',128);s.updateTicketGroup(key,'stock',30);s.inputs.value[0]='19:30';s.addValue(0);await vue.nextTick();assert.equal(s.rows.value.length,3);assert.ok(s.rows.value.every(r=>r.yuan===128&&r.stock===30));s.dateRange.value=['2026-12-01','2026-12-02'];assert.match(s.publishSummary.value,/128/);assert.match(s.publishSummary.value,/30张/);await s.reviewPublish();assert.equal(calls.length,1);assert.equal(calls[0].variants.length,3);});
test('mixed session prices remain individually editable and a zero-stock ticket cannot publish',async()=>{const {s,calls}=setup();await configure(s);s.rows.value[0].yuan=999;assert.equal(s.uniformTicketSettings.value,false);for(const row of s.rows.value)row.stock=0;await s.reviewPublish();assert.equal(calls.length,0);assert.match(s.error.value,/大于0/);});


test('existing ticket prices need an explicit effective-date update and update all shared sessions together',async()=>{const {s,messages}=setup();await configure(s);s.model.id=9;s.applySchedule.value=false;const key=s.ticketRows.value[0].key;s.updateTicketGroup(key,'yuan',888);assert.notEqual(s.ticketRows.value[0].first.yuan,888);assert.ok(messages.some(x=>x.includes('生效日期')));assert.match(s.publishSummary.value,/只修改门票资料/);s.enablePriceUpdate();s.updateTicketGroup(key,'yuan',168);const group=s.rows.value.filter(r=>r.values.slice(1).join('/')===s.ticketRows.value[0].first.values.slice(1).join('/'));assert.ok(group.every(r=>r.yuan===168));s.setScheduleUpdate(false);assert.equal(s.applySchedule.value,false);});


test('area pricing changes only the selected area and ticket type across sessions, preserving every stock value',async()=>{const {s}=setup();await configure(s);s.rows.value.forEach((r,i)=>r.stock=10+i);const stocks=s.rows.value.map(r=>r.stock);assert.equal(s.areaPriceGroups.value.length,2);const area=s.areaPriceGroups.value.find(g=>g.name==='贵宾席');assert.equal(area.tickets.length,2);const adult=area.tickets.find(t=>t.label==='成人票');s.updateTicketGroup(adult.key,'yuan',198);for(const row of s.rows.value)assert.equal(row.yuan,row.values[1]==='贵宾席'&&row.values[2]==='成人票'?198:180);assert.deepEqual(s.rows.value.map(r=>r.stock),stocks);const target=s.rows.value.find(r=>r.values[1]==='贵宾席'&&r.values[2]==='成人票');target.yuan=199;const mixed=s.areaPriceGroups.value.find(g=>g.name==='贵宾席').tickets.find(t=>t.label==='成人票');assert.equal(mixed.mixed,true);assert.equal(mixed.price,undefined);});


test('existing ticket can add the four common areas without replacing its custom area or duplicating them',async()=>{const {s}=setup();await configure(s);const before=s.rows.value.find(r=>r.values.join('/')==='13:00/贵宾席/成人票');before.yuan=268;before.stock=77;s.addDefaultAreas(1);await vue.nextTick();assert.ok(s.model.dimensions[1].values.includes('贵宾席'));for(const name of ['贵宾区','尊宾区','至尊区','豪华区'])assert.equal(s.model.dimensions[1].values.filter(v=>v===name).length,1);s.addDefaultAreas(1);await vue.nextTick();assert.equal(s.model.dimensions[1].values.length,6);const retained=s.rows.value.find(r=>r.values.join('/')==='13:00/贵宾席/成人票');assert.equal(retained.yuan,268);assert.equal(retained.stock,77);s.removeValue(1,'豪华区');await vue.nextTick();s.addDefaultArea(1,'豪华区');await vue.nextTick();assert.ok(s.model.dimensions[1].values.includes('豪华区'));});


test('ticket maps save with basic edits without rewriting date inventory',async()=>{const {s,calls}=setup({...savedTicket(),mapUrl:'https://example.com/map.png',seatMapUrl:'https://example.com/seats.png'});s.model.mapUrl='https://example.com/new-map.png';await s.save(true);assert.equal(calls.length,1);assert.equal(calls[0].mapUrl,'https://example.com/new-map.png');assert.equal(calls[0].seatMapUrl,'https://example.com/seats.png');assert.equal(calls[0].applySchedule,false);assert.equal(calls[0].overwrite,false);});
test('ticket maps can be explicitly cleared and invalid URLs stop saving',async()=>{const {s,calls}=setup({...savedTicket(),mapUrl:'https://example.com/map.png',seatMapUrl:'https://example.com/seats.png'});s.model.mapUrl='';s.model.seatMapUrl='';await s.save(true);assert.equal(calls[0].mapUrl,'');assert.equal(calls[0].seatMapUrl,'');const bad=setup(savedTicket());bad.s.model.mapUrl='javascript:alert(1)';await bad.s.save(true);assert.equal(bad.calls.length,0);assert.match(bad.s.error.value,/景区图|座位图/);});
