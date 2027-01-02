import { chromium } from 'playwright';
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const outDir = path.resolve(__dirname, '../screenshots');
fs.mkdirSync(outDir, { recursive: true });

const server = spawn('npx', ['vite', 'preview', '--host', '127.0.0.1', '--port', '4173', '--strictPort'], {
  cwd: path.resolve(__dirname, '..'),
  stdio: 'inherit',
});

async function waitForServer(url, timeoutMs = 20000) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    try {
      const r = await fetch(url);
      if (r.ok) return;
    } catch {
      // retry
    }
    await new Promise((r) => setTimeout(r, 300));
  }
  throw new Error('Vite preview did not start in time.');
}

try {
  await waitForServer('http://127.0.0.1:4173/Komnibus/');
  const browser = await chromium.launch();
  const tabs = ['home', 'library', 'pulllist', 'guides', 'sources'];

  // Portrait iPad Pro 11 (834x1194)
  const pCtx = await browser.newContext({ viewport: { width: 834, height: 1194 }, deviceScaleFactor: 2 });
  const pPage = await pCtx.newPage();
  for (const tab of tabs) {
    await pPage.goto(`http://127.0.0.1:4173/Komnibus/?tab=${tab}&theme=dark`, { waitUntil: 'networkidle' });
    await pPage.waitForTimeout(800);
    await pPage.screenshot({ path: path.join(outDir, `web-${tab}-portrait.png`) });
  }
  await pPage.goto('http://127.0.0.1:4173/Komnibus/?tab=home&theme=light', { waitUntil: 'networkidle' });
  await pPage.waitForTimeout(800);
  await pPage.screenshot({ path: path.join(outDir, 'web-home-light-portrait.png') });
  await pCtx.close();

  // Landscape iPad Pro 11 (1194x834)
  const lCtx = await browser.newContext({ viewport: { width: 1194, height: 834 }, deviceScaleFactor: 2 });
  const lPage = await lCtx.newPage();
  for (const tab of tabs) {
    await lPage.goto(`http://127.0.0.1:4173/Komnibus/?tab=${tab}&theme=dark`, { waitUntil: 'networkidle' });
    await lPage.waitForTimeout(800);
    await lPage.screenshot({ path: path.join(outDir, `web-${tab}-landscape.png`) });
  }
  await lCtx.close();

  await browser.close();
  console.log('Saved all 11 iPad screenshots to', outDir);
} finally {
  server.kill('SIGTERM');
}
