const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const vm = require('node:vm')
const root = path.resolve(__dirname, '..')
const admin = path.join(root, 'yudao-ui-admin-vue3-master')
const ts = require(path.join(admin, 'node_modules/typescript'))
const source = fs.readFileSync(path.join(admin, 'src/config/ticketAdmin.ts'), 'utf8')
const code = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText
const exported = {}
vm.runInNewContext(code, { exports: exported })
const { filterTicketMenus, filterTicketMenuList } = exported

const baseSql = fs.readFileSync(path.join(root, 'ruoyi-vue-pro-master-jdk17/sql/mysql/ruoyi-vue-pro.sql'), 'utf8')
const menus = baseSql.split(/\r?\n/).filter(line => line.startsWith('INSERT INTO `system_menu`')).map(line => {
  const values = line.match(/ VALUES \((.*)\);$/)[1]
    .match(/(?:'(?:\\.|[^'])*'|[^,])+/g).map(value => value.trim())
    .map(value => value.startsWith("'") ? value.slice(1, -1) : value === 'NULL' ? null : Number(value))
  return { id: values[0], name: values[1], type: values[3], parentId: values[5], path: values[6], component: values[8] }
})
menus.push({ id: 99999, name: '千古情票务', type: 2, parentId: 0, path: '/tickets', component: 'ticket/index' })
const tree = (parentId = 0) => menus.filter(menu => menu.parentId === parentId && menu.type !== 3).map(menu => {
  const children = tree(menu.id)
  return { ...menu, ...(children.length ? { children } : {}) }
})
const flatten = nodes => nodes.flatMap(node => [node, ...flatten(node.children || [])])

test('the real seed menu retains ticket, system, infrastructure and payment only', () => {
  const input = tree()
  const snapshot = JSON.stringify(input)
  const result = filterTicketMenus(input)
  assert.equal(JSON.stringify(input), snapshot, 'filter must not mutate cached backend permissions')
  assert.equal(JSON.stringify(result.map(node => node.path).sort()), JSON.stringify(['/infra/file/file', '/pay', '/system', '/tickets']))
  const kept = flatten(result).map(node => node.component)
  for (const component of ['ticket/index', 'pay/app/index', 'pay/order/index', 'infra/file/index', 'system/user/index']) {
    assert.ok(kept.includes(component), component + ' is required by ticket operations')
  }
  for (const component of ['pay/refund/index', 'system/loginlog/index', 'system/operatelog/index', 'pay/demo/index', 'pay/wallet/index', 'infra/codegen/index', 'infra/build/index', 'system/role/index', 'system/menu/index', 'system/dept/index', 'system/post/index', 'system/dict/index', 'infra/job/index', 'infra/config/index', 'infra/fileConfig/index']) {
    assert.ok(!kept.includes(component), component + ' must not be registered')
  }
})

test('employee labels are clear and files no longer have nested navigation folders', () => {
  const result = filterTicketMenus(tree())
  assert.equal(result.find(node => node.path === '/system').name, '系统设置')
  assert.equal(flatten(result).find(node => node.component === 'system/user/index').name, '员工账号')
  const files = result.find(node => node.component === 'infra/file/index')
  assert.equal(files.parentId, 0)
  assert.equal(files.children, undefined)
})

const staffExports = {}
const staffSource = fs.readFileSync(path.join(admin, 'src/config/staffAccess.ts'), 'utf8')
vm.runInNewContext(ts.transpileModule(staffSource, { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText, { exports: staffExports })
const staffRoles = [{ id: 1, code: 'super_admin', name: '超级管理员' }, { id: 214, code: 'qgq_ticket_picker', name: '取票员' }, { id: 2, code: 'common', name: '普通角色' }]
test('employee access offers two identities and defaults new accounts to pickup only', () => {
  const before = JSON.stringify(staffRoles)
  assert.equal(JSON.stringify(staffExports.getStaffRoleOptions(staffRoles).map(role => role.label)), '["管理员","取票员"]')
  assert.equal(staffExports.getSelectedStaffRole([], staffRoles), 214)
  assert.equal(staffExports.getSelectedStaffRole([1], staffRoles), 1)
  assert.equal(staffExports.getSelectedStaffRole([214], staffRoles), 214)
  assert.equal(JSON.stringify(staffRoles), before)
})
test('custom or mixed existing permissions are never silently relabelled or defaulted', () => {
  assert.equal(staffExports.getSelectedStaffRole([2], staffRoles), undefined)
  assert.equal(staffExports.getSelectedStaffRole([1, 2], staffRoles), undefined)
  assert.equal(staffExports.getSelectedStaffRole([214, 2], staffRoles), undefined)
  assert.equal(staffExports.getSelectedStaffRole([], staffRoles.filter(role => role.id !== 214)), undefined)
})

test('a limited role receives no menus beyond the backend response', () => {
  assert.equal(filterTicketMenus([]).length, 0)
  const result = filterTicketMenus([{ id: 1, component: '', path: '/system', children: [
    { id: 2, component: 'system/user/index', path: 'user' },
    { id: 3, component: 'system/social/client/index', path: 'social' }
  ] }])
  assert.equal(JSON.stringify(flatten(result).map(node => node.id)), '[1,2]')
})

test('removed egg mall stays hidden even in cached backend permissions', () => {
  const input = [{ id: 500, parentId: 0, name: '鸡蛋商城', path: '/egg-mall', children: [
    { id: 501, parentId: 500, name: '精选好物', path: 'goods', component: 'egg-mall/goods/index' },
    { id: 502, parentId: 500, name: '销售订单', path: 'orders', component: 'egg-mall/orders/index' },
    { id: 503, parentId: 500, path: 'legacy', component: 'mall/product/spu/index' }
  ] }]
  const result = filterTicketMenus(input)
  assert.equal(result.length, 0)
  assert.equal(filterTicketMenuList(input.flatMap(menu => [menu, ...menu.children])).length, 0)
  assert.equal(filterTicketMenus([]).length, 0)
  assert.equal(input[0].children.length, 3, 'cached permissions must not be mutated')
})

test('flat menu editor retains ancestors and permission buttons without unrelated modules', () => {
  const result = filterTicketMenuList(menus)
  const ids = new Set(result.map(menu => menu.id))
  assert.ok(ids.has(99999))
  const screenIds = new Set(result.filter(menu => menu.type === 2 && menu.component).map(menu => menu.id))
  for (const menu of menus.filter(menu => menu.type === 3 && screenIds.has(menu.parentId))) {
    assert.ok(ids.has(menu.id), 'required permission button ' + menu.id)
  }
  for (const menu of menus.filter(menu => menu.parentId === 0 && !['/system', '/infra', '/pay', '/tickets'].includes(menu.path))) {
    assert.ok(!ids.has(menu.id), 'unused root ' + menu.path)
  }
})

test('cycles in flat legacy data terminate; external links never become application routes', () => {
  assert.equal(filterTicketMenuList([{ id: 1, parentId: 2 }, { id: 2, parentId: 1 }]).length, 0)
  assert.equal(filterTicketMenus([{ path: 'https://example.com', component: 'ticket/index' }]).length, 0)
})

test('retired static detail routes are removed and the old homepage redirects to ticket workbench', () => {
  const file = fs.readFileSync(path.join(admin, 'src/router/modules/remaining.ts'), 'utf8')
  const ast = ts.createSourceFile('remaining.ts', file, ts.ScriptTarget.Latest, true)
  let routes
  function visit(node) {
    if (ts.isVariableDeclaration(node) && node.name.getText(ast) === 'remainingRouter') routes = node.initializer
    ts.forEachChild(node, visit)
  }
  visit(ast)
  const paths = routes.elements.map(node => node.properties.find(prop => prop.name?.getText(ast) === 'path').initializer.text)
  for (const removed of ['/bpm', '/mall/product', '/mall/trade', '/crm', '/erp', '/im', '/ai', '/pms']) assert.ok(!paths.includes(removed))
  assert.ok(paths.includes('/user') && paths.includes('/login'))
  assert.ok(!paths.includes('/pay'), 'generic multi-provider cashier is not part of mini-program ticketing')
  assert.match(file, /redirect: '\/tickets'/)
  assert.ok(!file.includes('@/views/Home/Index.vue'))
})
