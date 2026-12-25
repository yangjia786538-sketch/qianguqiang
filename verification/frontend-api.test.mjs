import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';

let appid = 'wx1111111111111111';
globalThis.__qgqConfig = { ticketConfig: { apiBaseUrl: 'https://example.test/app-api/', tenantId: '1' }, currentAppid: () => appid };
let sent = []; let queue = []; let logins = 0; let payment; let confirmSimulation = true;
const storage = new Map();
const storageKey = (value = appid) => `qgq_token_v2_${globalThis.__qgqConfig.ticketConfig.apiBaseUrl.replace(/\/$/, '')}_${globalThis.__qgqConfig.ticketConfig.tenantId}_${value}`;
globalThis.uni = {
  showLoading: () => {}, hideLoading: () => {},
  getStorageSync: k => storage.get(k), setStorageSync: (k, v) => storage.set(k, v), removeStorageSync: k => storage.delete(k),
  request: options => { sent.push(options); const next = queue.shift(); if (next === 'timeout') options.fail({}); else options.success(next || { statusCode: 200, data: { code: 0, data: {} } }); },
  login: options => { logins++; setTimeout(() => options.success({ code: 'one-time-code' }), 0); },
  requestPayment: options => { payment = options; options.success({}); },
  showModal: options => options.success({ confirm: confirmSimulation }),
};
let source = fs.readFileSync(new URL('../yudao-mall-uniapp-master/ticket/api.js', import.meta.url), 'utf8');
source = source.replace("import { ticketConfig, currentAppid } from './config';", 'const { ticketConfig, currentAppid } = globalThis.__qgqConfig;')
  .replace(/\s*\/\/ #ifndef MP-WEIXIN[\s\S]*?\/\/ #endif/g, '');
const api = await import('data:text/javascript;base64,' + Buffer.from(source).toString('base64'));
const ok = data => ({ statusCode: 200, data: { code: 0, data } });

test('public agreement fetch uses the active AppID without logging in', async () => {
  queue = [ok({version:0, content:{terms:'one',privacy:'two'}}),ok({version:1,content:{terms:'incomplete'}})];
  assert.equal((await api.loadAgreement()).version, 0);
  assert.equal(sent.at(-1).data.appid, appid);
  assert.equal(sent.at(-1).header.Authorization, undefined);
  await assert.rejects(api.loadAgreement(), /协议/);
  assert.equal(logins, 0);
});
test('explicit phone login saves tokens separately per AppID', async () => {
  queue = [ok({ accessToken: 'token-A' }),ok({phoneBound:true})];
  await api.bindWechatPhone('phone-A',0);
  assert.equal(logins, 1); assert.equal(storage.get(storageKey('wx1111111111111111')), 'token-A');
  assert.equal(sent.at(-1).data.appid, appid); assert.equal(sent.at(-2).data.code, 'one-time-code');
  appid = 'wx2222222222222222'; queue = [ok({ accessToken: 'token-B' }),ok({phoneBound:true})]; await api.bindWechatPhone('phone-B',1);
  assert.equal(logins, 2); assert.equal(storage.get(storageKey('wx2222222222222222')), 'token-B');
});
test('order request uses the current app identity and preserves the idempotency key', async () => {
  queue = [ok({ id: 'QGQ1' })];
  await api.createOrder({ productId: 3, quantity: 2, requestKey: 'request_1234567890', pickupType: 'ID', pickupSuffix: '12345X' });
  const r = sent.at(-1);
  assert.equal(r.url, 'https://example.test/app-api/ticket/order/create');
  assert.equal(r.header.Authorization, 'Bearer token-B'); assert.equal(r.header['tenant-id'], '1');
  assert.equal(r.data.appid, appid); assert.equal(r.data.requestKey, 'request_1234567890');
  assert.equal(r.data.pickupSuffix, '12345X'); assert.equal(r.data.price, undefined);
});
test('401 clears only the current AppID token and does not silently repeat a purchase', async () => {
  queue = [{ statusCode: 200, data: { code: 401, msg: 'expired' } }];
  const before = sent.length;
  await assert.rejects(api.createOrder({ requestKey: 'request_1234567890' }), /登录已过期/);
  assert.equal(sent.length, before + 1); assert.equal(storage.get(storageKey('wx2222222222222222')), undefined);
  assert.equal(storage.get(storageKey('wx1111111111111111')), 'token-A');
});
test('payment maps upstream packageValue and never changes local business status', async () => {
  queue = [ok({ status: 'WAITING', simulatedPayment: false }), ok({ status: 0, displayContent: JSON.stringify({ timeStamp: '123', nonceStr: 'nonce', packageValue: 'prepay_id=test', signType: 'RSA', paySign: 'signature' }) }), ok({ status: 'PAID' })];
  await api.payOrder('QGQ-order');
  assert.equal(payment.package, 'prepay_id=test'); assert.equal(payment.signType, 'RSA');
  assert.ok(sent.some(req => req.method === 'POST' && req.url.includes('/order/pay')));
  assert.equal([...storage.keys()].some(k => k.includes('PAID')), false);
});
test('network errors are surfaced instead of treated as success', async () => {
  sent = [];
  queue = ['timeout','timeout','timeout']; await assert.rejects(api.loadCatalog(), /网络连接失败/);
  assert.equal(sent.length, 3);
});
test('a failed read may recover but orders, payment and business errors are never replayed', async () => {
  sent = [];
  queue = ['timeout',ok({ products: [] })];
  assert.deepEqual((await api.loadCatalog()).products, []);
  assert.equal(sent.length, 2);
  queue = ['timeout','timeout',{statusCode:200,data:{code:400,msg:'已下架'}}];
  await assert.rejects(api.createOrder({productId:1}), /网络/);
  await assert.rejects(api.submitOrder(1), /网络/);
  await assert.rejects(api.loadCatalog(), /已下架/);
  assert.equal(sent.length, 5);
});
test('last list is per-app, only for display, and invalidated on business error', async () => {
  const prev = appid;
  queue = [ok({products:[{id:1}],channel:{appid},supports:[{name:'support'}]}),{statusCode:200,data:{code:400,msg:'已禁用'}}];
  await api.loadCatalog();
  assert.equal(api.recentCatalog().products.length,1);
  assert.equal(api.recentCatalog().supports,undefined);
  appid = 'wx3333333333333333';
  assert.equal(api.recentCatalog(),null);
  appid = prev;
  await assert.rejects(api.loadCatalog(),/已禁用/);
  assert.equal(api.recentCatalog(),null);
});
test('batch calendar uses active app and comma separated IDs', async () => {
  queue = [ok({rows:[]})];
  await api.loadCalendars([12,15], '2026-12');
  assert.deepEqual(sent.at(-1).data,{appid, productIds:'12,15',month:'2026-12'});
  assert.match(sent.at(-1).url,/\/ticket\/calendars$/);
});
test('configuration errors do not retry or leak error details and leaving cancels pending reads', async () => {
  const request = uni.request;
  let aborted = false;
  const logs = [];
  globalThis.wx = {getRealtimeLogManager:()=>({warn:(...args)=>logs.push(args)})};
  try {
    uni.request = r => r.fail({errMsg:'request:fail url not in domain list secret'});
    await assert.rejects(api.loadCatalog(), /域名/);
    assert.equal(logs.length,1);
    assert.doesNotMatch(JSON.stringify(logs),/secret/);
    const scope = {pending:new Set()};
    uni.request = r => ({abort(){aborted=true; r.fail({errMsg:'abort'});}});
    const pending = api.loadCatalog(scope);
    for (const cancel of scope.pending) cancel();
    await assert.rejects(pending,/取消/);
    assert.equal(aborted,true);
    assert.equal(scope.pending.size,0);
    assert.equal(logs.length,1);
  } finally { uni.request=request; delete globalThis.wx; }
});
test('simulation requires confirmation and never invokes WeChat payment or stores a fake paid status', async () => {
  payment = undefined; confirmSimulation = true;
  queue = [ok({ status: 'WAITING', simulatedPayment: true, amount: 12345 }), ok({ status: 10, simulated: true }), ok({ status: 'PAID' })];
  await api.payOrder('TEST-1');
  assert.equal(payment, undefined);
  assert.ok(sent.some(req => req.method === 'POST' && req.url.includes('/order/pay')));
  assert.equal([...storage.keys()].some(k => k.includes('PAID')), false);
  const before = sent.length;
  confirmSimulation = false;
  queue = [ok({ status: 'WAITING', simulatedPayment: true, amount: 12345 })];
  await assert.rejects(api.payOrder('TEST-2'), /已取消模拟支付/);
  assert.equal(sent.length, before + 1, 'cancelled confirmation must not submit payment');
  confirmSimulation = true;
});

test('phone authorization exchanges a distinct phone code only after identity login', async () => {
  appid = 'wx3333333333333333';
  queue = [ok({ accessToken: 'token-C', appid }), ok({ appid, phoneBound: true, mobileMasked: '138****8000' })];
  const result = await api.bindWechatPhone('phone-authorization-code', 2);
  assert.equal(result.phoneBound, true);
  const [login, bind] = sent.slice(-2);
  assert.equal(login.data.code, 'one-time-code');
  assert.equal(bind.data.code, 'phone-authorization-code');
  assert.equal(bind.url, 'https://example.test/app-api/ticket/phone/bind');
  assert.equal(bind.header.Authorization, 'Bearer token-C');
  assert.deepEqual(bind.data, { appid, code: 'phone-authorization-code', agreementVersion: 2, accepted: true });
  assert.equal(login.data.agreementVersion, 2);
  assert.equal(login.data.accepted, true);
  await assert.rejects(api.bindWechatPhone('code'), /协议/);
  const before = sent.length;
  await assert.rejects(api.bindWechatPhone(''), /请先授权/);
  assert.equal(sent.length, before, 'cancelled authorization never submits a phone request');
});

test('an expired request clears its own AppID token when the active app has changed', async () => {
  const priorRequest = uni.request;
  let callback;
  uni.request = options => { callback = options.success; };
  appid = 'wx3333333333333333';
  storage.set(storageKey('wx4444444444444444'), 'token-D');
  const result = api.loadProfile();
  appid = 'wx4444444444444444';
  callback({ statusCode: 401 });
  await assert.rejects(result, /登录已过期/);
  assert.equal(storage.get(storageKey('wx3333333333333333')), undefined);
  assert.equal(storage.get(storageKey('wx4444444444444444')), 'token-D');
  uni.request = priorRequest;
});

test('refund progress uses current app token and does not offer customer applications', async () => {
  const active = appid; storage.set(storageKey(active), 'refund-test-token'); queue = [ok({ canApply: false })];
  await api.loadRefund('QGQ1'); const req = sent.at(-1);
  assert.equal(req.data.appid, active); assert.equal(req.header.Authorization, 'Bearer refund-test-token');
  assert.deepEqual(req.data, { appid: active, orderId: 'QGQ1' });
  assert.equal(api.applyRefund, undefined);
});
test('refund status never shows pending review as ready for pickup', () => {
  assert.equal(api.statusText({status:'PAID',refundStatus:'APPLIED'}),'客服处理中');
  assert.equal(api.statusText({status:'PAID',refundStatus:'PROCESSING'}),'退款处理中');
  assert.equal(api.statusText({status:'REFUNDED',refundStatus:'SUCCESS'}),'已退款');
});

test('paid and completed labels are independent from physical pickup records', () => {
  assert.equal(api.statusText({ status:'PAID', refundStatus:'NONE', pickedUp:false }),'已付款');
  assert.equal(api.statusText({ status:'PAID', refundStatus:'NONE', pickedUp:true }),'已付款');
  assert.equal(api.statusText({ status:'PAID', refundStatus:'NONE', pickedUp:false, displayState:'COMPLETED' }),'已完成');
  assert.equal(api.statusText({ status:'PAID', refundStatus:'REJECTED', displayState:'COMPLETED' }),'已完成');
});
test('completed orders open details while future paid orders retain their pickup information', () => {
  const live={status:'PAID',refundStatus:'NONE',pickedUp:false,displayState:'PAID'};
  assert.equal(api.canShowPickup(live),true); assert.equal(api.orderActionText(live),'查看取票信息');
  const ended={...live,displayState:'COMPLETED'};
  assert.equal(api.canShowPickup(ended),false); assert.equal(api.orderActionText(ended),'查看详情');
  assert.equal(api.orderActionText({status:'WAITING'}),'继续付款');
});
test('refund progress keeps priority and blocks the pickup credential', () => {
  for(const refundStatus of ['APPLIED','PROCESSING','SUCCESS','FAILED']){
    const order={status:'PAID',refundStatus,displayState:'PAID'};
    assert.equal(api.canShowPickup(order),false);assert.equal(api.orderActionText(order),'查看退款');
    assert.equal(api.statusText(order),api.refundLabels[refundStatus]);
  }
});

test('changing backend or tenant ignores previous login state and never forwards its token', async () => {
  const config = globalThis.__qgqConfig.ticketConfig;
  const previous = { appid, apiBaseUrl: config.apiBaseUrl, tenantId: config.tenantId };
  try {
    appid = 'wx6666666666666666';
    storage.set('qgq_token_' + appid, 'legacy-token');
    assert.equal(api.hasLogin(), false, 'legacy tokens cannot authenticate to a newly configured backend');
    const originalKey = storageKey(); storage.set(originalKey, 'original-server-token');
    assert.equal(api.hasLogin(), true);
    config.apiBaseUrl = 'https://new.example.test/app-api';
    assert.equal(api.hasLogin(), false);
    queue = [ok({})]; await api.loadProfile();
    assert.equal(sent.at(-1).url, 'https://new.example.test/app-api/ticket/profile');
    assert.equal(sent.at(-1).header.Authorization, 'Bearer ');
    queue = [ok({ accessToken: 'new-server-token', appid }),ok({phoneBound:true})]; await api.bindWechatPhone('phone-new',0);
    assert.equal(api.hasLogin(), true); assert.equal(storage.get(originalKey), 'original-server-token');
    const newServerKey = storageKey(); config.tenantId = '2'; assert.equal(api.hasLogin(), false);
    config.tenantId = '1'; api.logout();
    assert.equal(storage.get(newServerKey), undefined); assert.equal(storage.get(originalKey), 'original-server-token');
  } finally {
    appid = previous.appid; config.apiBaseUrl = previous.apiBaseUrl; config.tenantId = previous.tenantId;
  }
});
