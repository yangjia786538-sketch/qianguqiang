import test from 'node:test';import assert from 'node:assert/strict';import fs from 'node:fs';import {mountPage} from './mini-booking-page.mjs';
const {guestErrors,normalizedGuest}=await import('data:text/javascript;base64,'+Buffer.from(fs.readFileSync(new URL('../yudao-mall-uniapp-master/ticket/guest.js',import.meta.url),'utf8')).toString('base64'));
const visitor={name:'张三',mobile:'13800123456',idCard:'11010519491231002X'};
async function setup(overrides={}){const sent=[],errors=[],redirects=[],scrolls=[],logins=[],payments=[];
 const products=[1,2].map(id=>({id,name:`长恨歌 · 13:00 / ${id===1?'贵宾区':'尊宾区'} / 成人票`,areaName:id===1?'贵宾区':'尊宾区',sessionLabel:`13:00 / ${id===1?'贵宾区':'尊宾区'} / 成人票`,description:'说明',scheduled:true,refundPolicy:{text:'规则A'}}));
 const mocks={
 loadCatalog:async()=>({today:'2026-12-01',products,simulatedPayment:true}),loadCalendar:async id=>({today:'2026-12-01',serverTime:'2026-12-01T08:00:00',rows:[{id:id*100+1,performanceDate:'2026-12-01',sessionTime:'13:00',price:id===1?15000:20000,available:5,saleEndAt:'2026-12-01T12:00:00'}]}),money:x=>(x/100).toFixed(2),showError:e=>errors.push(e.message),hasLogin:()=>true,ensureLogin:async()=>{},openLogin:()=>logins.push('login'),openGuide(){},openSupport(){},createOrder:async data=>{sent.push(data);return {id:'Q1',status:'WAITING',amount:15000*data.quantity,refundRuleText:'规则A'};},payOrder:async id=>payments.push(id),uni:{pageScrollTo:x=>scrolls.push(x.selector),redirectTo:x=>redirects.push(x.url),navigateBack(){}},...overrides};
 const buy=mountPage('buy',mocks);
 const confirm=mountPage('confirm',mocks);
 await buy.open({id:'1'});
 await confirm.open({id:'1',quantity:'1',scheduleId:'101',month:'2026-12'});
 return {buy,confirm,f:confirm.f,sent,errors,redirects,scrolls,logins,payments,products};}
function fill(f){f.guest.value={...visitor};f.agreed.value=true;}
test('selection requires a region and confirmation requires visitor and consent',async()=>{
 const r=await setup();
 r.buy.f.goConfirm();
 assert.match(r.errors.at(-1),/票档/);
 await r.f.reserve();
 assert.equal(r.scrolls.at(-1),'#visitor-info');
 assert.ok(r.f.fieldErrors.value.name);
 r.f.guest.value={...visitor};
 await r.f.reserve();
 assert.match(r.errors.at(-1),/勾选/);
 assert.equal(r.sent.length,0);
});
test('valid visitor books the chosen slot from confirmation',async()=>{const r=await setup();fill(r.f);await r.f.reserve();assert.equal(r.sent.length,1);assert.deepEqual(JSON.parse(JSON.stringify(r.sent[0].guest)),visitor);assert.equal(r.sent[0].scheduleId,101);assert.equal(r.sent[0].pickupSuffix,'123456');assert.deepEqual(r.payments,['Q1']);assert.deepEqual(r.redirects,['/pages/ticket/order?id=Q1']);});
test('login return preserves selection and visitor without creating an order',async()=>{const r=await setup({hasLogin:()=>false});fill(r.f);await r.f.reserve();assert.deepEqual(r.logins,['login']);assert.equal(r.sent.length,0);assert.equal(r.f.guest.value.idCard,visitor.idCard);assert.equal(r.f.slot.value.id,101);});
test('duplicate taps produce one order and one payment',async()=>{const r=await setup();fill(r.f);await Promise.all([r.f.reserve(),r.f.reserve()]);assert.equal(r.sent.length,1);assert.equal(r.payments.length,1);});
test('timeout retries preserve the same request identity and normalize lowercase X',async()=>{const bodies=[];const r=await setup({createOrder:async data=>{bodies.push(data);throw Error('timeout');}});fill(r.f);r.f.guest.value.idCard=visitor.idCard.toLowerCase();await r.f.reserve();await r.f.reserve();assert.equal(bodies.length,2);assert.equal(bodies[0].requestKey,bodies[1].requestKey);assert.equal(bodies[0].guest.idCard,visitor.idCard);assert.equal(r.f.busy.value,false);assert.equal(r.redirects.length,0);});
test('quantity cannot exceed inventory or be fractional',async()=>{const r=await setup();fill(r.f);for(const n of [0,6,1.5]){r.f.quantity.value=n;await r.f.verifyQuote();assert.match(r.f.error.value,/数量/);await r.f.reserve();}assert.equal(r.sent.length,0);});
test('changed server price stops payment and opens the saved order for review',async()=>{const r=await setup({createOrder:async()=>({id:'Q2',status:'WAITING',amount:999,refundRuleText:'规则A'})});fill(r.f);await r.f.reserve();assert.equal(r.payments.length,0);assert.match(r.errors.at(-1),/价格已更新/);assert.deepEqual(r.redirects,['/pages/ticket/order?id=Q2']);});
test('changed refund policy cannot silently start payment',async()=>{const r=await setup({createOrder:async()=>({id:'Q3',status:'WAITING',amount:15000,refundRuleText:'新规则'})});fill(r.f);await r.f.reserve();assert.equal(r.payments.length,0);assert.match(r.errors.at(-1),/退票规则已更新/);});
test('guest validation rejects checksum, date and mobile errors without accepting terms automatically',()=>{assert.deepEqual(guestErrors(visitor),{});assert.ok(guestErrors({...visitor,idCard:'110105194912310021'}).idCard);assert.ok(guestErrors({...visitor,mobile:'123456'}).mobile);assert.ok(guestErrors({...visitor,name:'张三1'}).name);assert.deepEqual(normalizedGuest({...visitor,name:' 张三 ',idCard:visitor.idCard.toLowerCase()}),visitor);});
test('legacy confirmation links only redirect trusted ticket parameters',async()=>{
 const urls=[];
 const page=mountPage('confirm',{uni:{redirectTo:r=>urls.push(r.url)}});
 await page.open({id:'1',scheduleId:'101',evil:'secret'});
 assert.deepEqual(urls,['/pages/ticket/buy?id=1&scheduleId=101']);
});
