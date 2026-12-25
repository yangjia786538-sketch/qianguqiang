import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
function scriptFor(page) {
  const component = fs.readFileSync(new URL(`../yudao-mall-uniapp-master/pages/ticket/${page}.vue`, import.meta.url), 'utf8');
  return component.match(/<script setup>([\s\S]*?)<\/script>/)[1].replace(/^import [^;]+;\r?\n/gm, '');
}
async function setup(overrides = {}, params = {}) {
  const calls = [], toasts = [], navigation = [];
  let load, show;
  const context = vm.createContext({
    ref: value => ({ value }), onLoad: handler => { load = handler; }, onShow: fn => {show=fn;}, loadAgreement: async () => ({ version: 1 }),
    orderTabs: ['ALL', 'WAITING', 'PAID', 'COMPLETED', 'REFUND', 'CLOSED'].map(key => ({ key })), openGuide: () => {},
    bindWechatPhone: async code => { calls.push(code); return { phoneBound: true, mobileMasked: '138****8000' }; },
    uni: {
      showToast: value => toasts.push(value), navigateBack: () => navigation.push('back'),
      redirectTo: value => navigation.push(value.url), switchTab: value => navigation.push(value.url),
    }, ...overrides,
  });
  vm.runInContext(scriptFor('login') + '\nglobalThis.form={authorizePhone,busy,finished,errorMessage,agreed,changeAgreement,requireAgreement,skipLogin};', context);
  load(params);
  await show();
  return { form: context.form, calls, toasts, navigation, show };
}
const granted = { detail: { errMsg: 'getPhoneNumber:ok', code: 'phone-code' } };
const accept = { detail: { value: ['accepted'] } };
async function afterConsent(...args) {
  const result = await setup(...args);
  result.form.changeAgreement(accept);
  return result;
}
test('consent starts empty, cannot be inferred from a tap or callback and can be withdrawn', async () => {
  const { form, calls, navigation } = await setup();
  assert.equal(form.agreed.value, false);
  form.requireAgreement();
  assert.match(form.errorMessage.value, /用户服务协议.*隐私政策/);
  assert.equal(form.agreed.value, false);
  await form.authorizePhone(granted);
  form.changeAgreement(accept);
  assert.equal(form.errorMessage.value, '');
  form.changeAgreement({ detail: { value: [] } });
  await form.authorizePhone(granted);
  assert.deepEqual(calls, []);
  assert.equal(form.finished.value, false);
  form.skipLogin();
  assert.deepEqual(navigation, ['back']);
  assert.equal((await setup()).form.agreed.value, false);
});
test('both documents load independently and reading them does not require login', async () => {
  let show;
  for (const [section, title] of [['terms', '用户服务协议'], ['privacy', '隐私政策']]) {
    const context = vm.createContext({
      ref: value => ({ value }), computed: getter => ({ get value() { return getter(); } }),
      onShow: fn=>{show=fn;}, loadAgreement: async()=>({version: 4,content:{terms:'terms copy',privacy:'privacy copy'}}),
      onLoad: handler => handler({ section }), uni: { setNavigationBarTitle: opts => assert.equal(opts.title, title) },
    });
    vm.runInContext(scriptFor('guide') + '\nglobalThis.page=selected.value;globalThis.html=documentHtml;', context);
    assert.equal(context.page.title, title);
    await show();
    assert.equal(context.html.value,section+' copy');
  }
});
test('declining phone authorization stays on login page without a phone request', async () => {
  const { form, calls, toasts, navigation } = await afterConsent();
  await form.authorizePhone({ detail: { errMsg: 'getPhoneNumber:fail user deny' } });
  assert.equal(calls.length, 0); assert.equal(toasts.length, 0); assert.equal(navigation.length, 0);
  assert.equal(form.finished.value, false); assert.equal(form.busy.value, false);
  assert.match(form.errorMessage.value, /未完成授权/);
});
test('successful phone login returns to the previous page without depending on order loading', async () => {
  const { form, calls, toasts, navigation } = await afterConsent();
  await form.authorizePhone(granted);
  assert.deepEqual(calls, ['phone-code']); assert.deepEqual(navigation, ['back']);
  assert.equal(toasts[0].title, '登录成功'); assert.equal(form.finished.value, true);
  assert.equal(form.busy.value, false);
});
test('exchange failure remains retryable and never reports login success', async () => {
  let attempts = 0;
  const { form, toasts, navigation } = await afterConsent({ bindWechatPhone: async () => {
    if (++attempts === 1) throw new Error('授权码已失效');
    return { phoneBound: true };
  } });
  await form.authorizePhone(granted);
  assert.equal(toasts.length, 0); assert.equal(navigation.length, 0);
  assert.equal(form.errorMessage.value, '授权码已失效'); assert.equal(form.busy.value, false);
  await form.authorizePhone(granted);
  assert.equal(form.finished.value, true); assert.equal(form.errorMessage.value, '');
});
test('duplicate events are ignored during exchange and after login success', async () => {
  let finish; let count = 0;
  const { form } = await afterConsent({ bindWechatPhone: () => { count++; return new Promise(resolve => { finish = resolve; }); } });
  const first = form.authorizePhone(granted);
  await form.authorizePhone(granted);
  assert.equal(count, 1); finish({ phoneBound: true }); await first;
  await form.authorizePhone(granted);
  assert.equal(count, 1); assert.equal(form.busy.value, false);
});
test('an incomplete server response cannot finish authorization', async () => {
  const { form, toasts, navigation } = await afterConsent({ bindWechatPhone: async () => ({ phoneBound: false }) });
  await form.authorizePhone(granted);
  assert.equal(form.finished.value, false); assert.equal(toasts.length, 0); assert.equal(navigation.length, 0);
});
test('an order shortcut resumes its selected category only after successful authorization', async () => {
  const { form, navigation } = await afterConsent({}, { state: 'PAID' });
  await form.authorizePhone(granted);
  assert.deepEqual(navigation, ['/pages/ticket/orders?state=PAID']);
});
test('a login URL cannot redirect to an arbitrary destination', async () => {
  const { form, navigation } = await afterConsent({}, { state: 'https://example.test' });
  await form.authorizePhone(granted);
  assert.deepEqual(navigation, ['back']);
});
test('mine login and logged-out order shortcuts navigate without silent login', () => {
  const navigation = [];
  const context = vm.createContext({
    ref: value => ({ value }), computed: fn => ({ get value() { return fn(); } }), onShow: () => {}, onPullDownRefresh: () => {},
    hasLogin: () => false, openLogin: state => navigation.push(state || 'login'),
    openOrders: () => { throw new Error('must authorize before opening orders'); },
  });
  vm.runInContext(scriptFor('mine') + '\nglobalThis.form={login,showOrders};', context);
  context.form.login(); context.form.showOrders('PAID');
  assert.deepEqual(navigation, ['login', 'PAID']);
});
test('a deep link to a private order prompts for login without a silent session', async () => {
  let show;
  const context = vm.createContext({
    ref: value => ({ value }), computed: getter => ({ get value() { return getter(); } }),
    onLoad: handler => handler({ id: 'demo' }), onShow: handler => { show = handler; },
    hasLogin: () => false,
  });
  vm.runInContext(scriptFor('order') + '\nglobalThis.page={needsLogin,error};', context);
  await show();
  assert.equal(context.page.needsLogin.value, true);
  assert.equal(context.page.error.value, '');
});

test('version changes clear selection and failed loads cannot authorize', async()=>{
  let version=2;
  const {form,calls,show}=await afterConsent({loadAgreement:async()=>{if(!version) throw Error('offline');return {version}}});
  await show();
  assert.equal(form.agreed.value,true);
  version=3;
  await show();
  assert.equal(form.agreed.value,false);
  form.changeAgreement(accept);
  version=null;
  await show();
  form.changeAgreement(accept);
  await form.authorizePhone(granted);
  assert.equal(form.agreed.value,false);
  assert.deepEqual(calls,[]);
});
test('stale version returned during authorization requires a fresh opt in',async()=>{
  const {form}=await afterConsent({bindWechatPhone:async()=>{throw Error('协议版本已更新')}});
  await form.authorizePhone(granted);
  assert.equal(form.agreed.value,false);
  assert.equal(form.finished.value,false);
});
