import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import vm from 'node:vm'
import test from 'node:test'
const require = createRequire(new URL('../yudao-ui-admin-vue3-master/package.json', import.meta.url))
const ts = require('typescript')
const compressionSource = readFileSync(new URL('../yudao-ui-admin-vue3-master/src/utils/ticketImage.ts', import.meta.url), 'utf8')
function optimizer({ width = 750, height = 1624, alpha = 255, blobSize = 150000, fail = false } = {}) {
  const encoded = [], revoked = [], drawn = []
  class FakeImage { naturalWidth = width; naturalHeight = height; set src(v) { queueMicrotask(() => fail ? this.onerror(new Error('bad image')) : this.onload()) } }
  class FakeFile { constructor(parts, name, opts) { Object.assign(this, opts, { name, size: parts[0].size }) } }
  const canvas = { getContext: () => ({ drawImage: (...args) => drawn.push(args), getImageData: () => ({ data: [10, 20, 30, alpha] }) }), toBlob: (done, type, quality) => { encoded.push({ width: canvas.width, height: canvas.height, type, quality }); done({ size: blobSize }) } }
  const context = vm.createContext({ exports: {}, Image: FakeImage, File: FakeFile, document: { createElement: () => canvas }, URL: { createObjectURL: () => 'blob:art', revokeObjectURL: u => revoked.push(u) } })
  vm.runInContext(ts.transpileModule(compressionSource, { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText, context)
  return { run: context.exports.optimizeTicketImage, encoded, revoked, drawn }
}
const sourceFile = (type = 'image/png', size = 1200000) => ({ type, size, name: 'poster.png', lastModified: 1 })
test('home artwork keeps exact 750 × 1624 pixels while opaque PNG becomes a much smaller JPEG', async () => {
  const h = optimizer(), file = await h.run(sourceFile(), 0)
  assert.equal(file.type, 'image/jpeg'); assert.equal(file.name, 'poster.jpg'); assert.equal(file.size, 150000)
  assert.deepEqual(h.encoded[0], { width: 750, height: 1624, type: 'image/jpeg', quality: 0.86 }); assert.deepEqual(h.revoked, ['blob:art'])
})
test('ticket covers shrink proportionally and transparent PNG never becomes JPEG', async () => {
  const h = optimizer({ width: 2400, height: 1200, alpha: 0 }), file = await h.run(sourceFile(), 1200)
  assert.equal(file.type, 'image/png'); assert.equal(h.encoded[0].width, 1200); assert.equal(h.encoded[0].height, 600)
})
test('small, animated, uncompressible and unreadable files keep their original content', async () => {
  for (const file of [sourceFile('image/png', 1000), sourceFile('image/gif')]) { const h = optimizer(); assert.equal(await h.run(file), file); assert.equal(h.encoded.length, 0) }
  for (const options of [{ blobSize: 1190000 }, { fail: true }, { width: 20000, height: 20000 }]) { const h = optimizer(options), file = sourceFile(); assert.equal(await h.run(file), file); assert.deepEqual(h.revoked, ['blob:art']) }
})

const cacheSource = readFileSync(new URL('../yudao-mall-uniapp-master/ticket/home-cache.js', import.meta.url), 'utf8').replace(/^import .*;\s*/, '').replace(/export /g, '')
function homeCache() {
  const storage = new Map(), config = { apiBaseUrl: 'https://a.example/app-api', tenantId: '1' }
  let appid = 'wx-first', now = 1000000000
  const context = vm.createContext({ ticketConfig: config, currentAppid: () => appid, Date: { now: () => now }, uni: { getStorageSync: k => storage.get(k), setStorageSync: (k, v) => storage.set(k, v) } })
  vm.runInContext(cacheSource + ';this.api={readHomeCache,saveHomeCache};', context)
  return { ...context.api, storage, config, app: a => { appid = a }, advance: t => { now += t } }
}
test('homepage cache displays saved artwork and excludes prices, stocks and private fields', () => {
  const h = homeCache(); h.saveHomeCache({ bannerUrl: 'https://a.example/one.jpg', title: '千古情', price: 100, stock: 2, accessToken: 'never-store' })
  assert.deepEqual(JSON.parse(JSON.stringify(h.readHomeCache())), { bannerUrl: 'https://a.example/one.jpg', title: '千古情' })
  h.advance(8 * 86400000); assert.equal(h.readHomeCache(), null)
})
test('homepage cache is isolated by AppID, tenant and backend', () => {
  const h = homeCache(); h.saveHomeCache({ bannerUrl: 'one.jpg' }); h.app('wx-second'); assert.equal(h.readHomeCache(), null)
  h.app('wx-first'); h.config.tenantId = '2'; assert.equal(h.readHomeCache(), null)
  h.config.tenantId = '1'; h.config.apiBaseUrl = 'http://127.0.0.1:48080/app-api'; assert.equal(h.readHomeCache(), null)
})
