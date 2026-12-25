const fs = require('node:fs');
const path = require('node:path');
const unusedArtwork = require('../manifest.json')['mp-weixin'].packOptions.ignore
  .filter(rule => rule.type === 'file' && /^static\/ticket\/art\/[\w.-]+\.(png|jpg)$/.test(rule.value))
  .map(rule => rule.value);

function pruneUnusedArtwork(output) {
  const root = fs.realpathSync(path.resolve(output));
  const source = fs.realpathSync(path.resolve(__dirname, '..'));
  if (root === source || root.startsWith(source + path.sep)) throw new Error('Expected a compiled output outside the source directory');
  if (!fs.existsSync(path.join(root, 'app.js')) || !fs.existsSync(path.join(root, 'project.config.json'))) throw new Error('Not a compiled WeChat project');
  function check(directory) {
    for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
      const file = path.join(directory, entry.name);
      if (entry.isDirectory()) check(file);
      else if (/\.(js|wxml|wxss)$/.test(file)) {
        const code = fs.readFileSync(file, 'utf8');
        for (const artwork of unusedArtwork) if (code.includes(artwork)) throw new Error('An excluded artwork is still referenced: ' + artwork);
      }
    }
  }
  check(root);
  let removed = 0;
  for (const artwork of unusedArtwork) {
    const file = path.resolve(root, artwork);
    if (!file.startsWith(root + path.sep)) throw new Error('Invalid generated asset path');
    if (fs.existsSync(file)) { fs.unlinkSync(file); removed++; }
  }
  return { removed, originalsPreserved: true };
}
module.exports = { pruneUnusedArtwork };
if (require.main === module) console.log(JSON.stringify(pruneUnusedArtwork(process.argv[2])));
