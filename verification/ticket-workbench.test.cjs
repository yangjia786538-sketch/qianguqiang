const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const vm = require('node:vm')
const root = path.resolve(__dirname, '..')
const ts = require(path.join(root, 'yudao-ui-admin-vue3-master/node_modules/typescript'))
const source = fs.readFileSync(path.join(root, 'yudao-ui-admin-vue3-master/src/views/ticket/index.vue'), 'utf8')
const script = source.match(/<script setup lang="ts">([\s\S]*?)<\/script>/)[1].replace(/^import .*\r?\n/gm, '')
const code = ts.transpileModule(script, { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText
const app = (id) => ({ id, name: 'App ' + id, appid: 'wx000000000000000' + id })
function setup(overrides = {}, permission = true) {
  const sent = [], messages = []
  let mount
  const api = {
    getPaymentMode: async () => ({ simulated: true }),
    getChannels: async () => [app(1), app(2)], getProducts: async () => [],
    getSupports: async () => [], getOrders: async () => [],
    saveChannel: async data => { sent.push(data); return 2 },
    saveProduct: async data => { sent.push(data); return 10 },
    saveSupport: async data => { sent.push(data); return 11 }, ...overrides
  }
  const context = vm.createContext({
    ref: value => ({ value }), reactive: value => value,
    computed: fn => ({ get value() { return fn() } }),
    onMounted: fn => { mount = fn }, defineOptions() {}, checkPermi: () => permission,
    api, ElMessage: Object.fromEntries(['success', 'warning', 'error'].map(k => [k, m => messages.push([k, m])])), ElMessageBox: {}
  })
  vm.runInContext(code + '\nglobalThis.screen = { openWechat, saveWechat, clearWechatSecret, wechatSecret, wechatConfigured, wechatError, wechatSaving, editChannel, editProduct, editSupport, normalizeChannelAppid, changeSupportKind, save, saveError, loadChannelData, loadChannels, searchOrders, manageChannel, showApps, showAllOrders, isOverview, form, formRef, channelId, channels, products, supports, orders, tab, dialogOpen, productError, supportError, productLoading, supportLoading, channelsError, suffix, pickupType, priceYuan };', context)
  context.screen.formRef.value = { validate: async () => true, clearValidate() {} }
  return { screen: context.screen, mount: () => mount(), api, sent, messages }
}

test('new app needs operating details only and continues in that app, not the previous app', async () => {
  const { screen: s, sent } = setup()
  s.channelId.value = 1
  s.editChannel(); s.form.name = '  Second app  '; s.form.appid = 'wx0000000000000002'
  await s.save()
  assert.equal(sent[0].enabled, false)
  assert.equal(sent[0].name, 'Second app')
  assert.equal(Object.hasOwn(sent[0], 'secretEnv'), false)
  assert.equal(Object.hasOwn(sent[0], 'payAppKey'), false)
  assert.equal(s.channelId.value, 2)
  assert.equal(s.tab.value, 'products')
  s.editProduct()
  assert.equal(s.form.channelId, 2)
})

test('daily edits never submit internal login or payment settings returned by the server', async () => {
  const { screen: s, sent } = setup()
  s.editChannel({ ...app(1), secretEnv: 'QGQ_WX_SECRET_LIVE', payAppKey: 'live-pay', enabled: false })
  s.form.name = 'Renamed app'
  s.form.appid = '  wx0000000000000001  '
  await s.save()
  assert.equal(sent[0].appid, 'wx0000000000000001')
  assert.equal(sent[0].name, 'Renamed app')
  assert.equal(Object.hasOwn(sent[0], 'secretEnv'), false)
  assert.equal(Object.hasOwn(sent[0], 'payAppKey'), false)
})

test('late responses from a previous app never replace the selected app product, support or order lists', async () => {
  const pending = {}
  const delayed = type => id => new Promise(resolve => { pending[type + id] = resolve })
  const { screen: s } = setup({ getProducts: delayed('p'), getSupports: delayed('s'), getOrders: ({channelId}) => delayed('o')(channelId) })
  s.channelId.value = 1; const first = s.loadChannelData()
  s.channelId.value = 2; const second = s.loadChannelData()
  for (const type of ['p', 's', 'o']) pending[type + 2]([{ channelId: 2 }])
  await second
  for (const type of ['p', 's', 'o']) pending[type + 1]([{ channelId: 1 }])
  await first
  for (const field of ['products', 'supports', 'orders']) assert.equal(s[field].value[0].channelId, 2)
})

test('a failing product API does not erase working support and order results', async () => {
  const {screen: s} = setup({getProducts: async () => { throw Error('schema error') }, getSupports: async () => [{id: 4, enabled: true}], getOrders: async () => [{id: 'order'}]})
  s.channelId.value = 1
  await s.loadChannelData()
  assert.ok(s.productError.value)
  assert.equal(s.supportError.value, '')
  assert.equal(s.supports.value[0].id, 4)
  assert.equal(s.orders.value[0].id, 'order')
  assert.equal(s.supportLoading.value, false)
  s.editSupport()
  assert.equal(s.dialogOpen.value, true)
})

test('a failing support API does not block working product management', async () => {
  const {screen: s} = setup({getSupports: async () => { throw Error('offline') }, getProducts: async () => [{id: 7}]})
  s.channelId.value = 1
  await s.loadChannelData()
  assert.ok(s.supportError.value)
  assert.equal(s.productError.value, '')
  assert.equal(s.products.value[0].id, 7)
  assert.equal(s.productLoading.value, false)
  s.editProduct()
  assert.equal(s.dialogOpen.value, true)
})

test('failed saves keep the entered form open; failed loads expose a retry state instead of claiming no apps', async () => {
  const { screen: s } = setup({ saveChannel: async () => { throw Error('offline') }, getChannels: async () => { throw Error('offline') } })
  s.editChannel(); s.form.name = 'Keep this'; s.form.appid = 'wx0000000000000001'
  await s.save()
  assert.equal(s.dialogOpen.value, true)
  assert.equal(s.form.name, 'Keep this')
  assert.equal(s.saveError.value, 'offline')
  await s.loadChannels()
  assert.ok(s.channelsError.value)
})

test('an old backend validation response explains the version mismatch without clearing entered data', async () => {
  const { screen: s, messages } = setup({ saveChannel: async () => { throw Error('请求参数不正确:不能为空') } })
  s.editChannel(); s.form.name = 'My app'; s.form.appid = 'wx0000000000000001'
  await s.save()
  assert.match(s.saveError.value, /旧版配置字段/)
  assert.equal(s.dialogOpen.value, true)
  assert.equal(s.form.name, 'My app')
  assert.equal(messages.filter(([type]) => type === 'error').length, 0)
})

test('editing a scheduled ticket preserves its schedule mode, package rules and price conversion', async () => {
  const { screen: s, sent } = setup()
  s.channelId.value = 2
  s.editProduct({ id: 8, channelId: 2, price: 12880, stock: 20, held: 2, sold: 3, scheduled: true, adultCount: 2, discountCount: 1, eligibility: 'Proof required' })
  s.priceYuan.value = 139.9
  await s.save()
  assert.equal(sent[0].scheduled, true)
  assert.equal(sent[0].price, 13990)
  assert.equal(sent[0].adultCount, 2)
  assert.equal(sent[0].eligibility, 'Proof required')
})

test('staff without configuration permission stay in orders and never fetch app credentials', async () => {
  let configCalls = 0
  const { screen: s, mount } = setup({ getChannels: async () => { configCalls++; return [] } }, false)
  await mount()
  assert.equal(s.tab.value, 'orders')
  assert.equal(configCalls, 0)
})

test('search preserves leading zeros, normalizes ID X and rejects malformed suffixes', async () => {
  const queries = []
  const { screen: s } = setup({ getOrders: async q => { queries.push(q); return [] } })
  s.pickupType.value = 'PHONE'; s.suffix.value = '001234'; await s.searchOrders()
  assert.equal(queries[0].suffix, '001234')
  s.suffix.value = '12345x'; await s.searchOrders()
  assert.equal(queries.length, 1)
  s.pickupType.value = 'ID'; await s.searchOrders()
  assert.equal(queries[1].suffix, '12345X')
})

test('admin starts at the app list; opening an app scopes new tickets and queries to it', async () => {
  const reads = []
  const { screen: s, mount, sent } = setup({
    getProducts: async id => { reads.push(['products', id]); return [] },
    getOrders: async query => { reads.push(['orders', query.channelId]); return [] }
  })
  await mount()
  assert.equal(s.isOverview.value, true)
  assert.equal(reads.length, 0, 'the app list must not load unscoped orders')
  await s.manageChannel(2)
  assert.equal(s.tab.value, 'products')
  assert.equal(s.channelId.value, 2)
  assert.equal(s.isOverview.value, false)
  assert.ok(reads.every(([, id]) => id === 2))
  s.editProduct()
  assert.equal(s.form.channelId, 2)
  assert.equal(s.form.enabled, false, 'new tickets remain unpublished until the operator chooses to publish')
  s.form.name = 'Ticket'; s.form.stock = 10; s.form.enabled = true
  s.priceYuan.value = 99
  await s.save()
  assert.equal(sent[0].channelId, 2)
  assert.equal(sent[0].enabled, true)
  assert.equal(sent[0].price, 9900)
})

test('returning to app list cancels in-flight results and clears the prior app and search', async () => {
  const pending = {}
  const { screen: s, mount } = setup({
    getProducts: () => new Promise(resolve => { pending.products = resolve }),
    getSupports: () => new Promise(resolve => { pending.supports = resolve }),
    getOrders: () => new Promise(resolve => { pending.orders = resolve })
  })
  await mount()
  const loading = s.manageChannel(1)
  s.suffix.value = '001234'; s.pickupType.value = 'PHONE'
  s.showApps()
  for (const resolve of Object.values(pending)) resolve([{ channelId: 1 }])
  await loading
  assert.equal(s.isOverview.value, true)
  assert.equal(s.channelId.value, undefined)
  assert.equal(s.suffix.value, '')
  for (const field of ['products', 'supports', 'orders']) assert.equal(s[field].value.length, 0)
})

test('overview settings keep the app list open; all-order view explicitly clears app filters', async () => {
  const queries = []
  const { screen: s, mount } = setup({ getOrders: async query => { queries.push(query); return [] } })
  await mount()
  s.editChannel({ ...app(1), name: 'Existing app', enabled: false })
  await s.save()
  assert.equal(s.isOverview.value, true)
  assert.equal(s.channelId.value, undefined)
  await s.manageChannel(1)
  s.suffix.value = '001234'
  await s.showAllOrders()
  assert.equal(s.tab.value, 'orders')
  assert.equal(queries.at(-1).channelId, undefined)
  assert.equal(queries.at(-1).suffix, undefined)
})

test('wechat credential save requires explicit valid input and clears plaintext after success or close', async () => {
  const calls = []
  const { screen: s } = setup({getWechatCredentialStatus: async () => ({configured: true}), saveWechatCredential: async (...args) => calls.push(args)})
  await s.openWechat(app(2))
  assert.equal(s.wechatSecret.value, '')
  await s.saveWechat(); assert.equal(calls.length, 0)
  s.wechatSecret.value = '0123456789abcdef0123456789abcdef'
  await s.saveWechat(); assert.equal(calls[0][0], 2); assert.equal(s.wechatSecret.value, '')
  s.wechatSecret.value = 'secret pending entry'; s.clearWechatSecret(); assert.equal(s.wechatSecret.value, '')
})
test('wechat status late responses cannot replace another selected app', async () => {
  const pending = {}
  const { screen: s } = setup({getWechatCredentialStatus: id => new Promise(resolve => {pending[id] = resolve})})
  const first = s.openWechat(app(1)); const second = s.openWechat(app(2))
  pending[2]({configured: false}); await second
  pending[1]({configured: true}); await first
  assert.equal(s.wechatConfigured.value, false)
})
test('failed credential writes never claim success and remain retryable', async () => {
  const { screen: s, messages } = setup({getWechatCredentialStatus: async () => ({configured: false}), saveWechatCredential: async () => {throw Error('backend unavailable')}})
  await s.openWechat(app(1)); s.wechatSecret.value = '0123456789abcdef0123456789abcdef'
  await s.saveWechat(); assert.equal(s.wechatConfigured.value, false); assert.equal(s.wechatSaving.value, false)
  assert.ok(s.wechatError.value); assert.equal(messages.length, 0)
})
