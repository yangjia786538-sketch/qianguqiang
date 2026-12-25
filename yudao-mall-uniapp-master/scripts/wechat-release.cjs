const path = require('node:path');
const { spawnSync } = require('node:child_process');
const fs = require('node:fs');
const { expectedId } = require('./wechat-targets.cjs');

// Public production endpoint. Local development keeps its existing API settings.
const RELEASE_API_BASE_URL = 'https://qianguqing.cn/app-api';
module.exports = { RELEASE_API_BASE_URL };

if (require.main === module) {
  const root = path.resolve(__dirname, '..');
  const target = process.argv[2];
  const appid = target && expectedId(target);
  if (target && !process.env.UNI_OUTPUT_DIR) {
    throw new Error('请使用指定小程序的构建命令');
  }
  const output = process.env.UNI_OUTPUT_DIR || path.resolve(root, '../verification/mp-weixin-cloud');
  const env = { ...process.env, VITE_QGQ_API_BASE_URL: RELEASE_API_BASE_URL, UNI_OUTPUT_DIR: output };
  const build = spawnSync(process.execPath, [path.join(__dirname, 'uni.cjs'), 'build', '-p', 'mp-weixin'], { cwd: root, env, stdio: 'inherit' });
  if (build.error) throw build.error;
  if (build.status !== 0) process.exit(build.status || 1);
  if (target) {
    // WeChat reads the AppID from the compiled project. Never rewrite the shared manifest.
    const file = path.join(output, 'project.config.json');
    const config = JSON.parse(fs.readFileSync(file, 'utf8'));
    config.appid = appid;
    config.projectname = 'ticket-' + target;
    fs.writeFileSync(file, JSON.stringify(config, null, 2) + '\n');
  }
  const check = spawnSync(process.execPath, [path.join(__dirname, 'check-wechat-package.cjs'), output, target || ''], { cwd: root, env, stdio: 'inherit' });
  if (check.error) throw check.error;
  process.exit(check.status === 0 ? 0 : (check.status || 1));
}
