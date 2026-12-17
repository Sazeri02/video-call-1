// Runs the backend against a real Redis through a tiny Upstash-compatible
// REST shim (POST /pipeline). Skipped when redis-server is not installed.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { spawn, spawnSync } from 'node:child_process';
import http from 'node:http';
import net from 'node:net';

const hasRedis = spawnSync('redis-server', ['--version']).status === 0;
let redisProc;
let shim;
const PORT = 16379 + Math.floor(Math.random() * 1000);

function encode(args) {
  let out = `*${args.length}\r\n`;
  for (const a of args) {
    const s = String(a);
    out += `$${Buffer.byteLength(s)}\r\n${s}\r\n`;
  }
  return out;
}

// Minimal RESP2 parser (enough for the replies our commands produce).
function parse(buf, pos = 0) {
  const type = String.fromCharCode(buf[pos]);
  const end = buf.indexOf('\r\n', pos);
  if (end < 0) return null;
  const line = buf.toString('utf8', pos + 1, end);
  const next = end + 2;
  if (type === '+') return { value: line, pos: next };
  if (type === '-') return { value: { error: line }, pos: next };
  if (type === ':') return { value: Number(line), pos: next };
  if (type === '$') {
    const len = Number(line);
    if (len < 0) return { value: null, pos: next };
    if (buf.length < next + len + 2) return null;
    return { value: buf.toString('utf8', next, next + len), pos: next + len + 2 };
  }
  if (type === '*') {
    const n = Number(line);
    if (n < 0) return { value: null, pos: next };
    const arr = [];
    let p = next;
    for (let i = 0; i < n; i++) {
      const r = parse(buf, p);
      if (!r) return null;
      arr.push(r.value);
      p = r.pos;
    }
    return { value: arr, pos: p };
  }
  throw new Error('bad resp ' + type);
}

function runPipeline(commands) {
  return new Promise((resolve, reject) => {
    const sock = net.connect(PORT, '127.0.0.1');
    let buf = Buffer.alloc(0);
    const results = [];
    sock.on('data', (d) => {
      buf = Buffer.concat([buf, d]);
      for (;;) {
        if (buf.length === 0) break;
        const r = parse(buf);
        if (!r) break;
        results.push(r.value);
        buf = buf.subarray(r.pos);
      }
      if (results.length === commands.length) {
        sock.end();
        resolve(results.map((v) => (v && v.error ? { error: v.error } : { result: v })));
      }
    });
    sock.on('error', reject);
    sock.write(commands.map(encode).join(''));
  });
}

before(async () => {
  if (!hasRedis) return;
  redisProc = spawn('redis-server', ['--port', String(PORT), '--save', '', '--appendonly', 'no'], { stdio: 'ignore' });
  for (let i = 0; i < 50; i++) {
    try {
      await runPipeline([['PING']]);
      break;
    } catch {
      await new Promise((r) => setTimeout(r, 100));
    }
  }
  shim = http.createServer(async (req, res) => {
    let body = '';
    for await (const c of req) body += c;
    if (req.headers.authorization !== 'Bearer test-token') {
      res.writeHead(401).end();
      return;
    }
    const out = await runPipeline(JSON.parse(body));
    res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify(out));
  });
  await new Promise((r) => shim.listen(0, '127.0.0.1', r));
  process.env.KV_REST_API_URL = `http://127.0.0.1:${shim.address().port}`;
  process.env.KV_REST_API_TOKEN = 'test-token';
});

after(() => {
  shim?.close();
  redisProc?.kill();
});

test('full signaling flow over Redis', { skip: !hasRedis && 'redis-server not installed' }, async () => {
  const { register, poll, send, users, offline } = await import('../lib/core.js');
  const { isPersistent } = await import('../lib/store.js');
  assert.equal(isPersistent(), true);
  const A = { id: 'redis-aaaa-1', secret: 's'.repeat(20), name: 'آرش' };
  const B = { id: 'redis-bbbb-2', secret: 't'.repeat(20), name: 'بهار' };
  await register(A);
  await register(B);
  assert.deepEqual((await users(A)).users, [{ id: B.id, name: 'بهار' }]);

  await send({ ...A, to: B.id, messages: [{ type: 'invite', callId: 'c1' }, { type: 'ice', n: 1 }] });
  let r = await poll({ ...B, wait: 0 });
  assert.deepEqual(r.messages.map((m) => m.type), ['invite', 'ice']);
  assert.equal(r.messages[0].fromName, 'آرش');
  const last = r.messages[1].seq;
  // Redelivered until acknowledged.
  r = await poll({ ...B, wait: 0 });
  assert.equal(r.messages.length, 2);
  r = await poll({ ...B, wait: 0, ack: last });
  assert.equal(r.messages.length, 0);
  // Stale ack larger than the server sequence must not delete new messages.
  await send({ ...A, to: B.id, messages: [{ type: 'x' }] });
  r = await poll({ ...B, wait: 0, ack: 10_000 });
  assert.equal(r.messages.length, 1);

  // Long poll wakes up on a new message.
  const t0 = Date.now();
  const p = poll({ ...B, wait: 5, fast: true, ack: r.messages[0].seq });
  setTimeout(() => send({ ...A, to: B.id, messages: [{ type: 'accept' }] }), 300);
  r = await p;
  assert.equal(r.messages[0].type, 'accept');
  assert.ok(Date.now() - t0 < 2500);

  await offline(B);
  assert.deepEqual((await users(A)).users, []);
});
