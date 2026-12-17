import { test, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { resetStoreForTests } from '../lib/store.js';
import { register, poll, send, users, offline, cleanName, HttpError } from '../lib/core.js';
import { POST as registerRoute } from '../api/register.js';
import { GET as healthRoute } from '../api/health.js';

const A = { id: 'aaaaaaaa-1111', secret: 'secret-aaaaaaaaaaaaaaaa', name: 'علی' };
const B = { id: 'bbbbbbbb-2222', secret: 'secret-bbbbbbbbbbbbbbbb', name: 'مریم' };

beforeEach(() => resetStoreForTests());

test('register and list online users', async () => {
  const r = await register(A);
  assert.equal(r.ok, true);
  assert.ok(r.iceServers.length >= 1);
  await register(B);
  const list = await users(A);
  assert.deepEqual(list.users, [{ id: B.id, name: 'مریم' }]);
});

test('cannot hijack an id with a different secret', async () => {
  await register(A);
  await assert.rejects(register({ ...A, secret: 'x'.repeat(20) }), (e) => e instanceof HttpError && e.status === 403);
  await assert.rejects(poll({ id: A.id, secret: 'y'.repeat(20) }), (e) => e.status === 403);
});

test('messages are relayed, stamped and delivered once', async () => {
  await register(A);
  await register(B);
  const res = await send({ ...A, to: B.id, messages: [{ type: 'invite', callId: 'c1', video: true }] });
  assert.equal(res.online, true);
  const got = await poll({ ...B, wait: 0 });
  assert.equal(got.messages.length, 1);
  assert.equal(got.messages[0].type, 'invite');
  assert.equal(got.messages[0].from, A.id);
  assert.equal(got.messages[0].fromName, 'علی');
  // Not acknowledged yet -> redelivered (lost responses are survivable).
  const again = await poll({ ...B, wait: 0 });
  assert.equal(again.messages.length, 1);
  const acked = await poll({ ...B, wait: 0, ack: again.messages[0].seq });
  assert.equal(acked.messages.length, 0);
  await send({ ...A, to: B.id, messages: [{ type: 'a' }, { type: 'b' }] });
  const two = await poll({ ...B, wait: 0, ack: again.messages[0].seq });
  assert.deepEqual(two.messages.map((m) => m.type), ['a', 'b']);
  assert.ok(two.messages[1].seq > two.messages[0].seq);
  // An ack beyond the server's sequence (server reset) does not swallow messages.
  const reset = await poll({ ...B, wait: 0, ack: 999999 });
  assert.equal(reset.messages.length, 2);
});

test('long poll wakes up when a message arrives', async () => {
  await register(A);
  await register(B);
  const started = Date.now();
  const p = poll({ ...B, wait: 5, fast: true });
  setTimeout(() => send({ ...A, to: B.id, messages: [{ type: 'ice', c: 1 }] }), 200);
  const got = await p;
  assert.equal(got.messages.length, 1);
  assert.ok(Date.now() - started < 2000);
});

test('offline removes presence', async () => {
  await register(A);
  await register(B);
  await offline(B);
  assert.deepEqual((await users(A)).users, []);
});

test('validation', async () => {
  await assert.rejects(register({ ...A, name: '   ' }), (e) => e.code === 'bad_name');
  await assert.rejects(register({ ...A, id: 'x' }), (e) => e.code === 'bad_id');
  await register(A);
  await assert.rejects(send({ ...A, to: B.id, messages: [{ type: 'x' }] }), (e) => e.status === 404);
  assert.equal(cleanName('  سلام \u202e دنیا  '), 'سلام دنیا');
});

test('http wrapper returns json errors and results', async () => {
  const bad = await registerRoute(new Request('http://x/api/register', { method: 'POST', body: '{' }));
  assert.equal(bad.status, 400);
  const ok = await registerRoute(new Request('http://x/api/register', { method: 'POST', body: JSON.stringify(A) }));
  assert.equal(ok.status, 200);
  assert.equal((await ok.json()).name, 'علی');
  const h = await healthRoute();
  assert.equal((await h.json()).ok, true);
});
