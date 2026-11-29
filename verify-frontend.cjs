const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
// Optional argument points at an installed Vue 3 project's package.json; no upstream files are changed.
const requireVue = createRequire(process.argv[2] || path.join(__dirname, 'yudao-ui-admin-vue3-master/package.json'));
const sfc = requireVue('vue/compiler-sfc');
const ts = requireVue('typescript');
const targets = [
  'yudao-ui-admin-vue3-master/src/views/ticket/index.vue',
  'yudao-ui-admin-vue3-master/src/views/ticket/TicketSchedulePanel.vue',
  'yudao-mall-uniapp-master/App.vue',
  ...['home', 'tickets', 'mine', 'login', 'guide', 'buy', 'orders', 'order', 'support'].map(p => `yudao-mall-uniapp-master/pages/ticket/${p}.vue`),
  'yudao-mall-uniapp-master/ticket/TicketIcon.vue',
  'yudao-mall-uniapp-master/ticket/TicketNav.vue',
];
let count = 0;
for (const relative of targets) {
  const source = fs.readFileSync(path.join(__dirname, relative), 'utf8');
  const result = sfc.parse(source, { filename: relative });
  if (result.errors.length) throw new Error(JSON.stringify(result.errors));
  const descriptor = result.descriptor;
  const script = sfc.compileScript(descriptor, { id: 'qgq' + count });
  const transpiled = ts.transpileModule(script.content, { compilerOptions: { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.ESNext }, reportDiagnostics: true });
  const errors = (transpiled.diagnostics || []).filter(x => x.category === ts.DiagnosticCategory.Error);
  if (errors.length) throw new Error(ts.formatDiagnosticsWithColorAndContext(errors, { getCurrentDirectory: () => __dirname, getCanonicalFileName: n => n, getNewLine: () => '\n' }));
  if (descriptor.template) {
    const template = sfc.compileTemplate({ source: descriptor.template.content, filename: relative, id: 'qgq' + count,
      compilerOptions: { bindingMetadata: script.bindings, expressionPlugins: ['typescript'] } });
    if (template.errors.length) throw new Error(relative + ': ' + JSON.stringify(template.errors));
  }
  for (const style of descriptor.styles) {
    const compiled = sfc.compileStyle({ source: style.content, filename: relative, id: 'qgq' + count });
    if (compiled.errors.length) throw new Error(relative + ': ' + JSON.stringify(compiled.errors));
  }
  console.log('PASS Vue SFC:', relative); count++;
}
for (const relative of ['yudao-ui-admin-vue3-master/src/api/ticket/index.ts']) {
  const result = ts.transpileModule(fs.readFileSync(path.join(__dirname, relative), 'utf8'), { reportDiagnostics: true });
  if (result.diagnostics?.some(x => x.category === ts.DiagnosticCategory.Error)) throw new Error(relative + ': TypeScript syntax failure');
  console.log('PASS TypeScript syntax:', relative);
}
for (const file of ['pages.json', 'manifest.json']) {
  const value = JSON.parse(fs.readFileSync(path.join(__dirname, 'yudao-mall-uniapp-master', file), 'utf8'));
  if (file === 'pages.json') for (const page of value.pages) {
    if (!fs.existsSync(path.join(__dirname, 'yudao-mall-uniapp-master', page.path + '.vue'))) throw new Error('Missing page ' + page.path);
  }
  console.log('PASS configuration:', file);
}
console.log(`Validated ${count} Vue components; this does not replace a uni-app build or WeChat device test.`);
