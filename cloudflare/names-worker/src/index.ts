// Names Worker: the one place that reads and writes the KV namespace `wds3331-heating-system-names` (key: lower-case email,
// value: the name the heating page greets that person with). It exists because a Cloudflare API token for KV
// is account-wide; a Worker binding reaches this one namespace only, so the Pi holds an Access service token
// for this Worker instead of a KV token.
// Two operations on names, nothing else: GET and PUT /names/<url-encoded lower-case email>.
// /people (people.ts) lists and changes who may use the heating page.
// Behind a Cloudflare Access app with a Service Auth policy; the Worker checks Access's JWT itself too, so a
// request that did not pass Access (another route, a misconfiguration) gets nothing.
// Nothing here logs names, emails or tokens.

import {
  CloudflareFailed, actorAuds, collect, isAdmin, isEmail, isFixed, listPeople, lower, peopleReady, removePerson, run, setRole,
  type PeopleEnv, type Verb,
} from './people.ts';

const SKEW = 60; // seconds of clock skew allowed on Access's exp/nbf
export const MAX_NAME = 40; // code points
const MAX_BODY = 1024; // bytes
const MAX_VERB = 16; // bytes
const MAX_EMAIL = 254;
const EMAIL = /^[^@\s/]+@[^@\s/]+\.[^@\s/]+$/;
const CERTS_LIMIT = 5000; // milliseconds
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

// The settings of /people may be missing: it answers 503 then, and /names works.
export interface Env extends Partial<PeopleEnv> {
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
      const res = await fetch(`${env.ACCESS_TEAM}/cdn-cgi/access/certs`, { signal: AbortSignal.timeout(CERTS_LIMIT) });
      if (!res.ok) throw new Error('Access keys unavailable');
      const body = (await res.json()) as { keys?: Jwk[] };
      accessKeys = { team: env.ACCESS_TEAM, at: now(), keys: body.keys ?? [] };
    }
    const jwk = accessKeys.keys.find((k) => k.kid === kid);
    if (jwk) return crypto.subtle.importKey('jwk', jwk, RS256, false, ['verify']);
  }
  throw new Error('unknown Access key');
}

// The claims of a JWT that Access signed for one of `auds` and that is valid now, else null.
async function verified(env: Env, jwt: string | null, auds: string[]): Promise<Record<string, unknown> | null> {
  if (!jwt) return null;
  try {
    const parts = jwt.split('.');
    if (parts.length !== 3) return null;
    const [h, p, s] = parts;
    const header = JSON.parse(dec.decode(unb64u(h)));
    if (header.alg !== 'RS256') return null;
    const valid = await crypto.subtle.verify(RS256, await accessKey(env, header.kid), unb64u(s), enc.encode(`${h}.${p}`));
    const c = JSON.parse(dec.decode(unb64u(p)));
    const aud: unknown[] = Array.isArray(c.aud) ? c.aud : [c.aud];
    const t = now();
    const ok =
      valid &&
      c.iss === env.ACCESS_TEAM &&
      auds.some((a) => aud.includes(a)) &&
      typeof c.exp === 'number' &&
      c.exp > t - SKEW &&
      (c.nbf === undefined || (typeof c.nbf === 'number' && c.nbf < t + SKEW));
    return ok ? c : null;
  } catch {
    return null;
  }
}

/** True only for a JWT that Access signed for this app, for the Pi's service token, and that is valid now. */
export async function accessAllowed(env: Env, jwt: string | null): Promise<boolean> {
  if (!configured(env.ACCESS_AUD) || !configured(env.SERVICE_CLIENT_ID)) return false;
  // a service token's JWT names its client id here; a person's JWT (email, no common_name) never matches
  return (await verified(env, jwt, [env.ACCESS_AUD]))?.common_name === env.SERVICE_CLIENT_ID;
}

// --- names ---

/** The lower-case email of a /names/<email> or /people/<email> path, or null when the path or the email is not usable. */
export function emailOf(pathname: string): string | null {
  const m = /^\/(?:names|people)\/([^/]+)$/.exec(pathname);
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

// --- people ---

// The body of a PUT, read no further than MAX_VERB bytes; null when it is no verb.
async function verbOf(request: Request): Promise<Verb | null> {
  const reader = request.body?.getReader();
  let body = '';
  while (reader) {
    const { done, value } = await reader.read();
    if (done) break;
    if (body.length + value.byteLength > MAX_VERB) {
      await reader.cancel();
      return null;
    }
    body += dec.decode(value);
  }
  return body === 'viewer' || body === 'admin' || body === 'unadmin' ? body : null;
}

async function people(request: Request, env: Env, pathname: string, started: number): Promise<Response> {
  const list = pathname === '/people';
  if (!(list ? ['GET'] : ['PUT', 'DELETE']).includes(request.method)) {
    return text(405, 'Method not allowed.', { allow: list ? 'GET' : 'PUT, DELETE' });
  }
  if (!peopleReady(env)) return text(503, 'Not set up.');
  const email = list ? '' : emailOf(pathname);
  if (email === null || (!list && !isEmail(email))) return text(400, 'Not a lower-case email.');
  const verb = request.method === 'PUT' ? await verbOf(request) : null;
  if (request.method === 'PUT' && verb === null) return text(400, 'The body is viewer, admin or unadmin.');

  // The acting admin's own login, forwarded by the Pi: its service token alone changes nothing.
  const claims = await verified(env, request.headers.get('x-systa-actor-jwt'), actorAuds(env));
  if (typeof claims?.email !== 'string' || claims.email === '') return text(401, 'actor jwt');
  const actor = lower(claims.email);
  const running = run(env, started);
  try {
    if (!(await isAdmin(running, actor))) return text(401, 'not admin');
    if (list) return text(200, JSON.stringify(await listPeople(running)), { 'content-type': 'application/json; charset=utf-8' });
    if (email === actor) return text(422, 'Nobody changes their own row.');
    if (isFixed(env, email)) return text(409, 'A fixed admin.');
    const done = verb === null ? await removePerson(running, email) : await setRole(running, email, verb);
    return done ? text(204, null) : text(404, 'Nobody.');
  } catch (e) {
    if (e instanceof CloudflareFailed) return text(502, e.message);
    throw e;
  }
}

export default {
  async fetch(request: Request, env: Env, ctx?: { waitUntil(work: Promise<unknown>): void }): Promise<Response> {
    const started = Date.now();
    try {
      // before anything else, so nobody who skipped Access learns even which paths exist
      if (!(await accessAllowed(env, request.headers.get('cf-access-jwt-assertion')))) return text(403, 'Forbidden.');
      const url = new URL(request.url);
      if (/^\/people(\/[^/]+)?$/.test(url.pathname)) {
        const answer = people(request, env, url.pathname, started);
        // a change goes on when the Pi hangs up in the middle (Cloudflare: up to 30 seconds more)
        if (request.method !== 'GET') ctx?.waitUntil(answer.catch(() => undefined));
        return await answer;
      }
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

  async scheduled(_controller: unknown, env: Env): Promise<void> {
    if (!peopleReady(env)) return;
    try {
      if ((await collect(run(env, Date.now()))).complete) return;
    } catch {
      // the reason may name someone, and Cloudflare records what is thrown: only the fixed text below
    }
    throw new Error('Collecting the denied logins failed.');
  },
};
