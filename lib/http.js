import { HttpError } from './core.js';

const MAX_BODY = 256 * 1024;

const json = (data, status = 200) =>
  new Response(JSON.stringify(data), {
    status,
    headers: { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' },
  });

// Wraps a core handler as a Vercel Web-standard POST function.
export function handler(fn) {
  return async function POST(request) {
    try {
      const text = await request.text();
      if (text.length > MAX_BODY) throw new HttpError(413, 'too_large');
      let body = {};
      if (text) {
        try {
          body = JSON.parse(text);
        } catch {
          throw new HttpError(400, 'bad_json');
        }
      }
      return json(await fn(body, { signal: request.signal }));
    } catch (e) {
      if (e instanceof HttpError) return json({ ok: false, error: e.code }, e.status);
      console.error(e);
      return json({ ok: false, error: 'server_error' }, 500);
    }
  };
}

export { json };
