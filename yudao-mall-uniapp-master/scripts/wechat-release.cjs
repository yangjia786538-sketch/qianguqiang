const path = require('node:path');
const { spawnSync } = require('node:child_process');

// Public production endpoint. Local development keeps its existing API settings.
const RELEASE_API_BASE_URL = 'https://admin.xaygn.cn/app-api';
module.exports = { RELEASE_API_BASE_URL };

if (require.main === module) {
  const root = path.resolve(__dirname, '..');
  const output = process.env.UNI_OUTPUT_DIR || path.resolve(root, '../verification/mp-weixin-cloud');
  const env = { ...process.env, VITE_QGQ_API_BASE_URL: RELEASE_API_BASE_URL, UNI_OUTPUT_DIR: output };
  const build = spawnSync(process.execPath, [path.join(__dirname, 'uni.cjs'), 'build', '-p', 'mp-weixin'], { cwd: root, env, stdio: 'inherit' });
  if (build.error) throw build.error;
  if (build.status !== 0) process.exit(build.status || 1);
  const check = spawnSync(process.execPath, [path.join(__dirname, 'check-wechat-package.cjs'), output], { cwd: root, env, stdio: 'inherit' });
  if (check.error) throw check.error;
  process.exit(check.status === 0 ? 0 : (check.status || 1));
}
