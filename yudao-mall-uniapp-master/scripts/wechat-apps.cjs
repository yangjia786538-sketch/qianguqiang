const fs = require('node:fs');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const { parseArgs } = require('node:util');
const apps = require('./wechat-apps.json');
const { discover, printApps } = require('./wechat-targets.cjs');
const { RELEASE_API_BASE_URL } = require('./wechat-release.cjs');
const root = path.resolve(__dirname, '..');
const outputRoot = path.resolve(root, '../verification/wechat-releases');

function selectApps(target) {
  const names = Object.keys(apps);
  if (new Set(names.map(k => apps[k].appid)).size !== names.length) throw new Error('小程序 AppID 重复');
  if (target === 'all') return names;
  if (!Object.hasOwn(apps, target)) throw new Error('未知小程序 ' + target);
  return [target];
}

function reserveVersion(base, date, requested) {
  fs.mkdirSync(base, { recursive: true });
  if (requested && !/^\d{1,10}(\.\d{1,10}){1,3}$/.test(requested)) throw new Error('版本号格式错误');
  // Continue the sequence used by the earlier manual releases.
  const prefix = '1.0.' + date + '.';
  let serial = 1;
  const legacy = path.resolve(base, '../../local-run');
  if (fs.existsSync(legacy)) {
    for (const name of fs.readdirSync(legacy)) {
      const match = /^wechat-.+-(\d{8})-r(\d{1,10})$/.exec(name);
      if (match?.[1] === date && fs.existsSync(path.join(legacy, name, 'upload-receipt.json'))) {
        serial = Math.max(serial, Number(match[2]) + 1);
      }
    }
  }
  for (const name of fs.readdirSync(base)) {
    if (name.startsWith(prefix) && /^\d{1,10}$/.test(name.slice(prefix.length))) {
      serial = Math.max(serial, Number(name.slice(prefix.length)) + 1);
    }
  }
  for (;;) {
    const version = requested || prefix + serial++;
    try {
      fs.mkdirSync(path.join(base, version));
      return version;
    } catch (e) {
      if (e.code !== 'EEXIST' || requested) throw e;
    }
  }
}

function run(exe, args, env, capture = false) {
  const result = spawnSync(exe, args, {
    cwd: root, env: { ...process.env, ...env }, windowsHide: true,
    encoding: 'utf8', stdio: capture ? 'pipe' : 'inherit',
  });
  if (result.error) throw result.error;
  if (capture) {
    process.stdout.write(result.stdout || '');
    process.stderr.write(result.stderr || '');
  }
  if (result.status !== 0) throw new Error('命令失败，已停止后续操作');
  return (result.stdout || '') + (result.stderr || '');
}

function locateCli() {
  const candidates = [
    process.env.WECHAT_CLI,
    'E:/toos/微信开发者工具/微信web开发者工具/cli.bat',
    'C:/Program Files (x86)/Tencent/微信web开发者工具/cli.bat',
    'C:/Program Files/Tencent/微信web开发者工具/cli.bat',
    '/Applications/wechatwebdevtools.app/Contents/MacOS/cli',
  ];
  const cli = candidates.find(file => file && fs.existsSync(file));
  if (!cli) throw new Error('找不到微信开发者工具，请将 WECHAT_CLI 设置为官方 CLI 路径');
  return path.resolve(cli);
}

function upload(cli, job, version, desc) {
  const { target, project, appid, receipt } = job;
  run(process.execPath, ['scripts/check-wechat-package.cjs', project, target]);
  if (fs.existsSync(receipt)) throw new Error('该版本已有上传回执');
  const log = process.platform === 'win32'
    ? run('powershell.exe', ['-NoProfile', '-NonInteractive', '-Command',
        '[Console]::OutputEncoding=[System.Text.Encoding]::UTF8; & $env:WX_CLI upload --project $env:WX_PROJECT --version $env:WX_VERSION --desc $env:WX_DESC --info-output $env:WX_RECEIPT; exit $LASTEXITCODE'],
      { WX_CLI: cli, WX_PROJECT: project, WX_VERSION: version, WX_DESC: desc, WX_RECEIPT: receipt }, true)
    : run(cli, ['upload', '--project', project, '--version', version, '--desc', desc, '--info-output', receipt], {}, true);
  const actual = log.match(/Using AppID:\s*(wx[0-9a-f]{16})/i)?.[1];
  const size = JSON.parse(fs.readFileSync(receipt, 'utf8').replace(/^\uFEFF/, '')).size?.total;
  if (actual !== appid || !(size > 0)) throw new Error('上传结果未能核实，请先核对微信版本管理和回执');
  return size;
}

async function main() {
  const { values, positionals } = parseArgs({ allowPositionals: true, options: {
    version: { type: 'string' }, desc: { type: 'string' }, 'dry-run': { type: 'boolean' },
    'all-enabled': { type: 'boolean' },
  } });
  const [action, target, selector] = positionals;
  const remote = target === 'remote';
  if (!['build','upload','list'].includes(action) || !target ||
      positionals.length > (remote && action !== 'list' ? 3 : 2) ||
      (!remote && (action === 'list' || values['all-enabled']))) throw new Error('请核对小程序打包命令');
  const token = process.env.TICKET_ADMIN_TOKEN?.trim();
  // The CLI and the compiler never need the administration session.
  delete process.env.TICKET_ADMIN_TOKEN;
  const targets = remote
    ? await discover(RELEASE_API_BASE_URL, {selector,token,allEnabled:values['all-enabled'],list:action==='list'})
    : selectApps(target).map(key => ({target:key, ...apps[key]}));
  if (action === 'list') return printApps(targets);
  const desc = values.desc || '优化演出门票展示与购票体验';
  if (!/^[\p{L}\p{N} ，。；、：,.·（）_-]{1,100}$/u.test(desc)) throw new Error('版本说明请使用中英文、数字及常用标点，最多100字');
  const dryRun = values['dry-run'] || process.env.npm_config_dry_run === 'true';
  const cli = action === 'upload' && !dryRun ? locateCli() : null;
  const date = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(new Date()).replaceAll('-', '');
  const version = reserveVersion(outputRoot, date, values.version);
  const dir = path.join(outputRoot, version);
  const jobs = targets.map(app => ({
    ...app, project: path.join(dir, app.target),
    receipt: path.join(dir, app.target + '-receipt.json'), status: 'pending',
  }));
  function record() {
    fs.writeFileSync(path.join(dir, 'release.json'), JSON.stringify({
      version, desc, mode: cli ? 'upload' : 'build', api: RELEASE_API_BASE_URL, jobs,
    }, null, 2) + '\n');
  }
  console.log(version, dir, cli ? '上传开发版本' : '仅构建，不上传');
  record();
  // Finish validation for every target before starting any external upload.
  for (const job of jobs) {
    console.log(job.name, job.appid, job.project);
    run(process.execPath, ['scripts/wechat-release.cjs', job.target], { UNI_OUTPUT_DIR: job.project });
    job.status = 'built';
    record();
  }
  if (!cli) return;
  for (const job of jobs) {
    job.status = 'upload-unverified';
    record();
    job.bytes = upload(cli, job, version, desc);
    job.status = 'uploaded';
    record();
    console.log(job.name, version, '上传成功，体验版选择请在微信公众平台核实');
  }
}

module.exports = { selectApps, reserveVersion };
if (require.main === module) main().catch(error => {
  console.error(error.message);
  process.exitCode = 1;
});
