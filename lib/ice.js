// ICE (STUN/TURN) configuration. A TURN relay is strongly recommended: it is
// what makes calls work behind strict NATs, carrier-grade NAT and firewalls
// that only allow TCP/TLS on port 443. Configure ONE of:
//   - Cloudflare Realtime TURN: CF_TURN_KEY_ID + CF_TURN_API_TOKEN
//   - Metered.ca TURN:          METERED_DOMAIN + METERED_API_KEY
//   - Any TURN server:          TURN_URLS (comma separated) + TURN_USERNAME + TURN_CREDENTIAL
// STUN_URLS (comma separated) overrides the default public STUN servers.

const DEFAULT_STUN = [
  'stun:stun.l.google.com:19302',
  'stun:stun1.l.google.com:19302',
  'stun:stun.cloudflare.com:3478',
];

let cache = { at: 0, servers: null };
const CACHE_MS = 10 * 60 * 1000;

const split = (s) =>
  (s || '')
    .split(',')
    .map((x) => x.trim())
    .filter(Boolean);

async function fetchJson(url, init) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), 4000);
  try {
    const res = await fetch(url, { ...init, signal: ctrl.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  } finally {
    clearTimeout(timer);
  }
}

async function cloudflare() {
  const keyId = process.env.CF_TURN_KEY_ID;
  const token = process.env.CF_TURN_API_TOKEN;
  if (!keyId || !token) return [];
  const data = await fetchJson(
    `https://rtc.live.cloudflare.com/v1/turn/keys/${encodeURIComponent(keyId)}/credentials/generate-ice-servers`,
    {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ ttl: 86400 }),
    },
  );
  const list = Array.isArray(data.iceServers) ? data.iceServers : [data.iceServers];
  return list.filter(Boolean);
}

async function metered() {
  const domain = process.env.METERED_DOMAIN;
  const key = process.env.METERED_API_KEY;
  if (!domain || !key) return [];
  const data = await fetchJson(
    `https://${domain}/api/v1/turn/credentials?apiKey=${encodeURIComponent(key)}`,
  );
  return Array.isArray(data) ? data : [];
}

function staticTurn() {
  const urls = split(process.env.TURN_URLS);
  if (urls.length === 0) return [];
  return [{ urls, username: process.env.TURN_USERNAME || '', credential: process.env.TURN_CREDENTIAL || '' }];
}

function normalize(server) {
  const urls = Array.isArray(server.urls) ? server.urls : [server.urls || server.url].filter(Boolean);
  const out = { urls };
  if (server.username) out.username = server.username;
  if (server.credential) out.credential = server.credential;
  return out;
}

export async function getIceServers() {
  if (cache.servers && Date.now() - cache.at < CACHE_MS) return cache.servers;
  const stunUrls = split(process.env.STUN_URLS);
  const servers = [{ urls: stunUrls.length ? stunUrls : DEFAULT_STUN }];
  for (const provider of [cloudflare, metered]) {
    try {
      servers.push(...(await provider()));
    } catch (e) {
      console.warn(`TURN provider ${provider.name} failed: ${e.message}`);
    }
  }
  servers.push(...staticTurn());
  cache = { at: Date.now(), servers: servers.map(normalize).filter((s) => s.urls.length) };
  return cache.servers;
}

export function resetIceCacheForTests() {
  cache = { at: 0, servers: null };
}
