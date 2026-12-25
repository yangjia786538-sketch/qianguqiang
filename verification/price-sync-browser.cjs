// Local Vue integration check. All prices are synthetic. Do not contact a server.
const { chromium } = require('playwright')
const { createRequire } = require('node:module')
const path = require('node:path')
const fs = require('node:fs')
const assert = require('node:assert/strict')
const root = path.resolve(__dirname,'../yudao-ui-admin-vue3-master')
const fromAdmin = createRequire(path.join(root,'package.json'))
const { parse,compileScript,compileStyle } = fromAdmin('vue/compiler-sfc')
const ts = fromAdmin('typescript')
const filename = path.join(root,'src/views/ticket/TicketPriceSync.vue')
const {descriptor} = parse(fs.readFileSync(filename,'utf8'),{filename})
const id = 'data-v-price-sync'
const js = ts.transpileModule(compileScript(descriptor,{ id,inlineTemplate:true }).content,{
  compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}
}).outputText
const css = compileStyle({ id,filename,source:descriptor.styles[0].content,scoped:true }).code
;(async()=>{
  const browser = await chromium.launch({channel:'chrome',headless:true})
  try {
    const page=await browser.newPage({viewport:{width:1200,height:760}})
    page.setDefaultTimeout(5000)
    await page.route('**/*',r=>r.abort())
    page.on('pageerror',e=>console.error(e.message))
    await page.setContent('<html lang="zh-CN"><meta charset="utf-8"><div id="app"></div></html>')
    for(const file of ['vue/dist/vue.global.prod.js','element-plus/dist/index.full.min.js'])
      await page.addScriptTag({path:path.join(root,'node_modules',file)})
    await page.addStyleTag({path:path.join(root,'node_modules/element-plus/dist/index.css')})
    await page.addStyleTag({content:css})
    await page.addScriptTag({content:`
      const exports={}, calls=[], require=name=>name==='vue'?Vue:name==='element-plus'?ElementPlus:{
        previewPrices:async()=>[1,2,3,4].map(n=>({scheduleId:n, productId:n===4?38:37, date:'2026-12-1'+(4+n),
          time:'16:00', oldPrice:n===3?23000:n===4?2:1, targetPrice:n===4?28000:26000})),
        syncPrices:async data=>{calls.push(data.changes.map(r=>r.scheduleId));return data.changes.length}
      };
      ${js}
      exports.default.__scopeId='${id}';
      const goods={id:3,channelId:2,name:'桂林千古情门票',variants:[
        {id:37,values:['16:00','贵宾区','成人票']},{id:38,values:['16:00','尊宾区','成人票']}]};
      Vue.createApp(exports.default,{goods}).use(ElementPlus).mount('#app');
    `})
    await page.getByText('¥230.00',{exact:true}).waitFor()
    assert.ok(await page.getByRole('button',{name:'同步选中的 0 场'}).isDisabled())
    await page.locator('.price-sync .el-select').click()
    await page.locator('.el-select-dropdown__item').filter({hasText:'2026-12-16'}).click()
    await page.keyboard.press('Escape')
    await page.locator('.price-sync .el-table__row .el-checkbox').first().click()
    const sync = page.getByRole('button',{name:'同步选中的 1 场'})
    await sync.waitFor()
    await page.locator('.el-dialog').screenshot({path:path.join(__dirname,'price-sync-preview.png'),animations:'disabled'})
    await sync.click()
    await page.getByRole('button',{name:'返回检查'}).click()
    assert.deepEqual(await page.evaluate(()=>calls),[])
    await sync.click()
    await page.getByRole('button',{name:'确认同步',exact:true}).click()
    await page.getByText('已同步 1 场价格',{exact:false}).waitFor()
    assert.deepEqual(await page.evaluate(()=>calls),[[1]])
    console.log('PASS price preview, excluded date, unchecked special price, cancel, confirm')
  } finally { await browser.close() }
})().catch(e=>{ console.error(e);process.exitCode=1 })
