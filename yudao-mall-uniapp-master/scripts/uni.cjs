const path = require('node:path');
const fs = require('node:fs');

// This project keeps pages.json and manifest.json at its root, rather than in src/.
process.env.UNI_INPUT_DIR = path.resolve(__dirname, '..');
// Import this compiled directory into WeChat DevTools, not the uni-app source root.
if (process.argv.includes('mp-weixin') && !process.env.UNI_OUTPUT_DIR) {
  process.env.UNI_OUTPUT_DIR = path.resolve(__dirname, '../../verification/mp-weixin');
}
if (process.argv.includes('mp-weixin') && process.argv.includes('build')) {
  // Both directories have previously been imported into DevTools. Keep their
  // generated bundles aligned so reopening an older import cannot run old code.
  const compiledOutput = path.resolve(process.env.UNI_OUTPUT_DIR);
  process.once('exit', code => {
    if (code !== 0 || !fs.existsSync(path.join(compiledOutput, 'app.js'))) return;
    require('./package-wechat.cjs').pruneUnusedArtwork(compiledOutput);
  });
  const knownOutputs = [path.resolve(__dirname, '../../verification/mp-weixin'), path.resolve(__dirname, '../../local-run/mp-weixin')];
  if (knownOutputs.includes(compiledOutput)) process.once('exit', code => {
    if (code !== 0 || !fs.existsSync(path.join(compiledOutput, 'app.js'))) return;
    for (const destination of knownOutputs) {
      if (destination === compiledOutput || !fs.existsSync(path.join(destination, 'project.config.json'))) continue;
      for (const entry of fs.readdirSync(compiledOutput)) {
        if (entry === 'project.private.config.json' || entry === 'project.config.json') continue;
        fs.cpSync(path.join(compiledOutput, entry), path.join(destination, entry), { recursive: true, force: true });
      }
      const privatePath = path.join(destination, 'project.private.config.json');
      if (fs.existsSync(privatePath)) {
        const config = JSON.parse(fs.readFileSync(privatePath, 'utf8').replace(/^\uFEFF/, ''));
        config.setting ||= {};
        config.setting.compileHotReLoad = false;
        fs.writeFileSync(privatePath, JSON.stringify(config, null, 2) + '\n');
      }
    }
  });
  const privateConfigPath = path.join(process.env.UNI_OUTPUT_DIR, 'project.private.config.json');
  if (fs.existsSync(privateConfigPath)) {
    const privateConfig = JSON.parse(fs.readFileSync(privateConfigPath, 'utf8').replace(/^\uFEFF/, ''));
    // Replacing a complete compiled bundle is not an incremental edit. Keep the
    // user's settings, but use a full DevTools compile instead of hot reloading it.
    privateConfig.setting ||= {};
    privateConfig.setting.compileHotReLoad = false;
    process.once('exit', () => {
      if (fs.existsSync(path.dirname(privateConfigPath))) {
        fs.writeFileSync(privateConfigPath, JSON.stringify(privateConfig, null, 2) + '\n');
      }
    });
  }
}
require('@dcloudio/vite-plugin-uni/bin/uni.js');
