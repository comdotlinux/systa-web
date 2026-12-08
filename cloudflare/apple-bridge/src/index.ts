// Apple OIDC bridge: a minimal OIDC provider for Cloudflare Access that signs users in with Apple.
// Cloudflare's generic OIDC login can't talk to Apple directly (it always adds the `profile` scope,
// and it can't send response_mode=form_post), so this Worker sits in between.
// All state is stateless: AES-GCM sealed blobs, with the purpose bound as additional data.
// Nothing here logs codes, tokens, emails or secrets.

const APPLE = 'https://appleid.apple.com';
const SKEW = 60; // seconds of clock skew allowed on Apple's iat/exp

export interface Env {
  BRIDGE_ORIGIN: string;
  CF_CLIENT_ID: string;
  CF_REDIRECT_URI: string;
  APPLE_TEAM_ID: string;
  APPLE_KEY_ID: string;
  APPLE_SERVICES_ID: string;
  APPLE_PRIVATE_KEY: string; // PKCS#8 PEM
  CF_CLIENT_SECRET: string;
  SIGNING_KEY: string; // private RSA JWK as JSON, with kid
  STATE_KEY: string; // 32 bytes, base64url
}

type Claims = Record<string, unknown> & { exp: number };
type AppleClaims = { sub: string; email: string };
type SigningJwk = JsonWebKey & { kid: string };
const RS256 = { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' };
const enc = new TextEncoder();
const dec = new TextDecoder();

const now = (): number => Math.floor(Date.now() / 1000);
const b64u = (bytes: ArrayBuffer | Uint8Array): string =>
  btoa(String.fromCharCode(...new Uint8Array(bytes))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const fromB64 = (s: string): Uint8Array<ArrayBuffer> => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
const unb64u = (s: string): Uint8Array<ArrayBuffer> => fromB64(s.replace(/-/g, '+').replace(/_/g, '/'));
const random = (n: number): string => b64u(crypto.getRandomValues(new Uint8Array(n)));

const NO_STORE = { 'cache-control': 'no-store', pragma: 'no-cache', 'referrer-policy': 'no-referrer' };
const text = (status: number, body: string): Response =>
  new Response(body, {
    status,
    headers: { ...NO_STORE, 'content-type': 'text/plain; charset=utf-8', 'x-content-type-options': 'nosniff' },
  });
const json = (status: number, body: unknown, headers: Record<string, string> = {}): Response =>
  new Response(JSON.stringify(body), { status, headers: { ...NO_STORE, 'content-type': 'application/json', ...headers } });
const redirect = (url: URL, headers: Record<string, string> = {}): Response =>
  new Response(null, { status: 302, headers: { ...NO_STORE, location: String(url), ...headers } });

// Browser binding: /authorize sets a random cookie and seals its hash into Apple's state; the callback
// must come from the same browser (stops login CSRF: an attacker's Apple callback replayed elsewhere).
const BINDING_COOKIE = '__Host-ab';
const COOKIE_ATTRS = 'Path=/; Secure; HttpOnly; SameSite=None';
const MAX_CALLBACK_BODY = 16 * 1024; // bytes
const MAX_APPLE_CODE = 512;
const MAX_STATE = 2048;
const MAX_USER = 1024; // Apple's `user` form field
const MAX_NAME_PART = 64;
const sha256b64u = async (v: string): Promise<string> => b64u(await crypto.subtle.digest('SHA-256', enc.encode(v)));
const cookie = (request: Request, name: string): string | null =>
  new RegExp(`(?:^|;\\s*)${name}=([^;]*)`).exec(request.headers.get('cookie') ?? '')?.[1] || null;
const oauthError = (status: number, error: string): Response => json(status, { error });

// --- sealed (encrypted + authenticated) blobs: Apple state, authorization code, access token ---

async function aesKey(env: Env): Promise<CryptoKey> {
  const raw = unb64u(env.STATE_KEY);
  if (raw.length !== 32) throw new Error('STATE_KEY must be 32 bytes');
  return crypto.subtle.importKey('raw', raw, 'AES-GCM', false, ['encrypt', 'decrypt']);
}

async function seal(env: Env, purpose: string, claims: Claims): Promise<string> {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv, additionalData: enc.encode(purpose) },
    await aesKey(env),
    enc.encode(JSON.stringify(claims)),
  );
  const out = new Uint8Array(12 + ct.byteLength);
  out.set(iv);
  out.set(new Uint8Array(ct), 12);
  return b64u(out);
}

// Returns the claims, or null if the blob is missing, tampered, sealed for another purpose, or expired.
async function unseal(env: Env, purpose: string, token: unknown): Promise<Claims | null> {
  if (typeof token !== 'string') return null;
  try {
    const raw = unb64u(token);
    const pt = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: raw.slice(0, 12), additionalData: enc.encode(purpose) },
      await aesKey(env),
      raw.slice(12),
    );
    const claims: Claims = JSON.parse(dec.decode(pt));
    return claims.exp > now() ? claims : null;
  } catch {
    return null;
  }
}

// --- JWT ---

async function signJwt(header: object, payload: object, key: CryptoKey, algorithm: AlgorithmIdentifier | EcdsaParams): Promise<string> {
  const input = `${b64u(enc.encode(JSON.stringify(header)))}.${b64u(enc.encode(JSON.stringify(payload)))}`;
  return `${input}.${b64u(await crypto.subtle.sign(algorithm, key, enc.encode(input)))}`;
}

// Apple's client_secret: an ES256 JWT built fresh per request, so there is no 6-month manual renewal.
async function appleClientSecret(env: Env): Promise<string> {
  const der = fromB64(env.APPLE_PRIVATE_KEY.replace(/-----[^-]+-----|\s/g, ''));
  const key = await crypto.subtle.importKey('pkcs8', der, { name: 'ECDSA', namedCurve: 'P-256' }, false, ['sign']);
  const iat = now();
  return signJwt(
    { alg: 'ES256', kid: env.APPLE_KEY_ID },
    { iss: env.APPLE_TEAM_ID, iat, exp: iat + 300, aud: APPLE, sub: env.APPLE_SERVICES_ID },
    key,
    { name: 'ECDSA', hash: 'SHA-256' },
  );
}

let appleKeys: { at: number; keys: (JsonWebKey & { kid?: string })[] } = { at: 0, keys: [] };

// Apple's signing key by kid; refetches the JWKS once when the kid is unknown or the cache is an hour old.
async function appleKey(kid: unknown): Promise<CryptoKey> {
  for (const refetch of [now() - appleKeys.at > 3600, true]) {
    if (refetch) {
      const res = await fetch(`${APPLE}/auth/keys`);
      if (!res.ok) throw new Error('Apple keys unavailable');
      const body = (await res.json()) as { keys?: typeof appleKeys.keys };
      appleKeys = { at: now(), keys: body.keys ?? [] };
    }
    const jwk = appleKeys.keys.find((k) => k.kid === kid);
    if (jwk) return crypto.subtle.importKey('jwk', jwk, RS256, false, ['verify']);
  }
  throw new Error('unknown Apple key');
}

// Returns Apple's verified claims, or null.
async function verifyAppleIdToken(env: Env, idToken: unknown, nonce: unknown): Promise<AppleClaims | null> {
  if (typeof idToken !== 'string') return null;
  try {
    const parts = idToken.split('.');
    if (parts.length !== 3) return null;
    const [h, p, s] = parts;
    const header = JSON.parse(dec.decode(unb64u(h)));
    if (header.alg !== 'RS256') return null;
    const valid = await crypto.subtle.verify(RS256, await appleKey(header.kid), unb64u(s), enc.encode(`${h}.${p}`));
    const c = JSON.parse(dec.decode(unb64u(p)));
    const t = now();
    const ok =
      valid &&
      c.iss === APPLE &&
      c.aud === env.APPLE_SERVICES_ID &&
      c.exp > t - SKEW &&
      c.iat < t + SKEW &&
      typeof nonce === 'string' &&
      c.nonce === nonce &&
      typeof c.sub === 'string' &&
      c.sub !== '' &&
      typeof c.email === 'string' &&
      c.email !== '' &&
      (c.email_verified === true || c.email_verified === 'true');
    return ok ? { sub: c.sub, email: c.email } : null;
  } catch {
    return null;
  }
}

async function signingKey(env: Env): Promise<{ jwk: SigningJwk; key: CryptoKey }> {
  const jwk: SigningJwk = JSON.parse(env.SIGNING_KEY);
  if (!jwk.kid) throw new Error('SIGNING_KEY needs a kid');
  return { jwk, key: await crypto.subtle.importKey('jwk', jwk, RS256, false, ['sign']) };
}

// Constant-time comparison: compares SHA-256 digests, so length differences leak nothing either.
async function safeEqual(a: unknown, b: unknown): Promise<boolean> {
  if (typeof a !== 'string' || typeof b !== 'string' || b === '') return false;
  const [x, y] = await Promise.all([a, b].map(async (v: string) => new Uint8Array(await crypto.subtle.digest('SHA-256', enc.encode(v)))));
  let diff = 0;
  for (let i = 0; i < x.length; i++) diff |= x[i] ^ y[i];
  return diff === 0;
}

// Apple posts the person's name only on their first sign-in, as the form field `user`
// ({"name":{"firstName","lastName"},"email"}), outside the signed id_token. Unverified, so it is only ever a
// display name: passed on as the `name` claim, never used to decide anything. Returns undefined when unusable.
function appleName(user: string | null): string | undefined {
  if (!user || user.length > MAX_USER) return undefined;
  try {
    const name = JSON.parse(user)?.name;
    const parts = [name?.firstName, name?.lastName]
      .filter((p): p is string => typeof p === 'string')
      .map((p) => p.replace(/[\p{Cc}\p{Cf}]/gu, '').trim()) // control and format characters (C1, bidi overrides)
      .filter((p) => p !== '' && p.length <= MAX_NAME_PART);
    return parts.length ? parts.join(' ') : undefined;
  } catch {
    return undefined;
  }
}

// --- endpoints ---

async function authorize(url: URL, env: Env): Promise<Response> {
  const q = url.searchParams;
  // Never redirect anywhere before the client and its redirect_uri are validated.
  if (q.get('response_type') !== 'code' || q.get('client_id') !== env.CF_CLIENT_ID || q.get('redirect_uri') !== env.CF_REDIRECT_URI) {
    return text(400, 'Invalid authorization request.');
  }
  const appleNonce = random(16);
  const binding = random(32);
  // Apple's form_post is a top-level cross-site POST: a `__Host-` cookie with SameSite=None IS sent on it,
  // so the binding cookie comes back; everything else travels sealed in the state.
  const state = await seal(env, 'state', {
    s: q.get('state'),
    n: q.get('nonce'),
    an: appleNonce,
    bh: await sha256b64u(binding),
    exp: now() + 600,
  });
  if (state.length > MAX_STATE) return text(400, 'Invalid authorization request.'); // the callback would reject it
  const apple = new URL(`${APPLE}/auth/authorize`);
  apple.search = new URLSearchParams({
    client_id: env.APPLE_SERVICES_ID,
    redirect_uri: `${env.BRIDGE_ORIGIN}/apple/callback`,
    response_type: 'code',
    response_mode: 'form_post',
    scope: 'name email', // Cloudflare's requested scopes are ignored: Apple rejects `profile`.
    state,
    nonce: appleNonce,
  })
    .toString()
    .replace(/\+/g, '%20');
  return redirect(apple, { 'set-cookie': `${BINDING_COOKIE}=${binding}; ${COOKIE_ATTRS}; Max-Age=600` });
}

async function appleCallback(request: Request, env: Env): Promise<Response> {
  const tooBig = text(413, 'Request too large.');
  if (Number(request.headers.get('content-length') ?? 0) > MAX_CALLBACK_BODY) return tooBig;
  const body = await request.arrayBuffer();
  if (body.byteLength > MAX_CALLBACK_BODY) return tooBig;
  const form = new URLSearchParams(dec.decode(body)); // Apple posts application/x-www-form-urlencoded

  const state = form.get('state');
  const st = state && state.length <= MAX_STATE ? await unseal(env, 'state', state) : null;
  const binding = cookie(request, BINDING_COOKIE);
  if (!st || !binding || !(await safeEqual(await sha256b64u(binding), st.bh))) {
    return text(400, 'This sign-in link is invalid or has expired. Please start again.');
  }
  const back = new URL(env.CF_REDIRECT_URI);
  if (typeof st.s === 'string') back.searchParams.set('state', st.s);
  if (form.get('error')) {
    back.searchParams.set('error', 'access_denied');
    return redirect(back);
  }
  const appleCode = form.get('code');
  if (!appleCode || appleCode.length > MAX_APPLE_CODE) return text(400, 'Sign in with Apple failed.');

  const res = await fetch(`${APPLE}/auth/token`, {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded', accept: 'application/json' },
    body: new URLSearchParams({
      client_id: env.APPLE_SERVICES_ID,
      client_secret: await appleClientSecret(env),
      code: appleCode,
      grant_type: 'authorization_code',
      redirect_uri: `${env.BRIDGE_ORIGIN}/apple/callback`,
    }),
  });
  const tokens = res.ok ? ((await res.json().catch(() => null)) as { id_token?: unknown } | null) : null;
  const apple = tokens && (await verifyAppleIdToken(env, tokens.id_token, st.an));
  if (!apple) return text(403, 'Sign in with Apple could not be verified.');

  const code = await seal(env, 'code', {
    sub: apple.sub,
    email: apple.email,
    email_verified: true,
    name: appleName(form.get('user')), // dropped from the JSON when undefined
    n: st.n,
    ru: env.CF_REDIRECT_URI,
    exp: now() + 60,
  });
  back.searchParams.set('code', code);
  return redirect(back);
}

async function token(request: Request, env: Env): Promise<Response> {
  const form = await request.formData().catch(() => new FormData());
  let id: unknown = form.get('client_id');
  let secret: unknown = form.get('client_secret');
  const auth = request.headers.get('authorization') ?? '';
  if (/^Basic /i.test(auth)) {
    try {
      const [i, ...s] = atob(auth.slice(6).trim()).split(':');
      id = decodeURIComponent(i);
      secret = decodeURIComponent(s.join(':'));
    } catch {
      id = secret = null;
    }
  }
  if (id !== env.CF_CLIENT_ID || !(await safeEqual(secret, env.CF_CLIENT_SECRET))) return oauthError(401, 'invalid_client');
  if (form.get('grant_type') !== 'authorization_code') return oauthError(400, 'unsupported_grant_type');

  // shortcut: stateless codes can be replayed until they expire (60 s); accepted because only Cloudflare
  // holds the client secret. Upgrade to single use (KV or a Durable Object) if more clients are added.
  const c = await unseal(env, 'code', form.get('code'));
  if (!c || form.get('redirect_uri') !== c.ru) return oauthError(400, 'invalid_grant');

  const t = now();
  const name = typeof c.name === 'string' ? c.name : undefined; // only on a first sign-in, see appleName
  const { jwk, key } = await signingKey(env);
  const id_token = await signJwt(
    { alg: 'RS256', typ: 'JWT', kid: jwk.kid },
    { iss: env.BRIDGE_ORIGIN, aud: env.CF_CLIENT_ID, sub: c.sub, email: c.email, email_verified: true, name, nonce: c.n ?? undefined, iat: t, exp: t + 300 },
    key,
    RS256,
  );
  const access_token = await seal(env, 'access', { sub: c.sub, email: c.email, email_verified: true, name, exp: t + 300 });
  return json(200, { access_token, token_type: 'Bearer', expires_in: 300, id_token });
}

async function userinfo(request: Request, env: Env): Promise<Response> {
  const m = /^Bearer (\S+)$/.exec(request.headers.get('authorization') ?? '');
  const c = m && (await unseal(env, 'access', m[1]));
  if (!c) return json(401, { error: 'invalid_token' }, { 'www-authenticate': 'Bearer error="invalid_token"' });
  return json(200, { sub: c.sub, email: c.email, email_verified: c.email_verified, name: c.name });
}

async function keys(env: Env): Promise<Response> {
  const { kty, n, e, kid }: SigningJwk = JSON.parse(env.SIGNING_KEY);
  return json(200, { keys: [{ kty, n, e, kid, alg: 'RS256', use: 'sig' }] });
}

function discovery(env: Env): Response {
  const o = env.BRIDGE_ORIGIN;
  return json(200, {
    issuer: o,
    authorization_endpoint: `${o}/authorize`,
    token_endpoint: `${o}/token`,
    userinfo_endpoint: `${o}/userinfo`,
    jwks_uri: `${o}/keys`,
    response_types_supported: ['code'],
    grant_types_supported: ['authorization_code'],
    subject_types_supported: ['public'],
    id_token_signing_alg_values_supported: ['RS256'],
    scopes_supported: ['openid', 'email'],
    token_endpoint_auth_methods_supported: ['client_secret_basic', 'client_secret_post'],
    claims_supported: ['iss', 'aud', 'sub', 'email', 'email_verified', 'name', 'nonce', 'iat', 'exp'],
  });
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    try {
      switch (`${request.method} ${url.pathname}`) {
        case 'GET /authorize':
          return await authorize(url, env);
        case 'POST /apple/callback': {
          const res = await appleCallback(request, env);
          res.headers.append('set-cookie', `${BINDING_COOKIE}=; ${COOKIE_ATTRS}; Max-Age=0`);
          return res;
        }
        case 'POST /token':
          return await token(request, env);
        case 'GET /userinfo':
          return await userinfo(request, env);
        case 'GET /keys':
          return await keys(env);
        case 'GET /.well-known/openid-configuration':
          return discovery(env);
        default:
          return text(404, 'Not found.');
      }
    } catch {
      return text(500, 'Something went wrong.');
    }
  },
};
