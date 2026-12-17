import { json } from '../lib/http.js';
import { isPersistent } from '../lib/store.js';

export function GET() {
  return json({ ok: true, service: 'didar', storage: isPersistent() ? 'redis' : 'memory', time: Date.now() });
}
