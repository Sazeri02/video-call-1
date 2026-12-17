// Starts a scripted peer in headless Chromium (fake camera/mic) and exposes a
// tiny line-based control on stdin: "call <name> [video]", "hangup", "stats", "users".
// Usage: node tools/e2e/peer.mjs http://localhost:3000 "Test Peer" answer
import { createRequire } from 'node:module';
import readline from 'node:readline';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
const require = createRequire(import.meta.url);
const { chromium } = require('playwright');

const [server = 'http://localhost:3000', name = 'Test Peer', mode = 'answer'] = process.argv.slice(2);
const browser = await chromium.launch({ args: ['--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream', '--disable-features=WebRtcHideLocalIpsWithMdns'] });
const page = await browser.newPage();
page.on('console', (m) => console.log(m.text()));
await page.exposeFunction('nodeApi', async (p, body) => {
  const r = await fetch(server + p, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body });
  return await r.text();
});
await page.goto('file://' + path.join(path.dirname(fileURLToPath(import.meta.url)), 'peer.html'));
await page.evaluate((c) => window.start(c), { name, mode, video: true });
const rl = readline.createInterface({ input: process.stdin });
rl.on('line', async (line) => {
  const [cmd, ...rest] = line.trim().split(' ');
  try {
    if (cmd === 'call') await page.evaluate(([n, v]) => window.callUser(n, v), [rest[0], rest[1] === 'video']);
    else if (cmd === 'hangup') await page.evaluate(() => window.hangup());
    else if (cmd === 'stats') console.log(JSON.stringify({ ev: 'stats', ...(await page.evaluate(() => window.stats())) }));
    else if (cmd === 'users') console.log(JSON.stringify({ ev: 'users', users: await page.evaluate(() => window.users()) }));
    else if (cmd === 'quit') { await browser.close(); process.exit(0); }
  } catch (e) { console.log(JSON.stringify({ ev: 'cmd-error', e: String(e) })); }
});
