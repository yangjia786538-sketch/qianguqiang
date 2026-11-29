const assert=require('node:assert/strict');
(async()=>{
 const root='http://127.0.0.1:5173/admin-api',headers={'tenant-id':'1','Content-Type':'application/json'};
 const login=await(await fetch(root+'/system/auth/login',{method:'POST',headers,body:JSON.stringify({username:'admin',password:process.env.QGQ_TEST_ADMIN_PASSWORD,captchaVerification:''})})).json();assert.equal(login.code,0,'local admin login failed');
 const auth={...headers,Authorization:'Bearer '+login.data.accessToken};
 try{
  const get=async path=>{const data=await(await fetch(root+path,{headers:auth})).json();assert.equal(data.code,0,path);return data.data};
  const channels=await get('/ticket/channel/list');assert.ok(channels.length);const id=channels[0].id;
  assert.ok(Array.isArray(await get('/ticket/refund/list?page=1')));assert.ok(Array.isArray(await get('/ticket/refund/list?page=1&channelId='+id)));
  assert.ok(Array.isArray(await get('/ticket/refund/rules?channelId='+id)));assert.ok(Array.isArray(await get('/ticket/refund/products?channelId='+id)));
  const fee=await(await fetch(root+'/ticket/refund/rule/save',{method:'POST',headers:auth,body:JSON.stringify({channelId:id,productId:0,enabled:true,beforeMinutes:0,feeBps:100,note:'This must be rejected without changing any rule'})})).json();assert.notEqual(fee.code,0,'fee must be rejected');
  const denied=await(await fetch('http://127.0.0.1:48080/app-api/ticket/refund/apply',{method:'POST',headers,body:JSON.stringify({appid:channels[0].appid,orderId:'not-a-real-order',reason:'auth check'})})).json();assert.equal(denied.code,401,'unauthenticated refunds must be rejected');
  console.log(JSON.stringify({adminRefundList:true,sourceFilter:true,ruleRead:true,productRuleTargets:true,nonzeroFeeRejected:true,unauthenticatedApplyRejected:true,realRefundInvoked:false}));
 }finally{await fetch(root+'/system/auth/logout',{method:'POST',headers:auth});}
})().catch(e=>{console.error(e.message);process.exitCode=1});
