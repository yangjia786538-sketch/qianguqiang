const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const root = path.resolve(process.argv[2]);

(async () => {
  const browser = await chromium.launch({ channel: 'chrome', headless: true });
  try {
    for (const width of [320, 375, 430]) {
      const page = await browser.newPage({ viewport: { width, height: 720 }, isMobile: true, hasTouch: true });
      page.setDefaultTimeout(4000);
      await page.route('**/*', route => {
        const url = new URL(route.request().url());
        const file = path.resolve(root, '.' + (url.pathname === '/' ? '/index.html' : url.pathname));
        if (url.origin !== 'http://localhost' || !file.startsWith(root + path.sep) || !fs.existsSync(file)) return route.abort();
        return route.fulfill({ path: file });
      });
      await page.goto('http://localhost/#/pages/ticket/login');
      const row = page.locator('.agreement-row');
      await row.waitFor();
      const checked = () => row.locator('.uni-checkbox-input svg').count();
      assert.equal(await checked(), 0);
      const layout = await row.evaluate(el => Array.from(el.children, c => {
        const rect = c.getBoundingClientRect();
        return [Math.round(rect.left), Math.round(rect.top), Math.round(rect.right)];
      }));
      console.log(width, layout);
      assert.ok(layout.every(([left, ,right]) => left > 0 && right < width));
      await page.screenshot({ path: path.join(__dirname, 'login-h5-' + width + '.png') });
      for (const [index, title] of ['用户服务协议', '隐私政策'].entries()) {
        await row.getByText('《' + title + '》').tap();
        await page.locator('.guide-heading .page-heading').filter({ hasText: title }).waitFor();
        await page.goBack();
        await row.waitFor();
        assert.equal(await checked(), index);
        await row.locator('label,uni-label').first().tap();
        await page.waitForFunction(n => document.querySelectorAll('.agreement-row .uni-checkbox-input svg').length === n, 1 - index);
      }
      await page.close();
    }
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
