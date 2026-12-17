import { getStore } from './store.js';
import { getIceServers } from './ice.js';

export const ONLINE_WINDOW_MS = 75_000;
const ID_RE = /^[A-Za-z0-9_-]{8,64}$/;
const MAX_MESSAGES_PER_SEND = 50;
const MAX_MESSAGE_BYTES = 24_000;

export class HttpError extends Error {
  constructor(status, code) {
    super(code);
    this.status = status;
    this.code = code;
  }
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

export function cleanName(name) {
  if (typeof name !== 'string') return '';
  // Strip control / bidi-override characters, collapse whitespace.
  return name
    .replace(/[\u0000-\u001f\u007f\u202a-\u202e\u2066-\u2069]/g, '')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 40);
}

async function authenticate(body) {
  const { id, secret } = body || {};
  if (typeof id !== 'string' || !ID_RE.test(id)) throw new HttpError(400, 'bad_id');
  if (typeof secret !== 'string' || secret.length < 16 || secret.length > 128) {
    throw new HttpError(400, 'bad_secret');
  }
  const user = await getStore().getUser(id);
  if (!user) throw new HttpError(401, 'not_registered');
  if (user.secret !== secret) throw new HttpError(403, 'forbidden');
  return { id, user };
}

export async function register(body) {
  const { id, secret } = body || {};
  const name = cleanName(body?.name);
  if (typeof id !== 'string' || !ID_RE.test(id)) throw new HttpError(400, 'bad_id');
  if (typeof secret !== 'string' || secret.length < 16 || secret.length > 128) {
    throw new HttpError(400, 'bad_secret');
  }
  if (!name) throw new HttpError(400, 'bad_name');
  const store = getStore();
  const existing = await store.getUser(id);
  if (existing && existing.secret !== secret) throw new HttpError(403, 'forbidden');
  await store.saveUser(id, { secret, name });
  await store.touch(id, Date.now());
  return { ok: true, id, name, iceServers: await getIceServers() };
}

// Long poll. `ack` = highest seq the client has processed; everything up to
// it is deleted and newer messages are returned (redelivered until acked).
export async function poll(body, { signal } = {}) {
  const { id } = await authenticate(body);
  const store = getStore();
  await store.touch(id, Date.now());
  const wait = Math.max(0, Math.min(Number(body.wait) || 0, 25));
  const interval = body.fast ? 300 : 1500;
  const deadline = Date.now() + wait * 1000;
  const ack = Math.max(0, Math.floor(Number(body.ack) || 0));
  for (;;) {
    const { messages, seq } = await store.fetch(id, ack);
    if (messages.length > 0 || Date.now() + interval > deadline || signal?.aborted) {
      return { messages, seq, now: Date.now() };
    }
    await sleep(interval);
  }
}

export async function send(body) {
  const { id, user } = await authenticate(body);
  const to = body.to;
  if (typeof to !== 'string' || !ID_RE.test(to)) throw new HttpError(400, 'bad_to');
  const list = Array.isArray(body.messages) ? body.messages : [];
  if (list.length === 0 || list.length > MAX_MESSAGES_PER_SEND) throw new HttpError(400, 'bad_messages');
  const now = Date.now();
  const stamped = list.map((m) => {
    if (!m || typeof m !== 'object' || typeof m.type !== 'string') throw new HttpError(400, 'bad_message');
    if (JSON.stringify(m).length > MAX_MESSAGE_BYTES) throw new HttpError(413, 'too_large');
    return { ...m, from: id, fromName: user.name, ts: now };
  });
  const store = getStore();
  const target = await store.getUser(to);
  if (!target) throw new HttpError(404, 'unknown_user');
  await store.push(to, stamped);
  const online = (await store.online(now - ONLINE_WINDOW_MS)).some((u) => u.id === to);
  return { ok: true, online };
}

export async function users(body) {
  const { id } = await authenticate(body);
  const store = getStore();
  await store.touch(id, Date.now());
  const list = await store.online(Date.now() - ONLINE_WINDOW_MS);
  return {
    users: list
      .filter((u) => u.id !== id)
      .map(({ id: uid, name }) => ({ id: uid, name }))
      .sort((a, b) => a.name.localeCompare(b.name, 'fa')),
  };
}

export async function offline(body) {
  const { id } = await authenticate(body);
  await getStore().setOffline(id);
  return { ok: true };
}

export async function ice(body) {
  await authenticate(body);
  return { iceServers: await getIceServers() };
}
