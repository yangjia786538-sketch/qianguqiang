// Standalone component smoke test, no external connections or production data.
const {chromium}=require('playwright')
const path=require('node:path'),assert=require('node:assert/strict')
const root=path.resolve(__dirname,'../yudao-ui-admin-vue3-master')
const fromAdmin=require('node:module').createRequire(path.join(root,'package.json'))
const {build}=fromAdmin('vite'), vue=fromAdmin('@vitejs/plugin-vue').default
const entry=path.join(root,'agreement-smoke.js').replaceAll('\\','/')
const mocks={
  [entry]: `
    import {createApp,h,ref} from 'vue'
    import ElementPlus from 'element-plus'
    import 'element-plus/dist/index.css'
    import purify from 'vue-dompurify-html'
    import Agreements from '@/views/ticket/TicketAgreements.vue'
    const panel=ref(null)
    createApp({render:()=>h('main',{style:'padding:24px;font-family:sans-serif'},[
      h(Agreements,{ref:panel,channelId:1,channels:[{id:1,name:'目标项目'},{id:2,name:'来源项目'}]}),
      h('button',{onClick:()=>panel.value.leave()},'切换测试')
    ])}).use(ElementPlus).use(purify).mount('#app')`,
  '@/utils/permission':'export const checkPermi=()=>true',
  '@/config/axios':`
    const first={operator:'本地测试公司',phone:'4000000000',email:'',terms:'<h3>购票说明</h3><p>原条款</p>',privacy:'<p>原隐私政策</p>'}
    const db={today:'2026-12-22',revision:0,draft:first,active:{version:0,content:first},history:[],effectiveDate:''}
    const clone=obj=>JSON.parse(JSON.stringify(obj))
    export default {
      async get({url,params}){
        if(params.channelId===2) return {active:{content:{...first,operator:'其他公司',terms:'<p>复制来源正文</p>'}}}
        if(url.endsWith('/consents'))return [{versionNo:1,identityId:22,acceptedAt:'2026-12-22 12:30:00'}]
        if(url.endsWith('/version'))return params.version?clone(db.active):{version:0,content:first}
        return clone(db)
      },
      async post({url,data}){
        if(data.channelId!==1||data.revision!==db.revision)throw Error('版本不匹配')
        db.revision++;db.draft=clone(data.content);db.updatedAt='2026-12-22 12:00:00'
        if(url.endsWith('/publish')){
          db.active={version:1,content:db.draft,effectiveDate:db.today,publishedAt:db.updatedAt}
          db.history=[{versionNo:1,effectiveDate:db.today,publishedAt:db.updatedAt}]
        }
        return clone(db)
      }
    }`
}
;(async()=>{
 const output=await build({configFile:false,root,logLevel:'error',plugins:[{
   name:'agreement-fixture',enforce:'pre',resolveId(id){if(Object.hasOwn(mocks,id))return id===entry?id:'\0'+id},
   load(id){return mocks[id.replace(/^\0/,'')]}
 },vue()],resolve:{alias:[{find:/^@\/(views|api)\//,replacement:root.replaceAll('\\','/')+'/src/$1/'}]},
 build:{write:false,rollupOptions:{input:entry}}})
 const files=output.output
 const html='<div id="app"></div>'+files.filter(f=>f.fileName.endsWith('.css')).map(f=>'<link rel="stylesheet" href="/'+f.fileName+'">').join('')+'<script type="module" src="/'+files.find(f=>f.isEntry).fileName+'"></script>'
 const browser=await chromium.launch({channel:'chrome',headless:true})
 try{
 const page=await browser.newPage({viewport:{width:1250,height:900}})
 page.setDefaultTimeout(7000)
 const errors=[]
 page.on('pageerror',e=>{errors.push(e.message);console.log('runtime error',e.message.slice(0,180))})
 await page.route('**/*',route=>{
   const url=new URL(route.request().url())
   if(url.origin!=='http://localhost')return route.abort()
   if(url.pathname==='/')return route.fulfill({contentType:'text/html; charset=utf-8',body:html})
   const file=files.find(f=>f.fileName===url.pathname.slice(1))
   return file?route.fulfill({body:file.code??file.source,contentType:file.code?'application/javascript':'text/css'}):route.abort()
 })
 await page.goto('http://localhost/')
 const click=name=>page.getByText(name,{exact:true}).filter({visible:true}).last().click()
 const visible=text=>page.getByText(text,{exact:false}).last().waitFor()
 const editor=page.locator('[contenteditable=true]').first()
 await editor.waitFor()
 assert.equal(await page.getByRole('button',{name:'保存草稿'}).isDisabled(),true)
 const preview=page.locator('.preview .body-copy')
 assert.match(await preview.innerText(),/原条款/)
 await editor.click();await page.keyboard.press('Control+End');await page.keyboard.insertText('测试修改')
 await preview.getByText(/测试修改/).waitFor()
 await click('隐私政策');await visible('原隐私政策')
 await click('用户服务协议');await preview.getByText(/测试修改/).waitFor()
 await click('切换测试');await click('继续编辑')
 await click('保存草稿');await visible('已保存草稿')
 await click('查看当前生效内容');await page.locator('.reading').waitFor()
 assert.doesNotMatch(await page.locator('.reading').innerText(),/测试修改/)
 await click('关闭')
 await click('保存并发布');await page.getByRole('button',{name:'确认发布'}).click()
 await visible('当前生效 · V1')
 await click('复制其他小程序协议')
 await page.locator('.el-dialog:visible .el-select').click()
 await click('来源项目');await click('复制到编辑区')
 await preview.getByText(/复制来源正文/).waitFor()
 assert.equal(await page.getByPlaceholder('填写公司全称').inputValue(),'本地测试公司')
 await click('历史版本');await page.locator('.record').filter({hasText:'初始版本'}).getByText('查看').click()
 await click('恢复到编辑区');await click('继续编辑')
 assert.match(await preview.innerText(),/复制来源正文/)
 await click('恢复到编辑区');await page.getByRole('button',{name:'放弃修改'}).click()
 await preview.getByText(/原条款/).waitFor()
 await click('同意记录');await visible('2026-12-22 12:30:00')
 assert.deepEqual(errors,[])
 console.log('PASS editor, preview, unsaved guard, draft, publication, channel copy, history, consents')
 } finally {await browser.close()}
})().catch(e=>{console.error(String(e).slice(0,1100));process.exitCode=1})
