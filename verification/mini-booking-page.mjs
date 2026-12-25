import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import vm from 'node:vm';

const root = new URL('../yudao-mall-uniapp-master/', import.meta.url);
const { ref, computed, watch } = createRequire(new URL('package.json', root))('vue');
const read = file => readFileSync(new URL(file, root), 'utf8');
const strip = s => s.replace(/^import [^;]+;\r?$/gm, '').replace(/^export /gm, '');
const helpers = ['booking','guest','product-maps','catalog','price-refresh'].map(name =>
  strip(read('ticket/' + name + '.js'))).join('\n');

export function mountPage(name, mocks) {
  const script = strip(read('pages/ticket/' + name + '.vue').split('<script setup>')[1].split('</script>')[0]);
  const bindings = name === 'buy'
    ? 'variants,slots,calendarDays,quickDates,times,options,chosen,selectedDate,selectedTime,selectedProductId,chooseDate,chooseTime,goConfirm,turnMonth,month,ticketName,changeQuantity,selectVariant,mapImages,previewTicketMap,calendarError'
    : 'guest,agreed,busy,checking,fieldErrors,reserve,verifyQuote,quoteNotice,unitPrice,toggleAgreement,slot';
  const timers = new Map();
  const hooks = {};
  const lifecycle = {};
  for (const key of ['onLoad','onShow','onHide','onUnload','onPullDownRefresh']) {
    const callbacks = [];
    lifecycle[key] = fn => callbacks.push(fn);
    hooks[key] = (...args) => Promise.all(callbacks.map(fn => fn(...args)));
  }
  const context = vm.createContext({
    ref, computed, watch, money: n => (n / 100).toFixed(2), ...mocks, ...lifecycle,
    setInterval: (fn, ms) => { timers.set(fn, ms); return fn; },
    clearInterval: fn => timers.delete(fn),
  });
  vm.runInContext(helpers + '\n' + script + '\nglobalThis.form = {quantity,total,error,' + bindings + '};', context);
  return { ...hooks, timers, f: context.form, async open(params) {
    await hooks.onLoad(params);
    await hooks.onShow();
  }};
}
