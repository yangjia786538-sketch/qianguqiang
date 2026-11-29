const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const vm = require('node:vm')
const root = path.resolve(__dirname, '..')
const ts = require(path.join(root, 'yudao-ui-admin-vue3-master/node_modules/typescript'))
const source = fs.readFileSync(path.join(root, 'yudao-ui-admin-vue3-master/src/config/axios/service.ts'), 'utf8')
const ast = ts.createSourceFile('service.ts', source, ts.ScriptTarget.Latest, true)
let handler
function visit(node) {
  if (ts.isCallExpression(node) && node.expression.getText(ast) === 'service.interceptors.response.use') handler = node.arguments[0].getText(ast)
  ts.forEachChild(node, visit)
}
visit(ast)
assert.ok(handler)
const code = ts.transpileModule('const responseHandler = ' + handler + '; globalThis.handle = responseHandler;', { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText
function setup() {
  const calls = []
  const context = vm.createContext({
    useI18n: () => ({t: key => key}), throwIfRequestCanceled() {},
    ApiEncrypt: {getEncryptHeader: () => 'x-test-encrypted'},
    result_code: 200, errorCode: {default: 'Unknown error'}, ignoreMsgs: [],
    axios: {isCancel: () => false},
    ElMessage: {error: value => calls.push(['toast', value])},
    ElNotification: {error: value => calls.push(['notification', value])},
    isRefreshToken: false, getRefreshToken: () => undefined,
    handleAuthorized: () => { calls.push(['login']); return Promise.reject(Error('Login required')) }
  })
  vm.runInContext(code, context)
  return {calls, handle: (body, inline = false) => context.handle({data: body, headers: {}, config: {inlineBusinessError: inline}})}
}
test('ticket save preserves business error reasons for the form without duplicate global notifications', async () => {
  const {handle,calls} = setup()
  await assert.rejects(handle({code: 400, msg: '请求参数不正确:不能为空'}, true), e => e.message === '请求参数不正确:不能为空' && e.code === 400)
  assert.equal(calls.length, 0)
})
test('normal application calls retain their existing business error notification', async () => {
  const {handle,calls} = setup()
  await assert.rejects(handle({code: 400, msg: 'Business reason'}), e => e === 'error')
  assert.equal(calls[0][0], 'notification')
  assert.equal(calls[0][1].title, 'Business reason')
})
test('inline ticket errors never intercept authentication handling', async () => {
  const {handle,calls} = setup()
  await assert.rejects(handle({code: 401, msg: 'Expired'}, true), /Login required/)
  assert.equal(calls[0][0], 'login')
})
test('server errors get a readable form message without exposing technical server details', async () => {
  const {handle,calls} = setup()
  await assert.rejects(handle({code: 500, msg: 'Internal SQL detail'}, true), e => !e.message.includes('SQL') && e.code === 500)
  assert.equal(calls.length, 0)
})
test('success responses are unchanged whether inline errors are enabled or not', async () => {
  const {handle} = setup()
  const result = {code: 0, data: 123}
  assert.equal(await handle(result, true), result)
  assert.equal(await handle(result, false), result)
})
