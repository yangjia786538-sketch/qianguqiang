import assert from 'node:assert/strict';
import test from 'node:test';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';

const dir = fileURLToPath(new URL('../yudao-mall-uniapp-master/scripts/',import.meta.url));
const require = createRequire(path.join(dir,'wechat-apps.cjs'));
const apps = require('./wechat-apps.json');
const {selectApps} = require('./wechat-apps.cjs');

test('all production packages use the qianguqing API', () => {
  assert.equal(require('./wechat-release.cjs').RELEASE_API_BASE_URL, 'https://qianguqing.cn/app-api');
});

test('targets map to the agreed WeChat IDs and unknown targets fail',()=>{
  assert.deepEqual(selectApps('all'),['changan','guilin']);
  assert.deepEqual(selectApps('guilin'),['guilin']);
  assert.equal(apps.guilin.appid,'wx85c1113f3ac04a94');
  assert.equal(apps.changan.appid,'wx21b9dea7124de95a');
  assert.throws(()=>selectApps('other'),/未知小程序/);
});

function simulate({dry=false,failBuild=false,wrongId=false,remote=false}={}) {
  const calls=[];
  let record;
  const fakeFs={
    existsSync: file=>file==='fake-cli',
    mkdirSync(){},readdirSync:()=>[],
    writeFileSync:(_,json)=>{record=JSON.parse(json);},
    readFileSync:()=>JSON.stringify({size:{total:1234}}),
  };
  const fakeSpawn=(_,args,{env})=>{
    assert.ok(!('TICKET_ADMIN_TOKEN' in env));
    const target=args.at(-1);
    if(env.WX_CLI){
      const app=path.basename(env.WX_PROJECT);
      calls.push('upload '+app);
      const id=apps[wrongId?'guilin':app]?.appid || app;
      return {status:0,stdout:'Using AppID: '+id};
    }
    const build=args[0]==='scripts/wechat-release.cjs';
    calls.push((build?'build ':'check ')+target);
    return {status:build && target==='guilin' && failBuild ? 1:0};
  };
  const mockRequire=id=>({
    'node:fs':fakeFs, 'node:child_process':{spawnSync:fakeSpawn},
    'node:util':{parseArgs:()=>({values:{'dry-run':dry},positionals:remote ? ['upload','remote','杭州演出'] : ['upload','all']})},
    './wechat-targets.cjs':{discover:(api,options)=>{
      assert.equal(options.token,'test-token');
      return require('./wechat-targets.cjs').discover(api,options,async()=>({
        ok:true,status:200,json:async()=>({code:0,data:[{name:'杭州演出',appid:'wx0123456789abcdef',enabled:true,secretEnv:'private'}]}),
      }));
    }},
  }[id] ?? require(id));
  const ctx={__dirname:dir,require:mockRequire,module:{},console:{log(){}},
    process:{platform:'win32',env:{WECHAT_CLI:'fake-cli',TICKET_ADMIN_TOKEN:'test-token'},stdout:{write(){}},stderr:{write(){}}}};
  vm.runInNewContext(fs.readFileSync(path.join(dir,'wechat-apps.cjs'),'utf8'),ctx);
  return {run:ctx.main,calls,record:()=>record};
}

test('remote third app uses its own folder and simulated CLI without exposing an admin session',async()=>{
  const s=simulate({remote:true});
  await s.run();
  assert.deepEqual(s.calls,['build wx0123456789abcdef','check wx0123456789abcdef','upload wx0123456789abcdef']);
  assert.equal(s.record().jobs[0].status,'uploaded');
  assert.equal(path.basename(s.record().jobs[0].project),'wx0123456789abcdef');
  assert.doesNotMatch(JSON.stringify(s.record()),/private|test-token/);
});
test('dry runs only build, even with a CLI available',async()=>{
  const s=simulate({dry:true});
  await s.run();
  assert.deepEqual(s.calls,['build changan','build guilin']);
  assert.equal(s.record().mode,'build');
});
test('a failed second build prevents both uploads',async()=>{
  const s=simulate({failBuild:true});
  await assert.rejects(s.run,/失败/);
  assert.deepEqual(s.calls,['build changan','build guilin']);
});
test('an unexpected receipt AppID stops batch upload before the next app',async()=>{
  const s=simulate({wrongId:true});
  await assert.rejects(s.run,/未能核实/);
  assert.equal(s.record().jobs[0].status,'upload-unverified');
  assert.ok(!s.calls.includes('upload guilin'));
});
test('both package checks run again before their respective uploads',async()=>{
  const s=simulate();
  await s.run();
  assert.deepEqual(s.calls,['build changan','build guilin','check changan','upload changan','check guilin','upload guilin']);
  assert.ok(s.record().jobs.every(job=>job.status==='uploaded' && job.bytes===1234));
});
