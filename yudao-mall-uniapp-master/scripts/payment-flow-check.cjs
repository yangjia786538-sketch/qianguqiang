const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const source = fs.readFileSync('ticket/api.js', 'utf8').replace(/^import [^\n]*\n/, '').replace(/export /g, '') + '\n globalThis.payOrder = payOrder;';
async function check(name, responses, payment, expected) {
  let submissions = 0, loading = 0;
  const context = { ticketConfig: {apiBaseUrl: '', tenantId: 1}, currentAppid: () => 'test', setTimeout: fn => { fn(); }, uni: {
    getStorageSync: () => 'test', showLoading: () => loading++, hideLoading: () => loading--,
    showModal: opts => { assert.ok([...opts.confirmText].length <= 4, '微信弹窗确认按钮最多四个字符'); opts.success({confirm: payment !== 'cancelModal'}); },
    requestPayment: opts => payment === 'cancel' ? opts.fail({errMsg: 'requestPayment:fail cancel'}) : payment === 'error' ? opts.fail({errMsg:'requestPayment:fail network'}) : opts.success({}),
    request: opts => { if(opts.url.includes('/order/pay')) submissions++; const response=responses.shift(); if(response instanceof Error) opts.fail(response); else opts.success({statusCode:200,data:{code:0,data:response}}); }
  }};
  vm.createContext(context); vm.runInContext(source, context);
  try { const result=await context.payOrder('id'); assert.equal(result.pending, expected.pending); assert.equal(result.order?.status, expected.status); assert.equal(expected.cancelled, undefined); }
  catch(error) { if(!expected.cancelled) throw error; assert.match(error.message,/已取消/); }
  assert.equal(submissions, expected.submissions); assert.equal(loading,0); assert.equal(responses.length,0); console.log('PASS '+name);
}
const waiting={status:'WAITING'}, paid={status:'PAID'}, wx={status:0,displayContent:JSON.stringify({timeStamp:'1',nonceStr:'x',package:'x',signType:'RSA',paySign:'x'})};
(async()=>{
 await check('模拟支付等待业务订单确认', [{...waiting,simulatedPayment:true},{simulated:true,status:10},waiting,paid], 'ok', {pending:false,status:'PAID',submissions:1});
 await check('微信回调成功不等于订单已支付', [waiting,wx,waiting,waiting,waiting,waiting], 'ok', {pending:true,status:'WAITING',submissions:1});
 await check('微信后台延迟后确认成功', [waiting,wx,waiting,paid], 'ok', {pending:false,status:'PAID',submissions:1});
 await check('用户取消不显示成功', [waiting,wx], 'cancel', {cancelled:true,submissions:1});
 await check('取消模拟支付不请求扣款', [{...waiting,simulatedPayment:true}], 'cancelModal', {cancelled:true,submissions:0});
 await check('支付网络错误后仍核对后台', [waiting,wx,paid], 'error', {pending:false,status:'PAID',submissions:1});
 await check('提交超时且查单失败保留确认中', [waiting,new Error('timeout'),...Array.from({length:4},()=>new Error('network'))], 'ok', {pending:true,status:undefined,submissions:1});
 await check('已支付订单不再发起支付', [paid], 'ok', {pending:false,status:'PAID',submissions:0});
})().catch(error=>{console.error(error);process.exitCode=1;});
