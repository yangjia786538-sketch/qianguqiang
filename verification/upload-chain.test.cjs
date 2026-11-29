const {test}=require('node:test'); const assert=require('node:assert/strict'); const fs=require('node:fs'); const vm=require('node:vm'); const path=require('node:path');
const root=path.resolve(__dirname,'..'); const admin=path.join(root,'yudao-ui-admin-vue3-master');const ts=require(path.join(admin,'node_modules/typescript'));
function upload(mode,api,axios={}) {
 let source=fs.readFileSync(path.join(admin,'src/components/UploadFile/src/useUpload.ts'),'utf8').replace(/^import[\s\S]*?from ['"][^'"]+['"]\r?\n/gm,'').replaceAll('import.meta.env.VITE_UPLOAD_TYPE',JSON.stringify(mode));
 const output=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS}}).outputText; const exports={};vm.runInNewContext(output,{exports,FileApi:api,config:{base_url:'/admin-api'},axios,Object,Promise});return exports;
}
test('server uploads use same-origin API and tolerate progress events without native browser event',async()=>{
 const seen=[];const u=upload('server',{updateFile:async(data,progress)=>{seen.push(data);progress({loaded:5,total:10,progress:.5});return {code:0,data:'https://example.org/p.png'}}});let progress;
 assert.equal(u.getUploadUrl(),'/admin-api/infra/file/upload');const file={name:'cover.png'};
 const result=await u.useUpload().httpRequest({file,onProgress:e=>{progress=e.percent}});assert.equal(progress,50);assert.equal(result.data,'https://example.org/p.png');assert.equal(seen[0].file,file);
});
test('storage or business failures never report upload success',async()=>{
 const u=upload('server',{updateFile:async()=>({code:500,msg:'failed'})});await assert.rejects(u.useUpload().httpRequest({file:{}}));
});
test('direct uploads await file metadata persistence and propagate its failure',async()=>{
 const u=upload('client',{getFilePresignedUrl:async()=>({uploadUrl:'https://example.org/upload',url:'https://example.org/p.png'}),createFile:async()=>{throw Error('metadata failed')}},{put:async()=>({})});
 await assert.rejects(u.useUpload().httpRequest({file:{name:'p.png',type:'image/png',size:4}}),/metadata failed/);
});
test('multipart API sends real FormData and omits absent directory',async()=>{
 const source=fs.readFileSync(path.join(admin,'src/api/infra/file/index.ts'),'utf8').replace(/^import .*\r?\n/gm,'');const code=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS}}).outputText;const exports={};let sent;
 vm.runInNewContext(code,{exports,FormData,request:{upload:async x=>{sent=x;return {code:0}}}});
 const file=new Blob(['image'],{type:'image/png'});await exports.updateFile({file});assert.ok(sent.data instanceof FormData);assert.equal(sent.data.get('directory'),null);assert.equal(await sent.data.get('file').text(),'image');
 await exports.updateFile({file,directory:'ticket'});assert.equal(sent.data.get('directory'),'ticket');
});
