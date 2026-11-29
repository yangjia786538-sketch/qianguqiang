import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
function scriptFor(page) {
  const component = fs.readFileSync(new URL(`../yudao-mall-uniapp-master/pages/ticket/${page}.vue`, import.meta.url), 'utf8');
  return component.match(/<script setup>([\s\S]*?)<\/script>/)[1].replace(/^import .*;\r?\n/gm, '');
}
function setup(overrides = {}, params = {}) {
  const calls = [], toasts = [], navigation = [];
  let load;
  const context = vm.createContext({
    ref: value => ({ value }), onLoad: handler => { load = handler; },
    orderTabs: ['ALL', 'WAITING', 'READY', 'PICKED', 'CLOSED'].map(key => ({ key })), openGuide: () => {},
    bindWechatPhone: async code => { calls.push(code); return { phoneBound: true, mobileMasked: '138****8000' }; },
    uni: {
      showToast: value => toasts.push(value), navigateBack: () => navigation.push('back'),
      redirectTo: value => navigation.push(value.url), switchTab: value => navigation.push(value.url),
    }, ...overrides,
  });
  vm.runInContext(scriptFor('login') + '\nglobalThis.form={authorizePhone,busy,finished,errorMessage};', context);
  load(params);
  return { form: context.form, calls, toasts, navigation };
}
const granted = { detail: { errMsg: 'getPhoneNumber:ok', code: 'phone-code' } };
test('declining phone authorization stays on login page without a phone request', async () => {
  const { form, calls, toasts, navigation } = setup();
  await form.authorizePhone({ detail: { errMsg: 'getPhoneNumber:fail user deny' } });
  assert.equal(calls.length, 0); assert.equal(toasts.length, 0); assert.equal(navigation.length, 0);
  assert.equal(form.finished.value, false); assert.equal(form.busy.value, false);
  assert.match(form.errorMessage.value, /未完成授权/);
});
test('successful phone login returns to the previous page without depending on order loading', async () => {
  const { form, calls, toasts, navigation } = setup();
  await form.authorizePhone(granted);
  assert.deepEqual(calls, ['phone-code']); assert.deepEqual(navigation, ['back']);
  assert.equal(toasts[0].title, '登录成功'); assert.equal(form.finished.value, true);
  assert.equal(form.busy.value, false);
});
test('exchange failure remains retryable and never reports login success', async () => {
  let attempts = 0;
  const { form, toasts, navigation } = setup({ bindWechatPhone: async () => {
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
  const { form } = setup({ bindWechatPhone: () => { count++; return new Promise(resolve => { finish = resolve; }); } });
  const first = form.authorizePhone(granted);
  await form.authorizePhone(granted);
  assert.equal(count, 1); finish({ phoneBound: true }); await first;
  await form.authorizePhone(granted);
  assert.equal(count, 1); assert.equal(form.busy.value, false);
});
test('an incomplete server response cannot finish authorization', async () => {
  const { form, toasts, navigation } = setup({ bindWechatPhone: async () => ({ phoneBound: false }) });
  await form.authorizePhone(granted);
  assert.equal(form.finished.value, false); assert.equal(toasts.length, 0); assert.equal(navigation.length, 0);
});
test('an order shortcut resumes its selected category only after successful authorization', async () => {
  const { form, navigation } = setup({}, { state: 'READY' });
  await form.authorizePhone(granted);
  assert.deepEqual(navigation, ['/pages/ticket/orders?state=READY']);
});
test('a login URL cannot redirect to an arbitrary destination', async () => {
  const { form, navigation } = setup({}, { state: 'https://example.test' });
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
  context.form.login(); context.form.showOrders('READY');
  assert.deepEqual(navigation, ['login', 'READY']);
});
