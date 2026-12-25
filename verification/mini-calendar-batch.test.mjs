import test from 'node:test';
import assert from 'node:assert/strict';
import { mountPage } from './mini-booking-page.mjs';

const products = Array.from({length: 18}, (_, i) => ({
  id:i + 1, scheduled:true, name:'桂林千古情', goodsId:7, channelId:2,
}));
const catalog = { today:'2026-12-24', products, calendarBatchSize:40 };
const calendar = ids => ({
  today:catalog.today, serverTime:'2026-12-24T09:00:00',
  rows:ids.map(productId=>({
    id: 500 + productId, productId, performanceDate:catalog.today, sessionTime:'16:00',
    price:26000 + productId, available:3, saleEndAt:'2026-12-24T15:30:00',
  })),
});

test('18 variants of the same show load in one request and keep the correct price per ID',async()=>{
  const calls = [];
  const page=mountPage('buy',{
    loadCatalog:async()=>catalog,
    loadCalendars:async(ids,month)=>{calls.push({ids,month});return calendar(ids);},
  });
  await page.open({id:'1'});
  assert.equal(page.f.error.value,'');
  assert.equal(calls.length,1);
  assert.equal(calls[0].month,'2026-12');
  assert.deepEqual([...calls[0].ids],products.map(p=>p.id));
  assert.equal(page.f.options.value.length,18);
  assert.equal(page.f.quickDates.value[0].price,26001);
  page.f.selectVariant(18);
  assert.equal(page.f.chosen.value.price,26018);
  assert.equal(page.f.chosen.value.slot.id,518);
});

test('dates and sessions exclude closed and sold out tickets when computing the minimum', async()=>{
  const page=mountPage('buy',{
    loadCatalog:async()=>catalog,
    loadCalendars:async ids=>{
      const result=calendar(ids);
      result.rows[0].available=0;
      result.rows[1].saleEndAt='2026-12-24T08:00:00';
      result.rows[2].sessionTime='19:30';
      return result;
    },
  });
  await page.open({id:'1'});
  assert.equal(page.f.quickDates.value[0].price,26003);
  assert.deepEqual([...page.f.times.value],['16:00','19:30']);
  assert.equal(page.f.options.value.length,15);
  page.f.chooseTime('19:30');
  assert.equal(page.f.chosen.value.slot.id,503);
});

test('outdated calendar cannot replace a later visit and hidden page cancels active reads',async()=>{
  let release, aborted=false, n=0;
  const page=mountPage('buy',{
    loadCatalog:async()=>catalog,
    loadCalendars:async(ids,month,scope)=>{
      if (++n>1) return calendar(ids);
      scope.pending.add(()=>{aborted=true;});
      return new Promise(resolve=>{release=resolve;});
    },
  });
  const first=page.open({id:'1'});
  await new Promise(resolve=>setImmediate(resolve));
  await page.onHide();
  assert.equal(aborted,true);
  await page.onShow();
  release(calendar([]));
  await first;
  assert.equal(page.f.slots.value.length,18);
  assert.equal(page.f.error.value,'');
});

test('old server uses a bounded queue and stops on the first unrecoverable error',async()=>{
  let inFlight=0, peak=0, count=0;
  const page=mountPage('buy',{
    loadCatalog:async()=>({...catalog,calendarBatchSize:undefined}),
    loadCalendar:async id=>{
      peak=Math.max(peak,++inFlight);
      count++;
      await new Promise(resolve=>setImmediate(resolve));
      inFlight--;
      if (id===1) throw new Error('服务暂不可用');
      return calendar([id]);
    },
  });
  await page.open({id:'1'});
  await new Promise(resolve=>setImmediate(resolve));
  assert.equal(page.f.error.value,'服务暂不可用');
  assert.equal(peak,3);
  assert.equal(count,3);
  assert.equal(page.f.slots.value.length,0);
});

test('an unrequested product cannot appear as a valid offer',async()=>{
  const page=mountPage('buy',{loadCatalog:async()=>catalog, loadCalendars:async()=>calendar([999])});
  await page.open({id:'1'});
  assert.match(page.f.error.value,/刷新/);
  assert.equal(page.f.slots.value.length,0);
});
