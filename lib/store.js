// Storage layer. In production this talks to Upstash Redis over its REST API
// (add "Upstash for Redis" from the Vercel Marketplace; it sets the
// KV_REST_API_URL / KV_REST_API_TOKEN or UPSTASH_REDIS_REST_* env vars).
// Without those variables an in-memory store is used, which is only suitable
// for local development and tests (Vercel instances do not share memory).

const ONLINE_KEY = 'didar:online';
const userKey = (id) => `didar:user:${id}`;
const inboxKey = (id) => `didar:inbox:${id}`;
const seqKey = (id) => `didar:seq:${id}`;
const INBOX_TTL_SEC = 120;

function redisConfig() {
  const url = process.env.KV_REST_API_URL || process.env.UPSTASH_REDIS_REST_URL;
  const token = process.env.KV_REST_API_TOKEN || process.env.UPSTASH_REDIS_REST_TOKEN;
  return url && token ? { url: url.replace(/\/$/, ''), token } : null;
}

class RedisStore {
  constructor({ url, token }) {
    this.url = url;
    this.token = token;
  }

  async pipeline(commands) {
    const res = await fetch(`${this.url}/pipeline`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${this.token}`, 'Content-Type': 'application/json' },
      body: JSON.stringify(commands),
    });
    if (!res.ok) throw new Error(`redis http ${res.status}`);
    const out = await res.json();
    return out.map((r) => {
      if (r.error) throw new Error(`redis: ${r.error}`);
      return r.result;
    });
  }

  async getUser(id) {
    const [arr] = await this.pipeline([['HGETALL', userKey(id)]]);
    if (!arr || arr.length === 0) return null;
    const obj = {};
    for (let i = 0; i < arr.length; i += 2) obj[arr[i]] = arr[i + 1];
    return obj;
  }

  async saveUser(id, fields) {
    const flat = Object.entries(fields).flat();
    await this.pipeline([
      ['HSET', userKey(id), ...flat],
      ['EXPIRE', userKey(id), 60 * 60 * 24 * 60],
    ]);
  }

  async touch(id, nowMs) {
    await this.pipeline([['ZADD', ONLINE_KEY, nowMs, id]]);
  }

  async setOffline(id) {
    await this.pipeline([['ZREM', ONLINE_KEY, id]]);
  }

  async online(sinceMs) {
    const [ids] = await this.pipeline([
      ['ZREMRANGEBYSCORE', ONLINE_KEY, '-inf', sinceMs - 1],
      ['ZRANGEBYSCORE', ONLINE_KEY, sinceMs, '+inf'],
    ]).then((r) => [r[1]]);
    if (!ids || ids.length === 0) return [];
    const res = await this.pipeline(ids.map((id) => ['HMGET', userKey(id), 'name', 'busy']));
    return ids
      .map((id, i) => ({ id, name: res[i]?.[0], busy: res[i]?.[1] === '1' }))
      .filter((u) => u.name);
  }

  // Inbox = sorted set scored by a per-user sequence number. Messages stay
  // until the client acknowledges them, so a poll response lost on a bad
  // network is simply delivered again on the next poll.
  async push(id, messages) {
    const [last] = await this.pipeline([
      ['INCRBY', seqKey(id), messages.length],
      ['EXPIRE', seqKey(id), 60 * 60 * 24 * 60],
    ]);
    const first = Number(last) - messages.length + 1;
    const args = [];
    messages.forEach((m, i) => args.push(first + i, JSON.stringify({ ...m, seq: first + i })));
    await this.pipeline([
      ['ZADD', inboxKey(id), ...args],
      ['EXPIRE', inboxKey(id), INBOX_TTL_SEC],
    ]);
  }

  async fetch(id, ack) {
    // Atomic: an ack beyond the current sequence (server data was reset) is
    // treated as 0 so it can never delete messages the client has not seen.
    const [res] = await this.pipeline([['EVAL', FETCH_LUA, 2, inboxKey(id), seqKey(id), ack]]);
    return { messages: (res[1] || []).map((x) => JSON.parse(x)), seq: Number(res[0] || 0) };
  }
}

const FETCH_LUA = `
local seq = tonumber(redis.call('GET', KEYS[2]) or '0')
local ack = tonumber(ARGV[1])
if ack > seq then ack = 0 end
if ack > 0 then redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', ack) end
local items = redis.call('ZRANGEBYSCORE', KEYS[1], ack + 1, '+inf', 'LIMIT', 0, 100)
return {seq, items}
`;

class MemoryStore {
  constructor() {
    this.users = new Map();
    this.onlineMap = new Map();
    this.inbox = new Map();
    this.seqs = new Map();
  }
  async getUser(id) {
    return this.users.get(id) ? { ...this.users.get(id) } : null;
  }
  async saveUser(id, fields) {
    this.users.set(id, { ...(this.users.get(id) || {}), ...fields });
  }
  async touch(id, nowMs) {
    this.onlineMap.set(id, nowMs);
  }
  async setOffline(id) {
    this.onlineMap.delete(id);
  }
  async online(sinceMs) {
    const out = [];
    for (const [id, t] of this.onlineMap) {
      if (t < sinceMs) {
        this.onlineMap.delete(id);
        continue;
      }
      const u = this.users.get(id);
      if (u?.name) out.push({ id, name: u.name, busy: u.busy === '1' });
    }
    return out;
  }
  async push(id, messages) {
    const now = Date.now();
    const list = (this.inbox.get(id) || []).filter((m) => now - m._t < INBOX_TTL_SEC * 1000);
    let seq = this.seqs.get(id) || 0;
    for (const m of messages) list.push({ ...m, seq: ++seq, _t: now });
    this.seqs.set(id, seq);
    this.inbox.set(id, list);
  }
  async fetch(id, ack) {
    if (ack > (this.seqs.get(id) || 0)) ack = 0;
    const list = (this.inbox.get(id) || []).filter((m) => m.seq > ack);
    this.inbox.set(id, list);
    return { messages: list.slice(0, 100).map(({ _t, ...m }) => m), seq: this.seqs.get(id) || 0 };
  }
}

let singleton;
export function getStore() {
  if (!singleton) {
    const cfg = redisConfig();
    singleton = cfg ? new RedisStore(cfg) : new MemoryStore();
  }
  return singleton;
}

export function resetStoreForTests() {
  singleton = new MemoryStore();
  return singleton;
}

export const isPersistent = () => Boolean(redisConfig());
