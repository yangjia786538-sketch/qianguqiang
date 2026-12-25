import test from 'node:test';
import assert from 'node:assert/strict';
import { mountPage } from './mini-booking-page.mjs';

function example() {
  const data = {
    ticket: {id:37, goodsId:4, name:'演出', scheduled:true, description:'须知', refundPolicy:{text:'规则'}},
    slot: {id:501, performanceDate:'2026-12-15', sessionTime:'16:00', price:26000, available:5, saleEndAt:'2026-12-15T16:00'},
    orders:[], paid:[], notices:[], stops:0,
  };
  const today = '2026-12-14';
  const mocks = {
    uni: {
      setStorageSync: (_, draft) => { data.draft = JSON.parse(JSON.stringify(draft)); },
      getStorageSync: () => data.draft,
      removeStorageSync: () => {data.draft = null;},
      navigateTo: r => {data.route = Object.fromEntries(new URLSearchParams(r.url.split('?')[1]));},
      redirectTo: r => {data.redirect = r.url;},
      stopPullDownRefresh: () => data.stops++,
    },
    hasLogin: () => true,
    loadCatalog: async () => ({today, products:[structuredClone(data.ticket)]}),
    loadCalendar: async () => {
      if (data.offline) throw Error('网络故障');
      return {today,serverTime:'2026-12-14T12:00',rows:[{...data.slot}]};
    },
    showError: e => data.notices.push(e.message),
    createOrder: async order => {
      data.orders.push(order);
      return {id:42,amount:data.slot.price * order.quantity,refundRuleText:'规则',status:'WAITING'};
    },
    payOrder: async id => data.paid.push(id),
  };
  return {data,buy:mountPage('buy',mocks),confirm:mountPage('confirm',mocks)};
}

async function checkout() {
  const {data,buy,confirm}=example();
  await buy.open({id:'37'});
  buy.f.changeQuantity(1);
  buy.f.goConfirm();
  await buy.onHide();
  await confirm.open(data.route);
  confirm.f.guest.value={name:'张三',mobile:'13800123456',idCard:'11010519491231002X'};
  confirm.f.toggleAgreement();
  return {data,buy,confirm,f:confirm.f};
}

test('returning and polling keep the selected slot and count until stock is insufficient',async()=>{
  const {data,buy}=example();
  await buy.open({id:'37'});
  buy.f.changeQuantity(1);
  await buy.onHide();
  assert.equal(buy.timers.size,0);
  data.slot.price=28000;
  await buy.onShow();
  await buy.onShow();
  assert.equal(buy.timers.size,1);
  assert.equal(buy.f.total.value,56000);
  assert.equal(buy.f.chosen.value.slot.id,501);
  assert.match(data.notices.at(-1),/票价/);
  data.slot.available=1;
  await [...buy.timers.keys()][0]();
  assert.equal(buy.f.chosen.value,undefined);
  assert.match(data.notices.at(-1),/余票/);
  await buy.onUnload();
  assert.equal(buy.timers.size,0);
});

test('confirmation replaces an outdated draft and does not rely on its stock',async()=>{
  const {data,buy,confirm}=example();
  await buy.open({id:'37'});
  buy.f.goConfirm();
  data.slot.price=28000;
  await confirm.open(data.route);
  assert.equal(confirm.f.unitPrice.value,28000);
  assert.match(confirm.f.quoteNotice.value,/280/);
  assert.equal(confirm.f.agreed.value,false);
  data.slot.available=0;
  await confirm.onPullDownRefresh();
  assert.equal(data.stops,1);
  assert.match(confirm.f.error.value,/不可订/);
});

test('price changes just before submission require another explicit agreement',async()=>{
  const {data,f}=await checkout();
  data.slot.price=28000;
  await f.reserve();
  assert.equal(f.total.value,56000);
  assert.equal(f.agreed.value,false);
  assert.equal(f.guest.value.name,'张三');
  await f.reserve();
  assert.equal(data.orders.length,0);
  assert.equal(data.paid.length,0);
  f.toggleAgreement();
  await Promise.all([f.reserve(),f.reserve()]);
  assert.equal(data.orders.length,1);
  assert.equal(data.orders[0].scheduleId,501);
  assert.deepEqual(data.paid,[42]);
});

test('network failure, new terms and expired sales block checkout',async()=>{
  const {data,f,confirm}=await checkout();
  data.offline=true;
  await f.reserve();
  assert.match(f.error.value,/网络/);
  data.offline=false;
  await confirm.onShow();
  f.toggleAgreement();
  data.ticket.description='变更后的须知';
  await f.reserve();
  assert.equal(f.agreed.value,false);
  assert.match(f.quoteNotice.value,/购票信息/);
  f.toggleAgreement();
  data.slot.saleEndAt='2026-12-14T12:00';
  await f.reserve();
  assert.match(f.error.value,/不可订/);
  assert.equal(data.orders.length,0);
});

test('leaving during a preflight check cancels order creation',async()=>{
  const {data,f,confirm}=await checkout();
  const pending=f.reserve();
  await confirm.onHide();
  await pending;
  assert.equal(data.orders.length,0);
  assert.equal(confirm.timers.size,0);
});
