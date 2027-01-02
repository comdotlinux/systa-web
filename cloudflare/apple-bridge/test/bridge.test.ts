import { test, before, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import worker, { type Env } from '../src/index.ts';

const APPLE = 'https://appleid.apple.com';
const RS256 = { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' };
const ES256 = { name: 'ECDSA', hash: 'SHA-256' };
const enc = new TextEncoder();
const b64u = (b: string | ArrayBuffer | Uint8Array): string =>
  (typeof b === 'string' ? Buffer.from(b) : Buffer.from(new Uint8Array(b))).toString('base64url');
const json64 = (s: string) => JSON.parse(Buffer.from(s, 'base64url').toString());
const nowSec = () => Math.floor(Date.now() / 1000);

const ORIGIN = 'https://bridge.example';
const REDIRECT = 'https://team.example/cdn-cgi/access/callback';
const rsa = (): Promise<CryptoKeyPair> =>
  crypto.subtle.generateKey({ ...RS256, modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]) }, true, ['sign', 'verify']);

let env: Env;
let appleClientPub: CryptoKey;
let appleRsa: CryptoKeyPair;
let otherRsa: CryptoKeyPair;
let nextIdToken: string;
let appleCalls: URLSearchParams[];

before(async () => {
  const appleClient = await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
  appleClientPub = appleClient.publicKey;
  const pkcs8 = Buffer.from(await crypto.subtle.exportKey('pkcs8', appleClient.privateKey)).toString('base64');
  appleRsa = await rsa();
  otherRsa = await rsa();
  const bridge = await crypto.subtle.exportKey('jwk', (await rsa()).privateKey);
  env = {
    BRIDGE_ORIGIN: ORIGIN,
    CF_CLIENT_ID: 'cf-client',
    CF_REDIRECT_URI: REDIRECT,
    APPLE_TEAM_ID: 'TEAM123456',
    APPLE_KEY_ID: 'KEY1234567',
    APPLE_SERVICES_ID: 'example.services.id',
    APPLE_PRIVATE_KEY: `-----BEGIN PRIVATE KEY-----\n${pkcs8.replace(/(.{64})/g, '$1\n')}\n-----END PRIVATE KEY-----\n`,
    CF_CLIENT_SECRET: 'cf-secret-value',
    SIGNING_KEY: JSON.stringify({ ...bridge, kid: 'bridge-kid' }),
    STATE_KEY: b64u(crypto.getRandomValues(new Uint8Array(32))),
  };
  const appleJwk = await crypto.subtle.exportKey('jwk', appleRsa.publicKey);

  // Stand-in for Apple: JWKS and token endpoint (which checks our client_secret JWT).
  globalThis.fetch = (async (url: string, init: RequestInit) => {
    if (url === `${APPLE}/auth/keys`) return Response.json({ keys: [{ ...appleJwk, kid: 'apple-kid', alg: 'RS256', use: 'sig' }] });
    if (url === `${APPLE}/auth/token`) {
      const f = new URLSearchParams(String(init.body));
      appleCalls.push(f);
      const [h, p, s] = f.get('client_secret')!.split('.');
      const okSig = await crypto.subtle.verify(ES256, appleClientPub, Buffer.from(s, 'base64url'), enc.encode(`${h}.${p}`));
      const c = json64(p);
      const ok =
        okSig &&
        json64(h).kid === env.APPLE_KEY_ID &&
        c.iss === env.APPLE_TEAM_ID &&
        c.sub === env.APPLE_SERVICES_ID &&
        c.aud === APPLE &&
        c.exp - c.iat === 300 &&
        f.get('client_id') === env.APPLE_SERVICES_ID &&
        f.get('grant_type') === 'authorization_code' &&
        f.get('redirect_uri') === `${ORIGIN}/apple/callback` &&
        f.get('code') === 'apple-code';
      return ok ? Response.json({ access_token: 'x', token_type: 'Bearer', id_token: nextIdToken }) : Response.json({ error: 'invalid_client' }, { status: 400 });
    }
    throw new Error(`unexpected fetch ${url}`);
  }) as typeof fetch;
});

beforeEach(() => {
  appleCalls = [];
});

const call = (method: string, path: string, { body, headers }: { body?: URLSearchParams | string; headers?: Record<string, string> } = {}) => worker.fetch(new Request(`${ORIGIN}${path}`, { method, body, headers }), env);
const form = (o: Record<string, string>) => new URLSearchParams(o);

async function signJwt(header: object, payload: object, key: CryptoKey): Promise<string> {
  const input = `${b64u(JSON.stringify(header))}.${b64u(JSON.stringify(payload))}`;
  return `${input}.${b64u(await crypto.subtle.sign(RS256, key, enc.encode(input)))}`;
}

// Runs Date.now() `seconds` in the future while fn runs.
async function later<T>(seconds: number, fn: () => Promise<T>): Promise<T> {
  const real = Date.now;
  Date.now = () => real() + seconds * 1000;
  try {
    return await fn();
  } finally {
    Date.now = real;
  }
}

function tamper(s: string): string {
  const i = Math.floor(s.length / 2);
  return s.slice(0, i) + (s[i] === 'A' ? 'B' : 'A') + s.slice(i + 1);
}

const authorizeQuery = (o: Record<string, string> = {}) =>
  '/authorize?' + form({ response_type: 'code', client_id: 'cf-client', redirect_uri: REDIRECT, scope: 'openid email profile', state: 'cf-state', nonce: 'cf-nonce', ...o });

async function authorize() {
  const res = await call('GET', authorizeQuery());
  assert.equal(res.status, 302);
  const loc = new URL(res.headers.get('location')!);
  const binding = /^__Host-ab=([^;]+)/.exec(res.headers.get('set-cookie')!)![1];
  return { res, loc, binding, state: loc.searchParams.get('state')!, appleNonce: loc.searchParams.get('nonce')! };
}

// Apple's form_post to the callback, from the browser holding `binding`.
const callback = (fields: Record<string, string>, binding?: string, headers: Record<string, string> = {}) =>
  call('POST', '/apple/callback', { body: form(fields), headers: binding ? { cookie: `other=1; __Host-ab=${binding}`, ...headers } : headers });

// Browser trip through /authorize and Apple's form_post, with Apple's id_token claims overridable.
async function signIn({ claims = {}, key, kid = 'apple-kid', fields = {} }: { claims?: Record<string, unknown>; key?: CryptoKey; kid?: string; fields?: Record<string, string> } = {}) {
  const { state, appleNonce, binding } = await authorize();
  const t = nowSec();
  nextIdToken = await signJwt(
    { alg: 'RS256', kid },
    { iss: APPLE, aud: env.APPLE_SERVICES_ID, sub: 'apple-sub', email: 'user@example.com', email_verified: 'true', nonce: appleNonce, iat: t, exp: t + 600, ...claims },
    key ?? appleRsa.privateKey,
  );
  return callback({ code: 'apple-code', state, ...fields }, binding);
}

async function codeFromSignIn() {
  const res = await signIn();
  assert.equal(res.status, 302);
  return new URL(res.headers.get('location')!).searchParams.get('code')!;
}

const tokenRequest = (o: Record<string, string> = {}, headers?: Record<string, string>) =>
  call('POST', '/token', { body: form({ grant_type: 'authorization_code', redirect_uri: REDIRECT, client_id: 'cf-client', client_secret: 'cf-secret-value', ...o }), headers });

test('happy path: id_token verifies against /keys and carries email, nonce and aud', async () => {
  const { loc } = await authorize();
  assert.equal(`${loc.origin}${loc.pathname}`, `${APPLE}/auth/authorize`);
  assert.equal(loc.searchParams.get('client_id'), env.APPLE_SERVICES_ID);
  assert.equal(loc.searchParams.get('redirect_uri'), `${ORIGIN}/apple/callback`);
  assert.equal(loc.searchParams.get('response_mode'), 'form_post');
  assert.equal(loc.searchParams.get('scope'), 'name email');
  assert.match(loc.search, /scope=name%20email/);

  const cb = await signIn();
  assert.equal(cb.status, 302);
  assert.equal(cb.headers.get('cache-control'), 'no-store');
  const back = new URL(cb.headers.get('location')!);
  assert.equal(`${back.origin}${back.pathname}`, REDIRECT);
  assert.equal(back.searchParams.get('state'), 'cf-state');
  assert.equal(appleCalls.length, 1);

  const res = await tokenRequest({ code: back.searchParams.get('code')! });
  assert.equal(res.status, 200);
  assert.equal(res.headers.get('cache-control'), 'no-store');
  const body = await res.json();
  assert.equal(body.token_type, 'Bearer');
  assert.equal(body.expires_in, 300);

  const { keys } = await (await call('GET', '/keys')).json();
  const [h, p, s] = body.id_token.split('.');
  const jwk = keys.find((k: { kid: string }) => k.kid === json64(h).kid);
  const pub = await crypto.subtle.importKey('jwk', jwk, RS256, false, ['verify']);
  assert.ok(await crypto.subtle.verify(RS256, pub, Buffer.from(s, 'base64url'), enc.encode(`${h}.${p}`)));
  const c = json64(p);
  assert.equal(c.iss, ORIGIN);
  assert.equal(c.aud, 'cf-client');
  assert.equal(c.sub, 'apple-sub');
  assert.equal(c.email, 'user@example.com');
  assert.equal(c.email_verified, true);
  assert.equal(c.nonce, 'cf-nonce');
  assert.equal(c.exp - c.iat, 300);

  const info = await call('GET', '/userinfo', { headers: { authorization: `Bearer ${body.access_token}` } });
  assert.deepEqual(await info.json(), { sub: 'apple-sub', email: 'user@example.com', email_verified: true });
});

test('token endpoint accepts HTTP Basic client auth', async () => {
  const code = await codeFromSignIn();
  const res = await tokenRequest({ code, client_id: '', client_secret: '' }, { authorization: `Basic ${btoa('cf-client:cf-secret-value')}` });
  assert.equal(res.status, 200);
});

test('id_token omits nonce when Cloudflare sent none', async () => {
  const res = await call('GET', authorizeQuery({ nonce: '' }).replace('&nonce=', '&x='));
  const loc = new URL(res.headers.get('location')!);
  const state = loc.searchParams.get('state')!;
  const appleNonce = loc.searchParams.get('nonce');
  const binding = /^__Host-ab=([^;]+)/.exec(res.headers.get('set-cookie')!)![1];
  const t = nowSec();
  nextIdToken = await signJwt(
    { alg: 'RS256', kid: 'apple-kid' },
    { iss: APPLE, aud: env.APPLE_SERVICES_ID, sub: 's', email: 'e@example.com', email_verified: true, nonce: appleNonce, iat: t, exp: t + 600 },
    appleRsa.privateKey,
  );
  const cb = await callback({ code: 'apple-code', state }, binding);
  const code = new URL(cb.headers.get('location')!).searchParams.get('code')!;
  const { id_token } = await (await tokenRequest({ code })).json();
  assert.equal('nonce' in json64(id_token.split('.')[1]), false);
});

for (const [name, o] of [
  ['wrong redirect_uri', { redirect_uri: 'https://evil.example/cb' }],
  ['wrong client_id', { client_id: 'other' }],
  ['wrong response_type', { response_type: 'token' }],
] as [string, Record<string, string>][]) {
  test(`/authorize with ${name} gives 400 and no Location`, async () => {
    const res = await call('GET', authorizeQuery(o));
    assert.equal(res.status, 400);
    assert.equal(res.headers.get('location'), null);
  });
}

test('tampered state is rejected', async () => {
  const { state, binding } = await authorize();
  const res = await callback({ code: 'apple-code', state: tamper(state) }, binding);
  assert.equal(res.status, 400);
  assert.equal(res.headers.get('location'), null);
  assert.equal(appleCalls.length, 0);
});

test('expired state is rejected', async () => {
  const { state, binding } = await authorize();
  const res = await later(601, () => callback({ code: 'apple-code', state }, binding));
  assert.equal(res.status, 400);
  assert.equal(appleCalls.length, 0);
});

test('/authorize sets the browser-binding cookie', async () => {
  const { res } = await authorize();
  assert.match(res.headers.get('set-cookie')!, /^__Host-ab=[\w-]{43}; Path=\/; Secure; HttpOnly; SameSite=None; Max-Age=600$/);
});

test('callback without the binding cookie is rejected', async () => {
  const { state } = await authorize();
  const res = await callback({ code: 'apple-code', state });
  assert.equal(res.status, 400);
  assert.equal(res.headers.get('location'), null);
  assert.equal(appleCalls.length, 0);
});

test("callback with another browser's binding cookie is rejected (login CSRF)", async () => {
  const attacker = await authorize();
  const victim = await authorize();
  const res = await callback({ code: 'apple-code', state: attacker.state }, victim.binding);
  assert.equal(res.status, 400);
  assert.equal(appleCalls.length, 0);
});

test('callback clears the binding cookie', async () => {
  for (const res of [await signIn(), await callback({ state: 'x' })]) {
    assert.match(res.headers.get('set-cookie')!, /__Host-ab=; Path=\/; Secure; HttpOnly; SameSite=None; Max-Age=0/);
  }
});

test("Apple error with a valid state goes back to Cloudflare with access_denied", async () => {
  const { state, binding } = await authorize();
  const res = await callback({ error: 'user_cancelled_authorize', state }, binding);
  assert.equal(res.status, 302);
  const back = new URL(res.headers.get('location')!);
  assert.equal(`${back.origin}${back.pathname}`, REDIRECT);
  assert.equal(back.searchParams.get('error'), 'access_denied');
  assert.equal(back.searchParams.get('state'), 'cf-state');
  assert.equal(back.searchParams.get('code'), null);
  assert.equal(appleCalls.length, 0);
});

test('Apple error with an invalid state or no binding cookie is a 400 page', async () => {
  const { state, binding } = await authorize();
  for (const res of [await callback({ error: 'user_cancelled_authorize', state: tamper(state) }, binding), await callback({ error: 'user_cancelled_authorize', state })]) {
    assert.equal(res.status, 400);
    assert.equal(res.headers.get('location'), null);
  }
});

test('oversized code, state and body are rejected', async () => {
  const { state, binding } = await authorize();
  assert.equal((await callback({ code: 'c'.repeat(513), state }, binding)).status, 400);
  assert.equal((await callback({ code: 'apple-code', state: 'A'.repeat(2049) }, binding)).status, 400);
  assert.equal((await callback({ code: 'apple-code', state, pad: 'x'.repeat(16 * 1024) }, binding)).status, 413);
  assert.equal((await callback({ code: 'apple-code', state }, binding, { 'content-length': '20000' })).status, 413);
  assert.equal(appleCalls.length, 0);
});

test('/authorize refuses a Cloudflare state too long for the callback', async () => {
  const res = await call('GET', authorizeQuery({ state: 's'.repeat(2000) }));
  assert.equal(res.status, 400);
  assert.equal(res.headers.get('location'), null);
});

for (const [name, opts] of [
  ['wrong aud', { claims: { aud: 'someone.else' } }],
  ['wrong iss', { claims: { iss: 'https://evil.example' } }],
  ['bad signature', { key: 'other' }],
  ['unknown kid', { kid: 'nope' }],
  ['nonce mismatch', { claims: { nonce: 'other-nonce' } }],
  ['email_verified false', { claims: { email_verified: 'false' } }],
  ['missing email', { claims: { email: undefined } }],
  ['expired', { claims: { exp: nowSec() - 120 } }],
] as [string, { claims?: Record<string, unknown>; key?: 'other'; kid?: string }][]) {
  test(`Apple id_token with ${name} is rejected`, async () => {
    const res = await signIn({ ...opts, key: opts.key === 'other' ? otherRsa.privateKey : undefined });
    assert.equal(res.status, 403);
    assert.equal(res.headers.get('location'), null);
  });
}

test('/token with a wrong client secret (form) gives invalid_client', async () => {
  const res = await tokenRequest({ code: await codeFromSignIn(), client_secret: 'wrong' });
  assert.equal(res.status, 401);
  assert.equal((await res.json()).error, 'invalid_client');
});

test('/token with a wrong client secret (Basic) gives invalid_client', async () => {
  const res = await tokenRequest({ code: await codeFromSignIn(), client_id: '', client_secret: '' }, { authorization: `Basic ${btoa('cf-client:wrong')}` });
  assert.equal(res.status, 401);
  assert.equal((await res.json()).error, 'invalid_client');
});

test('/token with an expired code gives invalid_grant', async () => {
  const code = await codeFromSignIn();
  const res = await later(61, () => tokenRequest({ code }));
  assert.equal(res.status, 400);
  assert.equal((await res.json()).error, 'invalid_grant');
});

test('/token with a tampered code gives invalid_grant', async () => {
  const res = await tokenRequest({ code: tamper(await codeFromSignIn()) });
  assert.equal(res.status, 400);
  assert.equal((await res.json()).error, 'invalid_grant');
});

test('/token rejects an Apple state used as a code', async () => {
  const { state } = await authorize();
  const res = await tokenRequest({ code: state });
  assert.equal((await res.json()).error, 'invalid_grant');
});

test('/token with a wrong redirect_uri gives invalid_grant', async () => {
  const res = await tokenRequest({ code: await codeFromSignIn(), redirect_uri: 'https://evil.example/cb' });
  assert.equal(res.status, 400);
  assert.equal((await res.json()).error, 'invalid_grant');
});

test('/token with a wrong grant_type gives unsupported_grant_type', async () => {
  const res = await tokenRequest({ code: await codeFromSignIn(), grant_type: 'client_credentials' });
  assert.equal(res.status, 400);
  assert.equal((await res.json()).error, 'unsupported_grant_type');
});

test('/userinfo with a bad token gives 401', async () => {
  for (const headers of [{}, { authorization: 'Bearer nope' }, { authorization: `Bearer ${tamper(await codeFromSignIn())}` }] as Record<string, string>[]) {
    assert.equal((await call('GET', '/userinfo', { headers })).status, 401);
  }
});

test('/keys exposes no private JWK fields', async () => {
  const { keys } = await (await call('GET', '/keys')).json();
  assert.deepEqual(Object.keys(keys[0]).sort(), ['alg', 'e', 'kid', 'kty', 'n', 'use']);
});

test('discovery document and 404s', async () => {
  const d = await (await call('GET', '/.well-known/openid-configuration')).json();
  assert.equal(d.issuer, ORIGIN);
  assert.equal(d.jwks_uri, `${ORIGIN}/keys`);
  assert.equal((await call('GET', '/token')).status, 404);
  assert.equal((await call('GET', '/apple/callback')).status, 404);
  assert.equal((await call('GET', '/nope')).status, 404);
});

// The id_token's claims and /userinfo after a sign-in with these extra form fields from Apple.
async function claimsAfter(fields: Record<string, string>) {
  const cb = await signIn({ fields });
  assert.equal(cb.status, 302);
  const body = await (await tokenRequest({ code: new URL(cb.headers.get('location')!).searchParams.get('code')! })).json();
  const info = await (await call('GET', '/userinfo', { headers: { authorization: `Bearer ${body.access_token}` } })).json();
  return { idToken: json64(body.id_token.split('.')[1]), info };
}

test("Apple's name from a first sign-in goes into the id_token and /userinfo as name", async () => {
  const user = JSON.stringify({ name: { firstName: ' Änne\u0007 ', lastName: 'Beispiel' }, email: 'user@example.com' });
  const { idToken, info } = await claimsAfter({ user });
  assert.equal(idToken.name, 'Änne Beispiel');
  assert.equal(idToken.email, 'user@example.com');
  assert.equal(info.name, 'Änne Beispiel');

  assert.equal((await claimsAfter({ user: JSON.stringify({ name: { firstName: 'Anna' } }) })).idToken.name, 'Anna');
  // C1 control U+009B and the right-to-left override U+202E are dropped too
  const tricky = JSON.stringify({ name: { firstName: '\u202EAnna\u009b', lastName: 'B\u200Bee' } });
  assert.equal((await claimsAfter({ user: tricky })).idToken.name, 'Anna Bee');
});

test('without a usable user field there is no name claim and the sign-in still works', async () => {
  const unusable = [
    'not json',
    'null',
    '[]',
    JSON.stringify({ email: 'user@example.com' }),
    JSON.stringify({ name: { firstName: 42, lastName: { x: 1 } } }),
    JSON.stringify({ name: { firstName: '   ', lastName: '' } }),
    JSON.stringify({ name: { firstName: 'x'.repeat(65) } }),
    JSON.stringify({ name: { firstName: 'Anna', pad: 'x'.repeat(1100) } }),
  ];
  for (const user of unusable) {
    const { idToken, info } = await claimsAfter({ user });
    assert.equal(idToken.sub, 'apple-sub', user);
    assert.ok(!('name' in idToken), user);
    assert.ok(!('name' in info), user);
  }
  assert.ok(!('name' in (await claimsAfter({})).idToken));
});

test('discovery lists the name claim', async () => {
  const d = await (await call('GET', '/.well-known/openid-configuration')).json();
  assert.ok(d.claims_supported.includes('name'));
  assert.deepEqual(d.scopes_supported, ['openid', 'email']);
});

test("no workers.dev address and no preview URLs beside the Worker's own domain", () => {
  const config = readFileSync(new URL('../cloudflare.config.ts', import.meta.url), 'utf8');
  assert.match(config, /^\s*workersDev: false,/m);
  assert.match(config, /^\s*previewUrls: false,/m);
});
