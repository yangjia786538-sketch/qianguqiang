// Run against the compiled MP-WEIXIN output, without a device or network.
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const vm = require('node:vm');
const root = path.resolve(process.argv[2]);
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
const template = read('pages/ticket/login.wxml');
assert.doesNotMatch(template, /腾讯|微信|WeChat/i);
const phone = template.match(/<button wx:if="{{(\w+)}}"[^>]*open-type="getPhoneNumber"[^>]*>手机号快捷登录<\/button>/);
assert.ok(phone);
assert.equal(template.match(/getPhoneNumber/g).length, 1);
assert.match(template, /<button wx:else [^>]*bindtap="{{\w+}}"[^>]*>手机号快捷登录/);
const handler = name => template.match(new RegExp(name + '="{{(\\w+)}}"'))[1];
let login, show;
const vendor = {
  ref: value => ({ value }), onLoad: fn => fn({}), onShow:fn=>{show=fn;}, _export_sfc: page => page,
  e: Object.assign, o: fn => fn, p: props => props, t: String, unref: value => value,
};
const config = { ticketConfig: { apiBaseUrl: 'https://test.invalid', tenantId: 1 }, currentAppid: () => 'app' };
const api = {};
const modules = name => {
  if (name.endsWith('vendor.js')) return vendor;
  if (name.endsWith('config.js')) return config;
  if (name.endsWith('api.js')) return api;
  if (name.endsWith('presentation.js')) return { orderTabs: [] };
  throw new Error('Unexpected import ' + name);
};
vm.runInNewContext(read('ticket/api.js'), { require: modules, exports: api });
vm.runInNewContext(read('pages/ticket/login.js'), { require: modules, wx: { createPage: page => { login = page; } } });
const requests = [];
let stored, back = 0, bound = false;
vendor.index = {
  login: options => options.success({ code: 'login-code' }),
  getStorageSync: () => stored,
  setStorageSync: (_, token) => { stored = token; },
  request: options => {
    if (options.url.endsWith('/agreement')) {
      assert.equal(options.data.appid, 'app');
      return options.success({statusCode:200,data:{code:0,data:{version:2,content:{terms:'T',privacy:'P'}}}});
    }
    assert.equal(options.data.accepted,true);
    assert.equal(options.data.agreementVersion,2);
    requests.push(options.url.split('/ticket/')[1]);
    assert.equal(stored, undefined);
    if (options.url.endsWith('/login')) {
      assert.equal(options.data.code, 'login-code');
      return options.success({ statusCode: 200, data: { code: 0, data: { accessToken: 'temporary', appid: 'app' } } });
    }
    assert.equal(options.header.Authorization, 'Bearer temporary');
    assert.equal(options.data.code, 'phone-code');
    options.success({ statusCode: 200, data: { code: 0, data: { phoneBound: bound } } });
  },
  showToast: () => {}, navigateBack: () => { back++; },
};
(async () => {
  const render = login.setup({});
  await show();
  const toggle = selected => render()[handler('bindchange')]({ detail: { value: selected ? ['accepted'] : [] } });
  const event = { detail: { errMsg: 'getPhoneNumber:ok', code: 'phone-code' } };
  assert.equal(render()[phone[1]], false);
  toggle(true);
  assert.equal(render()[phone[1]], true);
  const callback = render()[handler('bindgetphonenumber')];
  toggle(false);
  assert.equal(render()[phone[1]], false);
  await callback(event);
  assert.deepEqual(requests, []);
  toggle(true);
  await callback(event);
  assert.equal(api.hasLogin(), false);
  assert.equal(back, 0);
  bound = true;
  await callback(event);
  assert.deepEqual(requests, ['login', 'phone/bind', 'login', 'phone/bind']);
  assert.equal(stored, 'temporary');
  assert.equal(back, 1);
  console.log('PASS compiled login consent, withdrawal, failed bind, retry and session persistence');
})().catch(error => { console.error(error); process.exitCode = 1; });
