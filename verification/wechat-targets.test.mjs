import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import vm from 'node:vm';
import { readFileSync } from 'node:fs';

const root = new URL('../yudao-mall-uniapp-master/', import.meta.url);
const require = createRequire(new URL('package.json',root));
const {discover, expectedId} = require('./scripts/wechat-targets.cjs');
const api = 'https://server.example/app-api';
const third = { name:'杭州演出', appid:'wx0123456789abcdef', enabled:true, secretEnv:'unused',payAppKey:'private' };
const active = {name:third.name,appid:third.appid,target:third.appid};
const token = 'demo-session';
const ok = data => async () => ({ok:true,status:200,json:async()=>({code:0,data})});

test('a third app is resolved without registration or sending admin credentials',async()=>{
  const jobs=await discover(api,{selector:third.appid,token},async(url,opts)=>{
    assert.equal(url,api+'/ticket/catalog?appid='+third.appid);
    assert.equal(opts.headers.Authorization,undefined);
    assert.equal(opts.headers['tenant-id'],'1');
    return ok({channel:third})();
  });
  assert.deepEqual(jobs,[active]);
  assert.equal(expectedId(jobs[0].target),third.appid);
  assert.throws(()=>expectedId('../bad'),/无效/);
});

test('only enabled apps are returned, and server-only fields stay out of release data',async()=>{
  const jobs=await discover(api,{token,list:true},async(url,opts)=>{
    assert.equal(url,'https://server.example/admin-api/ticket/channel/list');
    assert.equal(opts.redirect,'error');
    assert.equal(opts.headers.Authorization,'Bearer '+token);
    return ok([{...third,enabled:0},third,{...third,enabled:false}])();
  });
  assert.deepEqual(jobs,[active]);
  const data=[third,{name:'另一个演出',appid:'wx1111222233334444',enabled:1}];
  assert.deepEqual(await discover(api,{token,selector:third.name},ok(data)),[active]);
  assert.equal((await discover(api,{token,allEnabled:true},ok(data))).length,2);
});

test('ambiguous names, ID mismatch, disabled apps and untrusted folder names stop selection',async()=>{
  await assert.rejects(discover(api,{token,selector:third.name},ok([third,{...third,appid:'wx1111222233334444'}])),/重名/);
  await assert.rejects(discover(api,{token,list:true},ok([third,third])),/重复/);
  await assert.rejects(discover(api,{selector:third.appid},ok({channel:{...third,appid:'wx1111222233334444'}})),/不一致/);
  await assert.rejects(discover(api,{token,list:true},ok([{...third,enabled:false}])),/没有已启用/);
  await assert.rejects(discover(api,{token,list:true},ok([{...third,appid:'../path'}])),/信息异常/);
  await assert.rejects(discover(api,{token,allEnabled:true,selector:third.appid},ok([])),/单独/);
});
test('authentication failures do not silently fall back to local upload targets',async()=>{
  await assert.rejects(discover(api,{list:true},ok([])),/TICKET_ADMIN_TOKEN/);
  await assert.rejects(discover(api,{token,list:true},async()=>({status:403,ok:false})),/权限/);
});

test('a failed ticket image uses only the current channel banner and a neutral fallback',()=>{
  const file=readFileSync(new URL('ticket/TicketCover.vue',root),'utf8');
  const source=file.split('<script setup>')[1].split('</script>')[0].replace(/^import .*;$/gm,'');
  let changed;
  const props={src:'poster.jpg',banner:'own.jpg'};
  const ctx=vm.createContext({defineProps:()=>props,ref:value=>({value}),computed:get=>({get value(){return get()}}),watch:(_,callback)=>{changed=callback;}});
  vm.runInContext(source+'\nglobalThis.view={failed,current}',ctx);
  const {failed,current}=ctx.view;
  assert.equal(current.value,props.src);
  failed.value.push(props.src);
  assert.equal(current.value,props.banner);
  failed.value.push(props.banner);
  assert.equal(current.value,undefined);
  props.src='poster2.jpg';
  changed();
  assert.equal(current.value,props.src);
  assert.match(file,/TicketIcon/);
  for(const name of ['home','tickets','buy','mine']){
    const body=readFileSync(new URL('pages/ticket/'+name+'.vue',root),'utf8');
    assert.doesNotMatch(body,/changan-hero|千古情|桂林|长安/);
  }
});
