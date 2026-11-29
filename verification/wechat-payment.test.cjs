const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const vm = require('node:vm')
const root = path.resolve(__dirname, '..', 'yudao-ui-admin-vue3-master')
const ts = require(path.join(root, 'node_modules/typescript'))
const compile = file => ts.transpileModule(fs.readFileSync(path.join(root, file), 'utf8'), { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText
const policy = {}
vm.runInNewContext(compile('src/config/wechatPay.ts'), { exports: policy })

function apiFixture() {
  const calls = []
  const api = {}
  const request = Object.fromEntries(['get', 'post', 'put', 'delete', 'download'].map(method => [method, params => {
    calls.push({ method, ...params })
    return Promise.resolve(1)
  }]))
  vm.runInNewContext(compile('src/api/pay/channel/index.ts'), {
    exports: api,
    require: name => name === '@/config/axios' ? { __esModule: true, default: request } : policy
  })
  return { api, calls }
}

test('non-mini-program channel configuration never sends a write request', () => {
  const { api, calls } = apiFixture()
  for (const code of ['alipay_pc', 'alipay_lite', 'mock', 'wallet', 'wx_app', 'wx_unknown', '']) {
    assert.throws(() => api.createChannel({ code }), undefined, code)
    assert.throws(() => api.updateChannel({ id: 3, code }), undefined, code)
  }
  assert.equal(calls.length, 0)
})

test('WeChat mini-program create and update preserve the requested app and channel identity', async () => {
  const { api, calls } = apiFixture()
  const create = { appId: 9, code: policy.WECHAT_MINI_CHANNEL, status: 0, feeRate: 0.6, config: '{}' }
  await api.createChannel(create)
  await api.updateChannel({ ...create, id: 3, status: 1 })
  assert.equal(calls.length, 2)
  assert.equal(calls[0].method, 'post')
  assert.equal(calls[0].url, '/pay/channel/create')
  assert.equal(calls[0].data.appId, 9)
  assert.equal(calls[1].method, 'put')
  assert.equal(calls[1].data.id, 3)
  assert.equal(calls[1].data.code, 'wx_lite')
  assert.equal(calls[1].data.status, 1)
})
