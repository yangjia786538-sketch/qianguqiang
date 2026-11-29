const fs=require('node:fs');const crypto=require('node:crypto');
(async()=>{
 const base='http://127.0.0.1:5173/admin-api';const headers={'tenant-id':'1'};
 const login=await (await fetch(base+'/system/auth/login',{method:'POST',headers:{...headers,'Content-Type':'application/json'},body:JSON.stringify({username:'admin',password:process.env.QGQ_TEST_ADMIN_PASSWORD,captchaVerification:''})})).json();
 if(login.code!==0) throw Error('Login precondition failed: '+login.code);
 const auth={...headers,Authorization:'Bearer '+login.data.accessToken};let uploaded;
 try {
  const bytes=fs.readFileSync('yudao-mall-uniapp-master/static/ticket/icons/home.png');const name='upload-check 空格+百分号%.png';const form=new FormData();form.append('file',new Blob([bytes],{type:'image/png'}),name);form.append('directory','verification');
  const response=await fetch(base+'/infra/file/upload',{method:'POST',headers:auth,body:form});const result=await response.json();if(result.code!==0)throw Error('Upload failed: '+result.code+' '+result.msg);uploaded=result.data;
  if(!uploaded.startsWith('http://127.0.0.1:48080/admin-api/infra/file/4/get/'))throw Error('Unexpected storage URL: '+uploaded);
  for(const url of [uploaded,uploaded.replace('127.0.0.1:48080','127.0.0.1:5173')]) {
   const r=await fetch(url);if(!r.ok||!r.headers.get('content-type')?.startsWith('image/png'))throw Error('Image response failed: '+r.status);
   const actual=Buffer.from(await r.arrayBuffer());if(!actual.equals(bytes))throw Error('Image bytes changed');
  }
  console.log(JSON.stringify({upload:true,directDisplay:true,proxyDisplay:true,bytes:bytes.length,specialFilename:true}));
  const page=await (await fetch(base+'/infra/file/page?pageNo=1&pageSize=10&name='+encodeURIComponent(name),{headers:auth})).json();
  const file=page.data?.list?.find(x=>x.url===uploaded&&x.configId===4);
  if(file){const deletion=await (await fetch(base+'/infra/file/delete?id='+file.id,{method:'DELETE',headers:auth})).json();if(deletion.code!==0)throw Error('Test image cleanup failed');console.log('Test upload removed.');}
 } finally {
  try {
   const page=await (await fetch(base+'/infra/file/page?pageNo=1&pageSize=100&path=verification%2F',{headers:auth})).json();
   for(const file of page.data?.list||[]) if(file.configId===4 && file.name==='upload-check 空格+百分号%.png' && file.path.startsWith('verification/')) await fetch(base+'/infra/file/delete?id='+file.id,{method:'DELETE',headers:auth});
  } finally {await fetch(base+'/system/auth/logout',{method:'POST',headers:auth});}
 }
})().catch(e=>{console.error(e.message);process.exitCode=1});
