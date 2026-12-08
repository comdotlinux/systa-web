// Names Worker: the one place that reads and writes the KV namespace `wds3331-heating-system-names` (key: lower-case email,
// value: the name the heating page greets that person with). It exists because a Cloudflare API token for KV
// is account-wide; a Worker binding reaches this one namespace only, so the Pi holds an Access service token
// for this Worker instead of a KV token.
// Two operations, nothing else: GET and PUT /names/<url-encoded lower-case email>.
// Behind a Cloudflare Access app with a Service Auth policy; the Worker checks Access's JWT itself too, so a
// request that did not pass Access (another route, a misconfiguration) gets nothing.
// Nothing here logs names, emails or tokens.

const SKEW = 60; // seconds of clock skew allowed on Access's exp/nbf
export const MAX_NAME = 40; // code points
const MAX_BODY = 1024; // bytes
const MAX_EMAIL = 254;
const EMAIL = /^[^@\s/]+@[^@\s/]+\.[^@\s/]+$/;
const CONTROL = /[\p{Cc}\p{Cf}]/u; // control and format characters (C1 controls, bidi overrides, zero-width)
const REFETCH = 60; // seconds: an unknown kid refetches the certs at most this often
const RS256 = { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' };
const enc = new TextEncoder();
const dec = new TextDecoder();

/** The part of a KV namespace this Worker uses. */
export interface NamesKv {
  get(key: string): Promise<string | null>;
  put(key: string, value: string): Promise<void>;
}

export interface Env {
  NAMES: NamesKv;
  ACCESS_TEAM: string; // https://<team>.cloudflareaccess.com
  ACCESS_AUD: string; // the AUD of the Access app in front of this Worker
  SERVICE_CLIENT_ID: string; // the Pi's service token: the only caller (the JWT's common_name)
}

// Empty, or still the placeholder from cloudflare.config.ts: nobody gets in.
const configured = (v: string | undefined): v is string => !!v && !v.startsWith('SYSTA_NAMES_');

const now = (): number => Math.floor(Date.now() / 1000);
const unb64u = (s: string): Uint8Array<ArrayBuffer> =>
  Uint8Array.from(atob(s.replace(/-/g, '+').replace(/_/g, '/')), (c) => c.charCodeAt(0));
const HEADERS = { 'cache-control': 'no-store', 'x-content-type-options': 'nosniff' };
const text = (status: number, body: string | null, headers: Record<string, string> = {}): Response =>
  new Response(body, {
    status,
    headers: { ...HEADERS, ...(body === null ? {} : { 'content-type': 'text/plain; charset=utf-8' }), ...headers },
  });

// --- Access JWT ---

type Jwk = JsonWebKey & { kid?: string };
let accessKeys: { team: string; at: number; keys: Jwk[] } = { team: '', at: 0, keys: [] };

// The team's signing key by kid. Refetches the certs when the cache is an hour old, and for an unknown kid at most
// once per REFETCH seconds (Access rotates keys rarely; a stream of made-up kids must not hammer the certs URL).
async function accessKey(env: Env, kid: unknown): Promise<CryptoKey> {
  if (typeof kid !== 'string' || kid === '') throw new Error('no kid');
  const stale = accessKeys.team !== env.ACCESS_TEAM || now() - accessKeys.at > 3600;
  for (const refetch of [stale, !stale && now() - accessKeys.at >= REFETCH]) {
    if (refetch) {
      const res = await fetch(`${env.ACCESS_TEAM}/cdn-cgi/access/certs`);
      if (!res.ok) throw new Error('Access keys unavailable');
      const body = (await res.json()) as { keys?: Jwk[] };
      accessKeys = { team: env.ACCESS_TEAM, at: now(), keys: body.keys ?? [] };
    }
    const jwk = accessKeys.keys.find((k) => k.kid === kid);
    if (jwk) return crypto.subtle.importKey('jwk', jwk, RS256, false, ['verify']);
  }
  throw new Error('unknown Access key');
}

/** True only for a JWT that Access signed for this app, for the Pi's service token, and that is valid now. */
export async function accessAllowed(env: Env, jwt: string | null): Promise<boolean> {
  if (!jwt || !configured(env.ACCESS_AUD) || !configured(env.SERVICE_CLIENT_ID)) return false;
  try {
    const parts = jwt.split('.');
    if (parts.length !== 3) return false;
    const [h, p, s] = parts;
    const header = JSON.parse(dec.decode(unb64u(h)));
    if (header.alg !== 'RS256') return false;
    const valid = await crypto.subtle.verify(RS256, await accessKey(env, header.kid), unb64u(s), enc.encode(`${h}.${p}`));
    const c = JSON.parse(dec.decode(unb64u(p)));
    const aud: unknown[] = Array.isArray(c.aud) ? c.aud : [c.aud];
    const t = now();
    return (
      valid &&
      c.iss === env.ACCESS_TEAM &&
      aud.includes(env.ACCESS_AUD) &&
      // a service token's JWT names its client id here; a person's JWT (email, no common_name) never matches
      c.common_name === env.SERVICE_CLIENT_ID &&
      typeof c.exp === 'number' &&
      c.exp > t - SKEW &&
      (c.nbf === undefined || (typeof c.nbf === 'number' && c.nbf < t + SKEW))
    );
  } catch {
    return false;
  }
}

// --- names ---

/** The lower-case email of a /names/<email> path, or null when the path or the email is not usable. */
export function emailOf(pathname: string): string | null {
  const m = /^\/names\/([^/]+)$/.exec(pathname);
  if (!m) return null;
  let email: string;
  try {
    email = decodeURIComponent(m[1]);
  } catch {
    return null;
  }
  return email.length <= MAX_EMAIL && email === email.toLowerCase() && EMAIL.test(email) ? email : null;
}

/** Trimmed, 1 to MAX_NAME code points, no control characters; else null. */
export function validName(raw: string): string | null {
  const name = raw.trim();
  const length = [...name].length;
  return length >= 1 && length <= MAX_NAME && !CONTROL.test(name) ? name : null;
}

async function put(request: Request, env: Env, email: string): Promise<Response> {
  if (Number(request.headers.get('content-length') ?? 0) > MAX_BODY) return text(413, 'Name too long.');
  const body = await request.arrayBuffer();
  if (body.byteLength > MAX_BODY) return text(413, 'Name too long.');
  let raw: string;
  try {
    raw = new TextDecoder('utf-8', { fatal: true }).decode(body);
  } catch {
    return text(400, 'The name must be UTF-8.');
  }
  const name = validName(raw);
  if (name === null) return text(400, `A name has 1 to ${MAX_NAME} characters and no control characters.`);
  await env.NAMES.put(email, name);
  return text(204, null);
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    try {
      // before anything else, so nobody who skipped Access learns even which paths exist
      if (!(await accessAllowed(env, request.headers.get('cf-access-jwt-assertion')))) return text(403, 'Forbidden.');
      const url = new URL(request.url);
      if (!/^\/names\/[^/]+$/.test(url.pathname)) return text(404, 'Not found.');
      if (request.method !== 'GET' && request.method !== 'PUT') return text(405, 'Method not allowed.', { allow: 'GET, PUT' });
      const email = emailOf(url.pathname);
      if (email === null) return text(400, 'Not a lower-case email.');
      if (request.method === 'PUT') return await put(request, env, email);
      const name = await env.NAMES.get(email);
      return name === null ? text(404, 'No name.') : text(200, name);
    } catch {
      return text(500, 'Something went wrong.');
    }
  },
};
