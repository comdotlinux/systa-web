import { test, before, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import worker, { MAX_NAME, emailOf, validName, type Env } from '../src/index.ts';

const RS256 = { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' };
const enc = new TextEncoder();
const b64u = (b: string | ArrayBuffer | Uint8Array): string =>
  (typeof b === 'string' ? Buffer.from(b) : Buffer.from(new Uint8Array(b))).toString('base64url');
const nowSec = () => Math.floor(Date.now() / 1000);

const TEAM = 'https://team.example';
const AUD = 'names-app-aud';
const ORIGIN = 'https://names.example';
const rsa = (): Promise<CryptoKeyPair> =>
  crypto.subtle.generateKey({ ...RS256, modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]) }, true, ['sign', 'verify']);

let env: Env;
let kv: Map<string, string>;
let accessRsa: CryptoKeyPair;
let otherRsa: CryptoKeyPair;
let certFetches: number;

before(async () => {
  accessRsa = await rsa();
  otherRsa = await rsa();
  const jwk = await crypto.subtle.exportKey('jwk', accessRsa.publicKey);
  // Stand-in for Access: the team's certs, and nothing else may be fetched.
  globalThis.fetch = (async (url: string) => {
    if (url === `${TEAM}/cdn-cgi/access/certs`) {
      certFetches++;
      return Response.json({ keys: [{ ...jwk, kid: 'access-kid', alg: 'RS256', use: 'sig' }] });
    }
    throw new Error(`unexpected fetch ${url}`);
  }) as typeof fetch;
});

beforeEach(() => {
  kv = new Map();
  certFetches = 0;
  env = {
    NAMES: {
      get: async (key) => kv.get(key) ?? null,
      put: async (key, value) => void kv.set(key, value),
    },
    ACCESS_TEAM: TEAM,
    ACCESS_AUD: AUD,
    SERVICE_CLIENT_ID: 'client-id.access',
  };
});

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

async function jwt(claims: Record<string, unknown> = {}, { key, kid = 'access-kid', alg = 'RS256' }: { key?: CryptoKey; kid?: string | null; alg?: string } = {}) {
  const t = nowSec();
  // a service token's JWT: no email, the client id as common_name
  const payload = { iss: TEAM, aud: [AUD], sub: '', common_name: 'client-id.access', type: 'app', iat: t, nbf: t, exp: t + 600, ...claims };
  const input = `${b64u(JSON.stringify(kid === null ? { alg } : { alg, kid }))}.${b64u(JSON.stringify(payload))}`;
  return `${input}.${b64u(await crypto.subtle.sign(RS256, key ?? accessRsa.privateKey, enc.encode(input)))}`;
}

async function call(method: string, path: string, { body, token }: { body?: string | Uint8Array; token?: string | null } = {}) {
  const t = token === undefined ? await jwt() : token;
  const headers: Record<string, string> = t === null ? {} : { 'Cf-Access-Jwt-Assertion': t };
  return worker.fetch(new Request(`${ORIGIN}${path}`, { method, body, headers }), env);
}

const ANNA = '/names/anna%40example.com';

test('PUT stores the trimmed name under the email, GET reads it back as text', async () => {
  const put = await call('PUT', ANNA, { body: '  Änne Müller \n' });
  assert.equal(put.status, 204);
  assert.equal(await put.text(), '');
  assert.equal(kv.get('anna@example.com'), 'Änne Müller');

  const get = await call('GET', ANNA);
  assert.equal(get.status, 200);
  assert.equal(get.headers.get('content-type'), 'text/plain; charset=utf-8');
  assert.equal(get.headers.get('cache-control'), 'no-store');
  assert.equal(await get.text(), 'Änne Müller');
});

test('GET of an email without a name is 404', async () => {
  assert.equal((await call('GET', '/names/bob%40example.com')).status, 404);
});

test('PUT replaces an earlier name', async () => {
  await call('PUT', ANNA, { body: 'Anna' });
  await call('PUT', ANNA, { body: 'Anne' });
  assert.equal(kv.get('anna@example.com'), 'Anne');
});

test('names that are empty, too long, with control characters or not UTF-8 are 400 and store nothing', async () => {
  const bad: (string | Uint8Array)[] = ['', '   ', 'x'.repeat(MAX_NAME + 1), 'An\u0000na', 'An\nna', 'An\u009bna', 'An\u202Ena', 'An\u200Bna', new Uint8Array([0xff, 0xfe])];
  for (const body of bad) {
    assert.equal((await call('PUT', ANNA, { body })).status, 400, JSON.stringify(String(body)));
  }
  assert.equal(kv.size, 0);
  assert.equal((await call('PUT', ANNA, { body: '😀'.repeat(MAX_NAME) })).status, 204); // code points, not UTF-16 units
});

test('a body over 1 KB is 413', async () => {
  assert.equal((await call('PUT', ANNA, { body: 'x'.repeat(1025) })).status, 413);
  assert.equal(kv.size, 0);
});

test('only lower-case, sane emails are keys', async () => {
  for (const path of ['/names/Anna%40example.com', '/names/anna', '/names/a%40b%40example.com', '/names/anna%40example', '/names/%E0%A4%A', `/names/${'a'.repeat(250)}%40example.com`]) {
    assert.equal((await call('GET', path)).status, 400, path);
    assert.equal((await call('PUT', path, { body: 'Anna' })).status, 400, path);
  }
  assert.equal(kv.size, 0);
  assert.equal(emailOf('/names/anna.b%2Btag%40example.co.uk'), 'anna.b+tag@example.co.uk');
});

test('nothing but GET and PUT on /names/<email>: no list, no delete', async () => {
  await call('PUT', ANNA, { body: 'Anna' });
  for (const method of ['DELETE', 'POST', 'PATCH']) {
    const res = await call(method, ANNA, { body: method === 'DELETE' ? undefined : 'x' });
    assert.equal(res.status, 405, method);
    assert.equal(res.headers.get('allow'), 'GET, PUT');
  }
  for (const path of ['/', '/names', '/names/', '/names/anna%40example.com/x', '/keys', '/names/anna@example.com/']) {
    assert.equal((await call('GET', path)).status, 404, path);
  }
  assert.equal(kv.get('anna@example.com'), 'Anna');
});

test('without a valid Access JWT every request is 403, before routing', async () => {
  const t = nowSec();
  const refused: (string | null)[] = [
    null,
    '',
    'not.a.jwt',
    await jwt({}, { key: otherRsa.privateKey }),
    await jwt({ aud: ['another-app'] }),
    await jwt({ aud: 'another-app' }),
    await jwt({ iss: 'https://other.example' }),
    await jwt({ exp: t - 3600 }),
    await jwt({ nbf: t + 3600 }),
    await jwt({ exp: undefined }),
    await jwt({}, { kid: 'unknown-kid' }),
    await jwt({}, { alg: 'HS256' }),
  ];
  for (const token of refused) {
    for (const [method, path] of [['GET', ANNA], ['PUT', ANNA], ['GET', '/nope'], ['DELETE', ANNA]]) {
      assert.equal((await call(method, path, { token, body: method === 'PUT' ? 'Mallory' : undefined })).status, 403, `${method} ${path}`);
    }
  }
  assert.equal(kv.size, 0);
});

test('an empty or placeholder ACCESS_AUD lets nobody in', async () => {
  env.ACCESS_AUD = '';
  assert.equal((await call('GET', ANNA, { token: await jwt({ aud: [''] }) })).status, 403);
  env.ACCESS_AUD = 'SYSTA_NAMES_ACCESS_AUD';
  assert.equal((await call('GET', ANNA, { token: await jwt({ aud: ['SYSTA_NAMES_ACCESS_AUD'] }) })).status, 403);
});

test("only the Pi's service token gets in: another service token or a person's JWT for the same app is 403", async () => {
  await call('PUT', ANNA, { body: 'Anna' });
  const refused = [
    await jwt({ common_name: 'other-client.access' }),
    await jwt({ common_name: undefined, email: 'mallory@example.com', sub: 'user-id', type: 'app' }),
    await jwt({ common_name: '' }),
    await jwt({ common_name: ['client-id.access'] }),
  ];
  for (const token of refused) {
    assert.equal((await call('GET', ANNA, { token })).status, 403);
    assert.equal((await call('PUT', ANNA, { token, body: 'Mallory' })).status, 403);
  }
  assert.equal(kv.get('anna@example.com'), 'Anna');
});

test('an empty or placeholder SERVICE_CLIENT_ID lets nobody in', async () => {
  for (const id of ['', 'SYSTA_NAMES_SERVICE_CLIENT_ID']) {
    env.SERVICE_CLIENT_ID = id;
    assert.equal((await call('GET', ANNA, { token: await jwt({ common_name: id }) })).status, 403, id);
  }
});

test('a JWT without a kid is 403 and fetches nothing', async () => {
  await call('GET', ANNA); // certs cached
  const before = certFetches;
  assert.equal((await call('GET', ANNA, { token: await jwt({}, { kid: null }) })).status, 403);
  assert.equal((await call('GET', ANNA, { token: await jwt({}, { kid: '' }) })).status, 403);
  assert.equal(certFetches, before);
});

test("Access's certs are cached; an unknown kid refetches them at most once a minute", async () => {
  await later(4000, async () => {
    await call('GET', ANNA); // the cache is over an hour old here: one fetch
    const before = certFetches;
    await call('GET', ANNA);
    for (let i = 0; i < 5; i++) {
      assert.equal((await call('GET', ANNA, { token: await jwt({}, { kid: `made-up-${i}` }) })).status, 403);
    }
    assert.equal(certFetches, before);
  });
  await later(4061, async () => {
    // a minute later a new kid (Access rotated its key) may refetch, once
    await call('GET', ANNA, { token: await jwt({}, { kid: 'rotated' }) });
    await call('GET', ANNA, { token: await jwt({}, { kid: 'rotated-again' }) });
  });
  assert.equal(certFetches, 2);
});

test('a KV failure is a 500 without details', async () => {
  env.NAMES = { get: async () => { throw new Error('anna@example.com'); }, put: async () => { throw new Error('x'); } };
  const res = await call('GET', ANNA);
  assert.equal(res.status, 500);
  assert.doesNotMatch(await res.text(), /anna/);
});

test('validName trims and counts code points', () => {
  assert.equal(validName(' Anna '), 'Anna');
  assert.equal(validName('x'.repeat(MAX_NAME)), 'x'.repeat(MAX_NAME));
  assert.equal(validName('x'.repeat(MAX_NAME + 1)), null);
  assert.equal(validName('\t'), null);
  assert.equal(validName('Anna\u009b'), null); // C1 control (CSI)
  assert.equal(validName('\u202Eanna'), null); // right-to-left override
});
