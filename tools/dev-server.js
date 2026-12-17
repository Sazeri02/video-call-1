// Local development server: serves the same /api handlers as Vercel.
// Usage: node tools/dev-server.js [port]   (in-memory storage unless KV_* env vars are set)
// From the Android emulator the server is reachable at http://10.0.2.2:<port>.
import http from 'node:http';
import { readdirSync } from 'node:fs';
import { fileURLToPath, pathToFileURL } from 'node:url';
import path from 'node:path';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const routes = {};
for (const f of readdirSync(path.join(root, 'api'))) {
  if (f.endsWith('.js')) routes[`/api/${f.slice(0, -3)}`] = await import(pathToFileURL(path.join(root, 'api', f)));
}

const port = Number(process.argv[2] || process.env.PORT || 3000);
http
  .createServer(async (req, res) => {
    const url = new URL(req.url, 'http://localhost');
    const mod = routes[url.pathname];
    const fn = mod?.[req.method];
    if (!fn) {
      res.writeHead(404).end('not found');
      return;
    }
    let body = '';
    for await (const c of req) body += c;
    const ctrl = new AbortController();
    req.on('close', () => ctrl.abort());
    const request = new Request(url, {
      method: req.method,
      headers: req.headers,
      body: req.method === 'GET' ? undefined : body,
      signal: ctrl.signal,
    });
    const response = await fn(request);
    res.writeHead(response.status, Object.fromEntries(response.headers));
    res.end(await response.text());
    if (process.env.LOG) console.log(new Date().toISOString(), req.method, url.pathname, response.status, body.slice(0, 160));
  })
  .listen(port, '0.0.0.0', () => console.log(`didar dev server on http://0.0.0.0:${port}`));
