import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import vm from 'node:vm';

const root = new URL('../yudao-mall-uniapp-master/', import.meta.url);
const read = file => readFileSync(new URL(file, root), 'utf8');
const { ref, computed } = createRequire(new URL('package.json', root))('vue');
const withoutImports = source => source.replace(/^import [^;]+;\r?$/gm, '');
const page = withoutImports(read('pages/ticket/tickets.vue').split('<script setup>')[1].split('</script>')[0]);
const helpers = ['catalog', 'presentation', 'booking', 'price-refresh'].map(name =>
  withoutImports(read('ticket/' + name + '.js')).replace(/^export /gm, '')
).join('\n');

async function mount(products) {
  let load;
  const routes = [];
  const ctx = vm.createContext({
    ref, computed, money: fen => (fen / 100).toFixed(2),
    onShow: fn => { load = fn; }, onHide() {}, onUnload() {}, onPullDownRefresh() {},
    setInterval() {}, clearInterval() {},
    loadCatalog: async () => ({ products }),
    recentCatalog: () => null,
    uni: {
      navigateTo: options => routes.push(options.url),
      stopPullDownRefresh() {},
    },
  });
  vm.runInContext(helpers + '\n' + page + '\nglobalThis.card = { filtered, availableOnly, choose, startingPrice, displayPrice };', ctx);
  await load();
  return { ...ctx.card, routes, load, ctx };
}

const ticket = { id: 4, goodsId: 9, goodsName: '桂林千古情门票', scheduled: true,
  fromPrice: 26000, salesText: '300+', mapUrl: 'park.jpg', seatMapUrl: 'seat.jpg', description: '取票说明' };

test('card keeps the live minimum, fractional prices and selected ticket ID', async () => {
  const c = await mount([{...ticket, id: 3, fromPrice: null}, ticket, {...ticket,id: 5,fromPrice: 28000}]);
  assert.equal(c.filtered.value.length, 1);
  const p = c.filtered.value[0];
  assert.equal(c.displayPrice(c.startingPrice(p)), '260');
  assert.equal(c.displayPrice(125050), '1250.50');
  assert.equal(p.salesText, '300+');
  c.choose(p);
  c.choose(p);
  assert.deepEqual(c.routes, ['/pages/ticket/buy?id=4']);
});

test('failed refresh keeps cards, successful refresh replaces them, disabled app clears them', async () => {
  const c = await mount([ticket]);
  c.ctx.loadCatalog = async () => { throw Object.assign(new Error('网络连接失败'),{kind:'network'}); };
  await c.load();
  assert.equal(c.filtered.value.length, 1);
  c.ctx.loadCatalog = async () => ({products:[{...ticket,fromPrice:30000}]});
  await c.load();
  assert.equal(c.filtered.value[0].fromPrice,30000);
  c.ctx.loadCatalog = async () => { throw new Error('记录不存在或不可访问'); };
  await c.load();
  assert.equal(c.filtered.value.length, 0);
});

test('the card keeps the poster and booking action, with notice and maps on the selection page only', async () => {
  const c = await mount([ticket]);
  assert.equal(c.filtered.value.length, 1);
  const list = read('pages/ticket/tickets.vue');
  assert.match(list, /mode="aspectFit"/);
  assert.match(list, /选票预订/);
  assert.doesNotMatch(list, /观演指南|NoticeSheet|productMapImages/);
  const buy = read('pages/ticket/buy.vue');
  assert.match(buy, /<NoticeSheet/);
  assert.match(buy, /previewTicketMap\(image.key\)/);
});

test('filtering keeps the available ticket and blocks unavailable orders', async () => {
  const c = await mount([ticket, {...ticket, id: 7, goodsId: 10, fromPrice: null}]);
  c.choose(c.filtered.value[1]);
  assert.equal(c.routes.length, 0);
  c.availableOnly.value = true;
  assert.equal(c.filtered.value.length, 1);
  assert.equal(c.filtered.value[0].id, ticket.id);
});
