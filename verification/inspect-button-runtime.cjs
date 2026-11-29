const automator = require('./mini-automation/node_modules/miniprogram-automator');
(async () => {
  const mp = await automator.connect({wsEndpoint:'ws://127.0.0.1:9425'});
  try {
    mp.on('exception', e => console.log('runtime-error', e.message));
    let page = await mp.currentPage();
    console.log('before', page.path);
    const entry = await page.$('.purchase-entry');
    if (entry) await entry.tap();
    await new Promise(r=>setTimeout(r,1000));
    console.log('after', (await mp.currentPage()).path);
    console.log(JSON.stringify(await mp.evaluate(()=>{
      const p=getCurrentPages().slice(-1)[0];
      return {route:p.route,opening:p.data.e,handler:typeof p[p.data.g],events:Object.keys(p).filter(k=>/^e[0-9]/.test(k))};
    })));
  } finally { await mp.disconnect(); }
})().catch(e=>{console.error(e.message);process.exitCode=1;});
