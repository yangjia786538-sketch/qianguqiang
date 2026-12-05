const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const root = path.resolve(process.argv[2] || '../../verification/mp-weixin-cloud');
const config = JSON.parse(fs.readFileSync(path.join(root, 'project.config.json'), 'utf8'));
const manifest = JSON.parse(fs.readFileSync(path.join(__dirname, '../manifest.json'), 'utf8'));
assert.equal(config.appid, manifest['mp-weixin'].appid, 'The upload AppID must match the source configuration');
const ignored = new Set(config.packOptions.ignore.filter(rule => rule.type === 'file').map(rule => rule.value));
for (const rule of manifest['mp-weixin'].packOptions.ignore) assert.ok(ignored.has(rule.value), 'An unused large artwork is still included');
let bytes = 0, totalBytes = 0;
function inspect(directory) {
  for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
    const file = path.join(directory, entry.name);
    if (entry.isDirectory()) { inspect(file); continue; }
    const relative = path.relative(root, file).split(path.sep).join('/');
    const size = fs.statSync(file).size;
    totalBytes += size;
    if (!ignored.has(relative)) bytes += size;
    if (/\.(js|wxml|wxss)$/.test(file)) {
      const content = fs.readFileSync(file, 'utf8');
      for (const ignoredPath of ignored) assert.ok(!content.includes(ignoredPath), `Referenced artwork cannot be excluded: ${relative}`);
    }
  }
}
inspect(root);
assert.ok(bytes < 2 * 1024 * 1024, `Source package is still too large: ${bytes} bytes`);
assert.ok(totalBytes < 2 * 1024 * 1024, `Remove unused generated artwork before upload: ${totalBytes} bytes`);
const api = fs.readFileSync(path.join(root, 'ticket/config.js'), 'utf8');
assert.ok(api.includes('https://admin.aigpt.cfd/app-api'), 'Upload package must use the live HTTPS API');
assert.ok(!api.includes('127.0.0.1') && !api.includes('localhost'), 'Local APIs cannot be uploaded');
assert.ok(fs.existsSync(path.join(root, 'ticket/home-cache.js')), 'Homepage cache is missing');
console.log(JSON.stringify({ verified: true, appid: config.appid, estimatedBytes: bytes, actualBytes: totalBytes, excludedUnusedFiles: ignored.size, httpsApi: true }));
