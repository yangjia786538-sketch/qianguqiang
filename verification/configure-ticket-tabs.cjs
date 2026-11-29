const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname, '../yudao-mall-uniapp-master');
const pages = ['home', 'tickets', 'support', 'mine', 'buy', 'orders', 'order', 'guide'];
const titles = ['千古情', '门票预订', '专属客服', '我的千古情', '确认购票', '我的订单', '订单与取票', '出行指南'];
const config = {
  pages: pages.map((p,i) => ({ path: 'pages/ticket/' + p, style: { navigationBarTitleText: titles[i], enablePullDownRefresh: ['home','tickets','support','mine','orders'].includes(p) } })),
  globalStyle: { navigationBarTextStyle: 'black', navigationBarTitleText: '千古情', navigationBarBackgroundColor: '#F3F6FC', backgroundColor: '#F3F6FC' },
  tabBar: { color: '#8594AC', selectedColor: '#3266F5', borderStyle: 'white', backgroundColor: '#FFFFFF', list: ['home','tickets','support','mine'].map((p,i) => ({ pagePath: 'pages/ticket/' + p, text: ['首页','购票','客服','我的'][i], iconPath: 'static/ticket/icons/' + ['home','ticket','support','mine'][i] + '.png', selectedIconPath: 'static/ticket/icons/' + ['home','ticket','support','mine'][i] + '-active.png' })) },
};
for (const page of config.pages) {
  if (page.path.endsWith('/home') || page.path.endsWith('/mine')) {
    page.style.navigationBarTextStyle = 'white';
    page.style.navigationBarBackgroundColor = page.path.endsWith('/home') ? '#081A3B' : '#081B42';
  }
}
fs.writeFileSync(path.join(root, 'pages.json'), JSON.stringify(config, null, 2) + '\n');
for (const p of ['home','mine','support','orders']) {
  const file = path.join(root,'pages/ticket',p+'.vue');
  let text = fs.readFileSync(file,'utf8');
  if (p === 'home') text = text.replace('name="ticket" active :size="48"', 'name="ticket" light :size="48"');
  if (p === 'mine') text = text.replace('name="mine" active :size="72"', 'name="mine" light :size="72"');
  if (p === 'support') text = text.replace('name="support" active :size="78"', 'name="support" light :size="78"');
  if (p === 'orders') text = text.replace('name="ticket" active :size="60"', 'name="ticket" light :size="60"');
  fs.writeFileSync(file,text);
}
console.log('Configured four native tabs and eight pages.');
