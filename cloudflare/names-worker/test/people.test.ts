// SPDX-License-Identifier: GPL-3.0-or-later
// The numbers in the test names are the acceptance criteria of the admin area's plan.
import { test, before, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import worker, { type Env } from '../src/index.ts';
import { includeWith, type Denied, type Person, type Rejected } from '../src/people.ts';

const RS256 = { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' };
const TEAM = 'https://team.example';
const API = 'https://api.cloudflare.com/client/v4/accounts/account-id/access/';
const TOKEN = 'marker-of-the-api-token';
const HOST = 'heating.example.com';
const AUDS = ['viewer-aud', 'admin-1', 'admin-2', 'admin-3', 'admin-4'];
const DAY = 86_400_000;
const HOUR = 3_600_000;
const b64u = (b: string | ArrayBuffer): string => (typeof b === 'string' ? Buffer.from(b) : Buffer.from(new Uint8Array(b))).toString('base64url');
const ago = (ms: number): string => `${new Date(Date.now() - ms).toISOString().slice(0, 19)}Z`;
const expiry = (lastTry: string): number => (Date.parse(lastTry) + 7 * DAY) / 1000;

type Rule = Record<string, unknown>;
type Call = { method: string; path: string; body: any };
const rule = (email: string): Rule => ({ email: { email } });
const DOMAIN_RULE = { email_domain: { domain: 'example.org' } };
const EXCLUDE = [rule('blocked@example.com')];
const REQUIRE = [{ geo: { country_code: 'DE' } }];

let key: CryptoKeyPair;
let otherKey: CryptoKeyPair;
let token: string; // the Pi's service token
let env: Env;
let names: Map<string, string>;
let pending: Map<string, { value: string; expiration: number; metadata: Denied | Rejected }>;
let puts: string[]; // keys written to PENDING
let groups: Record<string, { name: string; include: Rule[]; exclude?: Rule[]; require: Rule[]; id: string }>;
let users: Rule[];
let log: Rule[];
let calls: Call[]; // every request to Cloudflare's API
let fail: (call: Call) => Response | undefined | Promise<Response | undefined>;
let background: Promise<unknown>[]; // given to ctx.waitUntil
let logged: number;
let wrongLimits: string[] = []; // calls without the time limit of 5 seconds; the first one fetches the certs

const METHODS = Object.keys(console).filter((k) => typeof (console as any)[k] === 'function');
const realConsole = Object.fromEntries(METHODS.map((k) => [k, (console as any)[k]]));
const realNow = Date.now;
const limits = new WeakMap<AbortSignal, number>(); // the milliseconds each abort signal was made with
const realTimeout = AbortSignal.timeout;
AbortSignal.timeout = (ms) => {
  const signal = realTimeout.call(AbortSignal, ms);
  limits.set(signal, ms);
  return signal;
};

async function jwt(claims: Rule, by: CryptoKeyPair = key): Promise<string> {
  const t = Math.floor(realNow() / 1000);
  const input = `${b64u(JSON.stringify({ alg: 'RS256', kid: 'kid' }))}.${b64u(JSON.stringify({ iss: TEAM, nbf: t, exp: t + 600, ...claims }))}`;
  return `${input}.${b64u(await crypto.subtle.sign(RS256, by.privateKey, new TextEncoder().encode(input)))}`;
}

before(async () => {
  const rsa = () => crypto.subtle.generateKey({ ...RS256, modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]) }, true, ['sign', 'verify']);
  key = await rsa();
  otherKey = await rsa();
  const jwk = await crypto.subtle.exportKey('jwk', key.publicKey);
  token = await jwt({ aud: ['aud'], common_name: 'client-id.access' });

  // Stand-in for Access's certs and Cloudflare's API; nothing else may be fetched.
  globalThis.fetch = (async (url: string, init: RequestInit = {}) => {
    if (limits.get(init.signal!) !== 5000) wrongLimits.push(url);
    if (url === `${TEAM}/cdn-cgi/access/certs`) return Response.json({ keys: [{ ...jwk, kid: 'kid' }] });
    assert.ok(url.startsWith(API), url);
    assert.equal(new Headers(init.headers).get('authorization'), `Bearer ${TOKEN}`);
    const call = { method: init.method ?? 'GET', path: url.slice(API.length), body: init.body ? JSON.parse(String(init.body)) : undefined };
    calls.push(call);
    const failure = await fail(call);
    if (failure) return failure;
    const ok = (result: unknown) => Response.json({ success: true, errors: [], result });
    const id = call.path.startsWith('groups/') ? call.path.slice('groups/'.length) : '';
    if (groups[id] && call.method === 'GET') return ok(groups[id]);
    if (groups[id] && call.method === 'PUT') return ok(Object.assign(groups[id], call.body));
    if (call.path === 'users?per_page=1000') return ok(users);
    if (call.path.startsWith('logs/access_requests?limit=1000&per_page=1000&direction=desc&since=')) return ok(log);
    if (call.path === 'organizations/revoke_user' && call.method === 'POST') return ok(true);
    throw new Error('unexpected call');
  }) as typeof fetch;
});

beforeEach(() => {
  names = new Map([['anna@example.com', 'Anna']]);
  pending = new Map();
  puts = [];
  calls = [];
  log = [];
  background = [];
  fail = () => undefined;
  groups = {
    viewers: { id: 'viewers', name: 'Heating viewers', include: ['zoe@example.com', 'anna@example.com', 'Bob@Example.com', 'carol@example.com'].map(rule), exclude: EXCLUDE, require: REQUIRE },
    admins: { id: 'admins', name: 'Heating admins', include: ['zoe@example.com', 'carol@example.com', 'anna@example.com'].map(rule), exclude: [], require: [] },
  };
  users = [
    { email: 'Bob@Example.com', name: 'Bob Cloud', last_successful_login: '2026-12-02T10:00:00Z' },
    { email: 'anna@example.com', name: 'Anna Cloud', last_successful_login: '2026-12-01T10:00:00Z' },
    { email: 'carol@example.com', name: '', last_successful_login: null },
  ];
  env = {
    NAMES: { get: async (k) => names.get(k) ?? null, put: async (k, v) => void names.set(k, v) },
    ACCESS_TEAM: TEAM,
    ACCESS_AUD: 'aud',
    SERVICE_CLIENT_ID: 'client-id.access',
    PENDING: {
      get: async (name) => pending.get(name)?.value ?? null,
      // one key per page, as KV may do
      list: async ({ cursor }) => {
        const at = Number(cursor ?? 0);
        const keys = [...pending].slice(at, at + 1).map(([name, { metadata }]) => ({ name, metadata }));
        return at + 1 < pending.size ? { keys, list_complete: false, cursor: String(at + 1) } : { keys, list_complete: true };
      },
      put: async (name, value, { expiration, metadata }) => {
        assert.ok(expiration >= realNow() / 1000 + 60, 'KV refuses an expiry less than 60 seconds ahead');
        puts.push(name);
        pending.set(name, { value, expiration, metadata });
      },
    },
    CF_API_TOKEN: TOKEN,
    FIXED_ADMINS: ' Anna@example.com, gone@example.com,',
    ACCOUNT_ID: 'account-id',
    VIEWERS_GROUP: 'viewers',
    ADMINS_GROUP: 'admins',
    APP_DOMAIN: HOST,
    ACTOR_AUDS: AUDS.join(','),
  };
  logged = 0;
  for (const k of METHODS) (console as any)[k] = () => void logged++;
});

afterEach(() => {
  Date.now = realNow;
  Object.assign(console, realConsole);
  assert.equal(logged, 0, '28: the Worker must not log');
  assert.deepEqual(wrongLimits, [], '24: every call is aborted after 5 seconds');
});

const ACTOR = 'zoe@example.com'; // an admin who is not fixed
const actorJwt = (email: string, claims: Rule = {}): Promise<string> => jwt({ aud: [AUDS[0]], email, ...claims });

type Options = { service?: string | null; actor?: string; as?: string | null };
async function call(method: string, path: string, body?: BodyInit, { service = token, actor = ACTOR, as }: Options = {}): Promise<Response> {
  const proof = as === undefined ? await actorJwt(actor) : as;
  const headers = { ...(service !== null && { 'Cf-Access-Jwt-Assertion': service }), ...(proof !== null && { 'X-Systa-Actor-Jwt': proof }) };
  const init = { method, body, headers, ...(body instanceof ReadableStream && { duplex: 'half' }) };
  const res = await worker.fetch(new Request(`https://names.example${path}`, init), env, { waitUntil: (work) => void background.push(work) });
  // 28: whatever the answer, it holds no token, and only the list holds an email
  const seen = `${await res.clone().text()} ${JSON.stringify([...res.headers])}`;
  assert.ok(!seen.includes(TOKEN));
  if (path.startsWith('/people') && res.status !== 200) assert.ok(!seen.includes('@'), seen);
  return res;
}
const answer = async (res: Promise<Response>): Promise<string> => `${(await res).status} ${await (await res).text()}`;
const at = (email: string): string => `/people/${encodeURIComponent(email)}`;
const listing = async (): Promise<{ pending: string; people: Person[] }> => {
  const res = await call('GET', '/people');
  assert.equal(res.status, 200);
  return (await res.json()) as { pending: string; people: Person[] };
};
const listed = async (email: string): Promise<Person | undefined> => (await listing()).people.find((p) => p.email === email);
const writes = (): Call[] => calls.filter((c) => c.method !== 'GET');
const written = (): string[] => writes().map((c) => c.path);
const emails = (group: string): unknown[] => groups[group].include.map((r: any) => r.email?.email);
const broken = (status: number): Response => Response.json({ success: false, errors: [{ message: 'bob@example.com' }] }, { status });
const denied = (email: string, created_at: string, more: Rule = {}): Rule =>
  ({ user_email: email, allowed: false, app_domain: HOST, connection: 'google', created_at, ...more });
const stored = (email: string, lastTry: string): void =>
  void pending.set(email, { value: '', expiration: expiry(lastTry), metadata: { email, lastTry, via: ['Google'] } });
const CHANGES: [string, string | undefined][] = [['PUT', 'viewer'], ['PUT', 'admin'], ['PUT', 'unadmin'], ['DELETE', undefined]];

// --- the list ---

test('GET /people lists fixed admins, admins, viewers, pending, with roles, names and last logins', async () => {
  names.set('dave@example.com', 'Dave');
  const [older, newer] = [ago(5 * HOUR), ago(HOUR)];
  log = [denied('dave@example.com', ago(7 * HOUR), { connection: 'github' }), denied('dave@example.com', ago(6 * HOUR), { connection: 'onetimepin' }), denied('erin@example.com', newer, { connection: 'oidc' }), denied('dave@example.com', older)];
  const res = await call('GET', '/people');
  assert.equal(res.headers.get('content-type'), 'application/json; charset=utf-8');
  assert.equal(res.headers.get('cache-control'), 'no-store');
  assert.deepEqual(await res.json(), {
    pending: 'ok',
    people: [
      { email: 'anna@example.com', name: 'Anna', role: 'admin', fixed: true, lastLogin: '2026-12-01T10:00:00Z' },
      { email: 'carol@example.com', name: null, role: 'admin', fixed: false, lastLogin: null },
      { email: 'zoe@example.com', name: null, role: 'admin', fixed: false, lastLogin: null },
      { email: 'bob@example.com', name: 'Bob Cloud', role: 'viewer', fixed: false, lastLogin: '2026-12-02T10:00:00Z' },
      { email: 'erin@example.com', name: null, role: 'pending', fixed: false, lastTry: newer, via: ['Apple'] },
      { email: 'dave@example.com', name: 'Dave', role: 'pending', fixed: false, lastTry: older, via: ['Google', 'email code', 'github'] },
    ],
  });
  assert.deepEqual(writes(), []);
  const since = Date.parse(calls.find((c) => c.path.startsWith('logs/'))!.path.split('since=')[1]);
  assert.ok(Math.abs(Date.now() - DAY - since) < 10_000);
});

test('26: the members are listed without the login log, the pending store, the users list or a name', async () => {
  const members = ['anna@example.com', 'carol@example.com', 'zoe@example.com', 'bob@example.com'];
  const full = env.PENDING!;
  stored('dave@example.com', ago(DAY));

  fail = (c) => (c.path.startsWith('logs/') ? broken(403) : undefined);
  let { pending: state, people } = await listing();
  assert.equal(state, 'logs 403');
  assert.deepEqual(people.map((p) => p.email), members);

  fail = () => undefined;
  for (const part of ['list', 'get'] as const) {
    env.PENDING = { ...full, [part]: async () => { throw new Error('dave@example.com'); } };
    ({ pending: state, people } = await listing());
    assert.equal(state, 'pending 0', part);
    assert.deepEqual(people.map((p) => p.email), members);
  }

  env.PENDING = full;
  fail = (c) => (c.path.startsWith('users') ? broken(500) : undefined);
  ({ pending: state, people } = await listing());
  assert.equal(state, 'ok');
  assert.deepEqual(people.map((p) => p.email), [...members, 'dave@example.com']);
  assert.ok(people.slice(0, 4).every((p) => p.lastLogin === null));

  fail = () => undefined;
  env.NAMES.get = async (k) => { if (k === 'zoe@example.com') throw new Error(k); return `Name of ${k}`; };
  ({ people } = await listing());
  assert.deepEqual(people.map((p) => p.name), people.map((p) => (p.email === 'zoe@example.com' ? null : `Name of ${p.email}`)));
});

// --- the actor ---

test('19: without a valid actor JWT every request is 401 "actor jwt" and calls nothing', async () => {
  const t = Math.floor(Date.now() / 1000);
  const refused = [
    null,
    '',
    'not.a.jwt',
    token, // the Pi's own service token
    await jwt({ aud: [AUDS[0]], email: ACTOR }, otherKey),
    await actorJwt(ACTOR, { exp: t - 3600 }),
    await actorJwt(ACTOR, { nbf: t + 3600 }),
    await actorJwt(ACTOR, { aud: ['aud'] }),
    await actorJwt(ACTOR, { aud: [AUDS.join(',')] }),
    await actorJwt(ACTOR, { iss: 'https://other.example' }),
    await actorJwt(ACTOR, { email: undefined }),
    await actorJwt(ACTOR, { email: [ACTOR] }),
  ];
  for (const [i, as] of refused.entries()) {
    assert.equal(await answer(call('GET', '/people', undefined, { as })), '401 actor jwt', String(i));
    for (const [method, body] of CHANGES) assert.equal(await answer(call(method, at('bob@example.com'), body, { as })), '401 actor jwt', String(i));
  }
  assert.deepEqual(calls, []);
});

test('19: a JWT for each of the five AUDs is accepted; the email may be in mixed case', async () => {
  for (const aud of AUDS) {
    for (const claim of [aud, [aud]]) assert.equal((await call('GET', '/people', undefined, { as: await actorJwt('Zoe@Example.com', { aud: claim }) })).status, 200, aud);
  }
});

test('19: an actor who is not in the admins group now is 401 "not admin": a viewer, a stranger, a fixed admin in no group, a just demoted admin', async () => {
  assert.equal((await call('PUT', at('carol@example.com'), 'unadmin')).status, 204);
  calls = [];
  for (const actor of ['bob@example.com', 'nobody@example.com', 'gone@example.com', 'carol@example.com']) {
    assert.equal(await answer(call('GET', '/people', undefined, { actor })), '401 not admin');
    for (const [method, body] of CHANGES) {
      for (const target of ['dave@example.com', 'anna@example.com', actor]) assert.equal(await answer(call(method, at(target), body, { actor })), '401 not admin');
    }
  }
  assert.deepEqual(writes(), []);
  assert.ok(calls.every((c) => c.path === 'groups/admins'));
});

test('19: the clock of a JWT may differ by 60 seconds, not more', async () => {
  const t = Math.floor(Date.now() / 1000);
  for (const [claims, status] of [[{ exp: t - 40 }, 200], [{ exp: t - 80 }, 401], [{ nbf: t + 40 }, 200], [{ nbf: t + 80 }, 401]] as const) {
    assert.equal((await call('GET', '/people', undefined, { as: await actorJwt(ACTOR, claims) })).status, status, JSON.stringify(claims));
  }
});

test('19: an address that only looks like another after lower-casing (Kelvin sign) is another person', async () => {
  const kelvin = '\u212aarl@example.com';
  assert.equal(kelvin.toLowerCase(), 'karl@example.com');
  groups.admins.include.push(rule('karl@example.com'));
  assert.equal((await call('GET', '/people', undefined, { actor: 'Karl@example.com' })).status, 200);
  assert.equal(await answer(call('GET', '/people', undefined, { actor: kelvin })), '401 not admin');

  groups.admins.include = [rule(ACTOR), rule(kelvin)];
  users = [{ email: kelvin, last_successful_login: ago(HOUR) }];
  log = [denied(kelvin, ago(HOUR))];
  assert.equal(await listed('karl@example.com'), undefined);
  assert.equal((await call('PUT', at('karl@example.com'), 'unadmin')).status, 404);
});

test('19: nobody changes their own row: 422 and no write, also for a fixed admin', async () => {
  groups.admins.include.push(rule('Erin@Example.com'));
  for (const actor of [ACTOR, 'anna@example.com', 'erin@example.com']) {
    for (const [method, body] of CHANGES) assert.equal((await call(method, at(actor), body, { actor })).status, 422, `${method} ${actor}`);
  }
  assert.deepEqual(writes(), []);
});

test('20: a fixed admin as target is 409: one read for the actor, no write, no revoke; as actor they may change others', async () => {
  for (const email of ['anna@example.com', 'gone@example.com']) {
    for (const [method, body] of CHANGES) {
      calls = [];
      assert.equal((await call(method, at(email), body)).status, 409, `${method} ${email}`);
      assert.deepEqual(calls.map((c) => `${c.method} ${c.path}`), ['GET groups/admins']);
    }
  }
  assert.equal((await call('PUT', at('dave@example.com'), 'viewer', { actor: 'anna@example.com' })).status, 204);
});

// --- the verbs ---

test('21: viewer lets a new person into the viewers group only; every other rule passes through', async () => {
  groups.viewers.include.push(DOMAIN_RULE);
  const before = [...groups.viewers.include];
  assert.equal((await call('PUT', at('dave@example.com'), 'viewer')).status, 204);
  assert.deepEqual(writes(), [{ method: 'PUT', path: 'groups/viewers', body: { name: 'Heating viewers', include: [...before, rule('dave@example.com')], exclude: EXCLUDE, require: REQUIRE } }]);
});

test('21: viewer for an admin or a viewer writes nothing, also when the group has the email in mixed case', async () => {
  for (const email of ['carol@example.com', 'bob@example.com']) assert.equal((await call('PUT', at(email), 'viewer')).status, 204);
  assert.deepEqual(writes(), []);
});

test('21: admin writes the viewers group before the admins group, and only what is missing', async () => {
  assert.equal((await call('PUT', at('bob@example.com'), 'admin')).status, 204);
  assert.deepEqual(written(), ['groups/admins']);
  assert.equal((await call('PUT', at('bob@example.com'), 'admin')).status, 204);
  assert.equal(writes().length, 1);

  // an admin who is missing in the viewers group is a member too
  groups.viewers.include = [rule('zoe@example.com')];
  groups.admins.include.push(rule('erin@example.com'));
  assert.equal((await call('PUT', at('erin@example.com'), 'admin')).status, 204);
  assert.deepEqual(written(), ['groups/admins', 'groups/viewers']);
});

test('21: unadmin writes the admins group and revokes nothing; the viewers group first when the person is missing there', async () => {
  assert.equal((await call('PUT', at('carol@example.com'), 'unadmin')).status, 204);
  assert.deepEqual(written(), ['groups/admins']);
  assert.deepEqual(emails('admins'), ['zoe@example.com', 'anna@example.com']);

  groups.admins.include.push(rule('erin@example.com'));
  assert.equal((await call('PUT', at('erin@example.com'), 'unadmin')).status, 204);
  assert.deepEqual(written(), ['groups/admins', 'groups/viewers', 'groups/admins']);
  assert.ok(emails('viewers').includes('erin@example.com') && !emails('admins').includes('erin@example.com'));

  assert.equal((await call('PUT', at('bob@example.com'), 'unadmin')).status, 204);
  assert.equal(writes().length, 3);
});

test('21: admin and unadmin for an email in no group are 404 without a write', async () => {
  stored('dave@example.com', ago(DAY));
  for (const verb of ['admin', 'unadmin']) assert.equal((await call('PUT', at('dave@example.com'), verb)).status, 404);
  assert.deepEqual(writes(), []);
});

// --- group writes ---

test('22: a change that would empty a group is "check 0": nothing written, nothing revoked', async () => {
  // the admins group always keeps the actor, so only the viewers group can run empty
  groups.viewers.include = [rule('carol@example.com')];
  assert.equal(await answer(call('DELETE', at('carol@example.com'))), '502 check 0');
  assert.deepEqual(writes(), []);
});

test('22: includeWith changes the target only and keeps every other rule in its order', () => {
  const [a, b, B] = [rule('a@example.com'), rule('b@example.com'), rule('B@Example.com')];
  const nested = { group: { id: 'x' }, email: { other: 1 } };
  const include = [DOMAIN_RULE, B, a, nested];
  assert.deepEqual(includeWith({ include }, 'b@example.com', false), [DOMAIN_RULE, a, nested]);
  assert.deepEqual(includeWith({ include: [DOMAIN_RULE, a, nested] }, 'b@example.com', true), [DOMAIN_RULE, a, nested, b]);
  assert.equal(includeWith({ include }, 'b@example.com', true), include);
  assert.equal(includeWith({ include }, 'c@example.com', false), include);
  assert.deepEqual(include, [DOMAIN_RULE, B, a, nested]);
  assert.throws(() => includeWith({ include: [a, a] }, 'a@example.com', false), /^Error: check 0$/);
});

test('22: a group answer without an exclude or require list is "group-read 200"', async () => {
  const full = groups.viewers;
  for (const part of ['exclude', 'require', 'include', 'name']) {
    groups.viewers = { ...full, [part]: undefined };
    assert.equal(await answer(call('PUT', at('dave@example.com'), 'viewer')), '502 group-read 200', part);
  }
  assert.deepEqual(writes(), []);
});

// --- removing ---

test('23: DELETE revokes, writes the admins group, then the viewers group, then revokes again and notes the rejection', async () => {
  assert.equal((await call('DELETE', at('carol@example.com'))).status, 204);
  assert.deepEqual(writes().map((c) => `${c.method} ${c.path}`), ['POST organizations/revoke_user', 'PUT groups/admins', 'PUT groups/viewers', 'POST organizations/revoke_user']);
  assert.deepEqual(writes()[0].body, { email: 'carol@example.com' });
  assert.deepEqual(emails('admins'), ['zoe@example.com', 'anna@example.com']);
  assert.deepEqual(emails('viewers'), ['zoe@example.com', 'anna@example.com', 'Bob@Example.com']);
  assert.deepEqual(puts, ['rejected:carol@example.com']);
});

test('23: every Access user with that email is revoked, under the spelling Cloudflare has', async () => {
  users.push({ email: 'bob@example.com' }, { email: 'xbob@example.com' }, {});
  assert.equal((await call('DELETE', at('bob@example.com'))).status, 204);
  assert.deepEqual(writes().slice(0, 3).map((c) => c.body.email ?? c.path), ['Bob@Example.com', 'bob@example.com', 'groups/viewers']);
});

test('23: a member who never logged in is removed without a revoke', async () => {
  users = [{ email: 'xcarol@example.com' }, { email: 'carol@example.com.example.org' }, {}];
  assert.equal((await call('DELETE', at('carol@example.com'))).status, 204);
  assert.deepEqual(written(), ['groups/admins', 'groups/viewers']);
  assert.equal(calls.filter((c) => c.path.startsWith('users')).length, 2);
});

test('23: a first login during the group writes is found by a second lookup and revoked, also past 25 seconds', async () => {
  for (const status of [204, 502]) {
    Date.now = realNow;
    calls = [];
    users = [];
    for (const g of ['admins', 'viewers']) groups[g].include = ['zoe@example.com', 'carol@example.com'].map(rule);
    fail = (c) => {
      if (c.method !== 'PUT' || c.path !== 'groups/viewers') return undefined;
      users = [{ email: 'Carol@example.com' }, { email: 'xcarol@example.com' }];
      Date.now = () => realNow() + 26_000;
      return status === 502 ? broken(500) : undefined;
    };
    assert.equal(await answer(call('DELETE', at('carol@example.com'))), status === 502 ? '502 group-write 500' : '204 ');
    assert.deepEqual(writes().map((c) => c.body.email ?? c.path), ['groups/admins', 'groups/viewers', 'Carol@example.com']);
  }
});

test('23: a new spelling at the second lookup is revoked beside the known one, each once', async () => {
  fail = (c) => { if (c.method === 'PUT') users = [{ email: 'bob@example.com' }, { email: 'Bob@Example.com' }, { email: 'bob@example.com' }]; return undefined; };
  assert.equal((await call('DELETE', at('bob@example.com'))).status, 204);
  assert.deepEqual(writes().map((c) => c.body.email ?? c.path), ['Bob@Example.com', 'groups/viewers', 'Bob@Example.com', 'bob@example.com']);
});

test('23: a failed or cut-off second lookup is "users <status>" with both groups written and the known user revoked again', async () => {
  const cutOff = () => Response.json({ success: true, result: Array.from({ length: 1000 }, (_, i) => ({ email: `u${i}@example.com` })) });
  for (const [expected, failure] of [['502 users 403', () => broken(403)], ['502 users 200', cutOff]] as const) {
    for (const g of ['admins', 'viewers']) groups[g].include = ['zoe@example.com', 'carol@example.com'].map(rule);
    calls = [];
    let lookups = 0;
    fail = (c) => (c.path.startsWith('users') && ++lookups === 2 ? failure() : undefined);
    assert.equal(await answer(call('DELETE', at('carol@example.com'))), expected);
    assert.deepEqual(written(), ['organizations/revoke_user', 'groups/admins', 'groups/viewers', 'organizations/revoke_user']);
    assert.deepEqual([emails('admins'), emails('viewers')], [['zoe@example.com'], ['zoe@example.com']]);
  }
});

test('23: a failed or cut-off lookup and a failed revoke change nothing', async () => {
  fail = (c) => (c.path.startsWith('users') ? broken(403) : undefined);
  assert.equal(await answer(call('DELETE', at('carol@example.com'))), '502 users 403');
  fail = () => undefined;
  const few = users;
  users = Array.from({ length: 1000 }, (_, i) => ({ email: `u${i}@example.com` }));
  assert.equal(await answer(call('DELETE', at('carol@example.com'))), '502 users 200');
  assert.deepEqual(writes(), []);
  users = few;
  fail = (c) => (c.path.endsWith('revoke_user') ? broken(403) : undefined);
  assert.equal(await answer(call('DELETE', at('carol@example.com'))), '502 revoke 403');
  assert.deepEqual(written(), ['organizations/revoke_user']);
});

test('23: a member is removed while the login log and the pending store fail, the rejection key included', async () => {
  const down = async () => { throw new Error('carol@example.com'); };
  env.PENDING = { get: down, list: down, put: down };
  fail = (c) => (c.path.startsWith('logs/') ? broken(403) : undefined);
  assert.equal((await call('DELETE', at('carol@example.com'))).status, 204);
  assert.ok(!emails('admins').includes('carol@example.com') && !emails('viewers').includes('carol@example.com'));
  assert.ok(!calls.some((c) => c.path.startsWith('logs/')));
});

test('23: a revoke answered with result: false is a failure and nothing is written', async () => {
  fail = (c) => (c.path.endsWith('revoke_user') ? Response.json({ success: true, result: false }) : undefined);
  assert.equal(await answer(call('DELETE', at('carol@example.com'))), '502 revoke 200');
  assert.deepEqual(written(), ['organizations/revoke_user']);
});

test('23: a failed second revoke is "revoke <status>" although both groups are written', async () => {
  const failures: [string, () => Response][] = [
    ['502 revoke 403', () => broken(403)],
    ['502 revoke 200', () => Response.json({ success: true, result: false })],
    ['502 revoke 0', () => { throw new DOMException('carol@example.com', 'TimeoutError'); }],
  ];
  for (const [expected, failure] of failures) {
    for (const g of ['admins', 'viewers']) groups[g].include = ['zoe@example.com', 'carol@example.com'].map(rule);
    calls = [];
    puts = [];
    let revokes = 0;
    fail = (c) => (c.path.endsWith('revoke_user') && ++revokes === 2 ? failure() : undefined);
    assert.equal(await answer(call('DELETE', at('carol@example.com'))), expected);
    assert.deepEqual(written(), ['organizations/revoke_user', 'groups/admins', 'groups/viewers', 'organizations/revoke_user']);
    assert.deepEqual([emails('admins'), emails('viewers')], [['zoe@example.com'], ['zoe@example.com']]);
    assert.deepEqual(puts, ['rejected:carol@example.com']);
  }
});

test('23: after a failed group write the second revoke is sent, also past 25 seconds, and the write stays the answer', async () => {
  let revokes = 0;
  fail = (c) => {
    if (c.path.endsWith('revoke_user') && ++revokes === 2) return broken(403);
    if (c.method !== 'PUT') return undefined;
    Date.now = () => realNow() + 26_000;
    return broken(500);
  };
  assert.equal(await answer(call('DELETE', at('carol@example.com'))), '502 group-write 500');
  assert.deepEqual(written(), ['organizations/revoke_user', 'groups/admins', 'organizations/revoke_user']);
  assert.deepEqual(puts, ['rejected:carol@example.com']);
});

test('23: the second revoke is for every Access user too, and is sent when a group write timed out but was applied', async () => {
  users.push({ email: 'bob@example.com' });
  fail = (c) => {
    if (c.path !== 'groups/viewers' || c.method !== 'PUT') return undefined;
    Object.assign(groups.viewers, c.body);
    throw new DOMException('bob@example.com', 'TimeoutError');
  };
  assert.equal(await answer(call('DELETE', at('bob@example.com'))), '502 group-write 0');
  assert.deepEqual(writes().map((c) => c.body.email ?? c.path), ['Bob@Example.com', 'bob@example.com', 'groups/viewers', 'Bob@Example.com', 'bob@example.com']);
  assert.deepEqual(puts, ['rejected:bob@example.com']);
  assert.equal((await call('DELETE', at('bob@example.com'))).status, 404);
});

test('22: a group is read again right before its write: a change made meanwhile is kept', async () => {
  fail = (c) => {
    // the first lookup of the Access users, not the one after the writes
    if (c.path.startsWith('users') && written().length === 0) for (const g of ['admins', 'viewers']) groups[g].include.push(rule('frank@example.com'));
    return undefined;
  };
  assert.equal((await call('DELETE', at('carol@example.com'))).status, 204);
  assert.deepEqual(emails('admins'), ['zoe@example.com', 'anna@example.com', 'frank@example.com']);
  assert.deepEqual(emails('viewers'), ['zoe@example.com', 'anna@example.com', 'Bob@Example.com', 'frank@example.com']);

  let reads = 0;
  fail = (c) => {
    // the actor check, both groups, the viewers group before its write, the admins group before its write
    if (c.path === 'groups/admins' && c.method === 'GET' && ++reads === 3) groups.admins.include.push(rule('erin@example.com'));
    return undefined;
  };
  assert.equal((await call('PUT', at('bob@example.com'), 'admin')).status, 204);
  assert.deepEqual(emails('admins'), ['zoe@example.com', 'anna@example.com', 'frank@example.com', 'erin@example.com', 'bob@example.com']);
});

test('DELETE of an unknown email is 404', async () => {
  assert.equal((await call('DELETE', at('nobody@example.com'))).status, 404);
  assert.deepEqual(writes(), []);
  assert.deepEqual(puts, []);
});

// --- failures and time ---

test('24: a revoke or a group write that answers 200 with success: false is a failure', async () => {
  fail = (c) => (c.path.endsWith('revoke_user') ? broken(200) : undefined);
  assert.equal(await answer(call('DELETE', at('carol@example.com'))), '502 revoke 200');
  fail = (c) => (c.method === 'PUT' ? broken(200) : undefined);
  assert.equal(await answer(call('PUT', at('dave@example.com'), 'viewer')), '502 group-write 200');
});

test('24: a failing second group write is "group-write 500"; repeating the removal finishes it', async () => {
  fail = (c) => (c.method === 'PUT' && c.path === 'groups/viewers' ? new Response('bob@example.com', { status: 500 }) : undefined);
  assert.equal(await answer(call('DELETE', at('carol@example.com'))), '502 group-write 500');
  assert.ok(!emails('admins').includes('carol@example.com') && emails('viewers').includes('carol@example.com'));
  fail = () => undefined;
  assert.equal((await call('DELETE', at('carol@example.com'))).status, 204);
  assert.ok(!emails('viewers').includes('carol@example.com'));
});

test('24: 26 seconds after the request began no further call is made: "<step> 0"; only the second revoke of a removal still is', async () => {
  // the clock jumps while `slow` is answered
  const jump = (slow: (c: Call) => boolean) => {
    Date.now = realNow;
    calls = [];
    fail = (c) => { if (slow(c)) Date.now = () => realNow() + 26_000; return undefined; };
  };
  jump((c) => c.path === 'groups/admins');
  assert.equal(await answer(call('PUT', at('dave@example.com'), 'viewer')), '502 group-read 0');
  assert.equal(calls.length, 1);

  jump((c) => c.path.startsWith('users'));
  assert.equal(await answer(call('DELETE', at('carol@example.com'))), '502 revoke 0');
  assert.deepEqual(writes(), []);

  jump((c) => c.method === 'PUT' && c.path === 'groups/viewers');
  assert.equal((await call('DELETE', at('carol@example.com'))).status, 204);
  assert.deepEqual(written(), ['organizations/revoke_user', 'groups/admins', 'groups/viewers', 'organizations/revoke_user']);
});

test('24: just before 25 seconds a call is still made; the time counts from the start of the request', async () => {
  fail = (c) => { if (c.path === 'groups/admins') Date.now = () => realNow() + 24_500; return undefined; };
  assert.equal((await call('PUT', at('dave@example.com'), 'viewer')).status, 204);
  Date.now = realNow;
  fail = (c) => { if (c.path === 'groups/admins') Date.now = () => realNow() + 25_100; return undefined; };
  assert.equal(await answer(call('PUT', at('erin@example.com'), 'viewer')), '502 group-read 0');

  // slow before the actor check: while the body is read
  Date.now = realNow;
  calls = [];
  fail = () => undefined;
  const slow = new ReadableStream({ pull: (c) => { Date.now = () => realNow() + 26_000; c.enqueue(new TextEncoder().encode('viewer')); c.close(); } }, { highWaterMark: 0 });
  assert.equal(await answer(call('PUT', at('erin@example.com'), slow)), '502 group-read 0');
  assert.deepEqual(calls, []);
});

test('24: waitUntil gets the change itself: it ends only when the last write has ended', async () => {
  let release = (): void => {};
  let ended = false;
  const reached = new Promise<void>((writing) => {
    fail = (c) => (c.method === 'PUT' ? new Promise((go) => { release = () => go(undefined); writing(); }) : undefined);
  });
  const change = call('PUT', at('dave@example.com'), 'viewer');
  await reached;
  assert.equal(background.length, 1);
  void background[0].then(() => { ended = true; });
  await new Promise((r) => setImmediate(r));
  assert.equal(ended, false);
  release();
  await background[0];
  assert.ok(emails('viewers').includes('dave@example.com'));
  assert.equal((await change).status, 204);
});

test('24, 26: a KV call that never answers is given up after 3 seconds; the members are listed, a removal ends', { timeout: 10_000 }, async (t) => {
  const real = globalThis.setTimeout;
  const waits = new Set<unknown>();
  t.mock.method(globalThis, 'setTimeout', ((fn: () => void, ms: number) => { waits.add(ms); return real(fn, ms / 100); }) as typeof setTimeout);
  const never = () => new Promise<never>(() => {});
  const { PENDING: full, NAMES } = env;
  const members = ['anna@example.com', 'carol@example.com', 'zoe@example.com', 'bob@example.com'];
  log = [denied('dave@example.com', ago(HOUR))];
  for (const [part, state] of [['list', 'pending 0'], ['get', 'pending 0'], ['put', 'ok']] as const) {
    pending.clear();
    env.PENDING = { ...full!, [part]: never };
    const list = await listing();
    assert.equal(list.pending, state, part);
    assert.deepEqual(list.people.map((p) => p.email), state === 'ok' ? [...members, 'dave@example.com'] : members, part);
    assert.equal(await answer(call('DELETE', at('dave@example.com'))), '502 pending 0', part);
  }
  await assert.rejects(worker.scheduled({}, env));
  assert.equal((await call('DELETE', at('carol@example.com'))).status, 204);

  env.PENDING = full;
  env.NAMES = { ...NAMES, get: never };
  assert.deepEqual((await listing()).people.map((p) => p.name), ['Anna Cloud', null, 'Bob Cloud', null]);
  assert.deepEqual([...waits], [3000]);
});

test('24: a change is handed to waitUntil, a list is not; a change without a context works', async () => {
  await listing();
  assert.equal(background.length, 0);
  await call('PUT', at('dave@example.com'), 'viewer');
  await call('DELETE', at('dave@example.com'));
  assert.equal(background.length, 2);
  await Promise.all(background);
  const headers = { 'Cf-Access-Jwt-Assertion': token, 'X-Systa-Actor-Jwt': await actorJwt(ACTOR) };
  assert.equal((await worker.fetch(new Request(`https://names.example${at('dave@example.com')}`, { method: 'PUT', body: 'viewer', headers }), env)).status, 204);
});

test('28: a 502 body is the step and the status and nothing else', async () => {
  const failures: [number, () => Response][] = [
    [400, () => broken(400)],
    [200, () => broken(200)],
    [500, () => new Response('bob@example.com', { status: 500 })],
    [200, () => Response.json({ success: true, result: null })],
    [200, () => Response.json(null)],
    [0, () => { throw new Error('bob@example.com'); }],
    [0, () => { throw new DOMException('bob@example.com', 'TimeoutError'); }],
    [0, () => new Response(new ReadableStream({ start: (c) => c.error(new DOMException('bob@example.com', 'TimeoutError')) }))], // after the headers
  ];
  for (const [status, failure] of failures) {
    for (const [method, path, part, step] of [
      ['GET', '/people', 'groups/viewers', 'group-read'], ['GET', '/people', 'groups/admins', 'group-read'],
      ['PUT', at('dave@example.com'), 'groups/viewers', 'group-read'], ['DELETE', at('bob@example.com'), 'groups/viewers', 'group-read'],
      ['DELETE', at('bob@example.com'), 'users', 'users'], ['DELETE', at('nobody@example.com'), 'logs/', 'logs'],
    ]) {
      fail = (c) => (c.path.startsWith(part) ? failure() : undefined);
      assert.equal(await answer(call(method, path, method === 'PUT' ? 'viewer' : undefined)), `502 ${step} ${status}`, `${method} ${part}`);
    }
  }
  assert.deepEqual(writes(), []);
});

// --- requests ---

test('a bad email or body is 400 and calls nothing', async () => {
  for (const path of ['/people/Dave%40example.com', '/people/dave', '/people/a%2Fb%40example.com', '/people/%E0%A4%A', '/people/%22dave%40example.com%22',
    '/people/dave%40example.com.', '/people/a%E2%80%AEb%40example.com', '/people/d%C3%A4ve%40example.com', '/people/rejected%3Adave%40example.com', `/people/${'a'.repeat(250)}%40example.com`]) {
    assert.equal((await call('PUT', path, 'viewer')).status, 400, path);
    assert.equal((await call('DELETE', path)).status, 400, path);
  }
  for (const body of [undefined, '', 'owner', 'Admin', 'viewer\n', 'viewer'.repeat(10)]) {
    assert.equal((await call('PUT', at('dave@example.com'), body)).status, 400, body);
  }
  assert.deepEqual(calls, []);
});

test('a body without a length is read no further than 16 bytes', async () => {
  let sent = 0;
  const endless = new ReadableStream({ pull: (c) => { sent++; c.enqueue(new TextEncoder().encode('viewer')); } }, { highWaterMark: 0 });
  assert.equal((await call('PUT', at('dave@example.com'), endless)).status, 400);
  assert.ok(sent <= 4, String(sent));
  const chunks = ['vie', 'wer'];
  const split = new ReadableStream({ pull: (c) => { const s = chunks.shift(); if (s) c.enqueue(new TextEncoder().encode(s)); else c.close(); } });
  assert.equal((await call('PUT', at('dave@example.com'), split)).status, 204);
});

test('other methods are 405, other paths 404', async () => {
  for (const [method, path, allow] of [['POST', '/people', 'GET'], ['DELETE', '/people', 'GET'], ['GET', at('bob@example.com'), 'PUT, DELETE'], ['POST', at('bob@example.com'), 'PUT, DELETE']]) {
    const res = await call(method, path);
    assert.equal(res.status, 405, `${method} ${path}`);
    assert.equal(res.headers.get('allow'), allow);
  }
  for (const path of ['/people/', '/people/a/b', '/peoples']) assert.equal((await call('GET', path)).status, 404, path);
  assert.deepEqual(calls, []);
});

test('20, 27: 503 while a setting is missing, a placeholder or malformed; /names still works', async () => {
  const settings = ['PENDING', 'CF_API_TOKEN', 'FIXED_ADMINS', 'ACCOUNT_ID', 'VIEWERS_GROUP', 'ADMINS_GROUP', 'APP_DOMAIN', 'ACTOR_AUDS'];
  const bad = settings.flatMap((k): [string, unknown][] => [[k, undefined], ...(k === 'PENDING' ? [] : [[k, ''], [k, `SYSTA_${k}`]] as [string, unknown][])]);
  const malformed = [' , ', 'anna@example.com;carol@example.com', '"anna@example.com"', '<anna@example.com>', 'anna@example.com.', 'anna@example.com\u200b', 'carol@example.com, "anna@example.com"'];
  const full = env;
  for (const [k, v] of [...bad, ['ACTOR_AUDS', ' , '], ...malformed.map((v): [string, unknown] => ['FIXED_ADMINS', v])]) {
    env = { ...full, [k as string]: v };
    assert.equal((await call('GET', '/people')).status, 503, `${k}=${v}`);
    for (const [method, body] of CHANGES) assert.equal((await call(method, at('anna@example.com'), body)).status, 503, `${k}=${v}`);
    await worker.scheduled({}, env);
    assert.equal((await call('GET', '/names/anna%40example.com')).status, 200);
  }
  assert.deepEqual(calls, []);
});

test("without the Pi's service token everything is 403 first, also with an admin's JWT in its place", async () => {
  env.CF_API_TOKEN = '';
  for (const service of [null, 'not.a.jwt', await actorJwt(ACTOR), await actorJwt(ACTOR, { aud: ['aud'] })]) {
    for (const [method, path] of [['GET', '/people'], ['PUT', at('Bad')], ['DELETE', at('anna@example.com')], ['POST', '/people']]) {
      assert.equal((await call(method, path, method === 'PUT' ? 'viewer' : undefined, { service })).status, 403, `${method} ${path}`);
    }
  }
  assert.deepEqual(calls, []);
});

// --- denied logins ---

test('25: a denied login is stored once, with an expiry 7 days after it', async () => {
  const t = ago(HOUR);
  log = [denied('Dave@Example.com', t)];
  await listing();
  assert.deepEqual([...pending], [['dave@example.com', { value: '', expiration: expiry(t), metadata: { email: 'Dave@Example.com', lastTry: t, via: ['Google'] } }]]);
  await listing();
  assert.deepEqual(puts, ['dave@example.com']);

  const later = ago(60_000);
  log = [denied('dave@example.com', later, { connection: 'onetimepin', app_domain: `${HOST}/admin` })];
  assert.deepEqual((await listed('dave@example.com'))?.via, ['email code', 'Google']);
  assert.deepEqual(puts, ['dave@example.com', 'dave@example.com']);
  assert.equal(pending.get('dave@example.com')?.expiration, expiry(later));
});

test('25: a stored denied login of 3 days ago is listed although the log is empty', async () => {
  const t = ago(3 * DAY);
  stored('dave@example.com', t);
  assert.equal((await listed('dave@example.com'))?.lastTry, t);
  assert.deepEqual(puts, []);
});

test('25: a rejected person is hidden, without the login log too, until a newer denied login', async () => {
  stored('dave@example.com', ago(3 * DAY));
  fail = (c) => (c.path.startsWith('logs/') ? broken(403) : undefined);
  assert.equal((await call('DELETE', at('dave@example.com'))).status, 204);
  fail = () => undefined;
  assert.deepEqual(writes(), []);
  assert.deepEqual(puts, ['rejected:dave@example.com']);
  assert.ok(pending.get('rejected:dave@example.com')!.expiration >= pending.get('dave@example.com')!.expiration);
  assert.equal(await listed('dave@example.com'), undefined);
  assert.equal((await call('DELETE', at('dave@example.com'))).status, 404);

  const past = ago(2 * DAY);
  pending.set('rejected:dave@example.com', { value: past, expiration: expiry(past), metadata: { at: past } });
  log = [denied('dave@example.com', ago(HOUR))];
  assert.equal((await listed('dave@example.com'))?.role, 'pending');
});

test('25: a rejected person stays hidden while the list of the store is stale, and afterwards', async () => {
  log = [denied('dave@example.com', ago(HOUR))];
  const list = env.PENDING!.list;
  env.PENDING!.list = async () => ({ keys: [], list_complete: true });
  assert.equal((await listed('dave@example.com'))?.role, 'pending');
  assert.equal((await call('DELETE', at('dave@example.com'))).status, 204);
  assert.equal(await listed('dave@example.com'), undefined);
  env.PENDING!.list = list;
  assert.equal(await listed('dave@example.com'), undefined);
});

test('25: rejecting a pending person while the store fails is "pending 0"', async () => {
  stored('dave@example.com', ago(DAY));
  const full = env.PENDING!;
  for (const part of ['get', 'list', 'put'] as const) {
    env.PENDING = { ...full, [part]: async () => { throw new Error('dave@example.com'); } };
    assert.equal(await answer(call('DELETE', at('dave@example.com'))), '502 pending 0', part);
  }
  assert.deepEqual(puts, []);
});

test('25: at most 100 pending people are listed and at most 100 stored per run, the newest', async () => {
  log = Array.from({ length: 105 }, (_, i) => denied(`p${i}@example.com`, ago((i + 1) * 60_000))).reverse();
  const people = (await listing()).people.filter((p) => p.role === 'pending');
  assert.equal(people.length, 100);
  assert.equal(people[0].email, 'p0@example.com');
  assert.equal(people[99].email, 'p99@example.com');
  assert.equal(puts.length, 100);
  assert.ok(!puts.includes('p100@example.com'));
  await worker.scheduled({}, env); // the next run stores the rest
  assert.equal(puts.length, 105);
});

test('25: a member is never pending, and not after being removed either; nor is a fixed admin in no group', async () => {
  log = [denied('bob@example.com', ago(HOUR), { app_domain: `${HOST}/admin` }), denied('gone@example.com', ago(HOUR))];
  assert.equal((await listed('bob@example.com'))?.role, 'viewer');
  assert.equal((await call('DELETE', at('bob@example.com'))).status, 204);
  assert.equal(await listed('bob@example.com'), undefined);
  assert.equal(await listed('gone@example.com'), undefined);
});

test('25: allowed logins, other hosts and addresses outside the email rule are not stored', async () => {
  const t = ago(HOUR);
  log = [
    denied('a@example.com', t, { allowed: true }),
    denied('b@example.com', t, { app_domain: 'other.example.com' }),
    denied('c@example.com', t, { app_domain: `${HOST}.other.example` }),
    denied('d@example.com', 'no time'),
    denied('', t),
    denied('d\u00e4ve@example.com', t),
    denied('"dave"@example.com', t),
    denied('rejected:dave@example.com', t),
  ];
  assert.ok((await listing()).people.every((p) => p.role !== 'pending'));
  assert.deepEqual(puts, []);
});

test('25: a failed write does not hide the pending people; scheduled reports it without a name', async () => {
  log = [denied('dave@example.com', ago(HOUR))];
  await worker.scheduled({}, env);
  assert.deepEqual(puts, ['dave@example.com']);
  assert.deepEqual(calls.map((c) => c.path.split('?')[0]), ['logs/access_requests']);

  log = [denied('erin@example.com', ago(HOUR))];
  env.PENDING!.put = async () => { throw new Error('erin@example.com'); };
  const { pending: state, people } = await listing();
  assert.equal(state, 'ok');
  assert.ok(people.some((p) => p.email === 'erin@example.com'));
  const fixedText = (e: Error) => e.message === 'Collecting the denied logins failed.' && e.cause === undefined;
  await assert.rejects(worker.scheduled({}, env), fixedText);
  env.PENDING!.list = async () => { throw new Error('dave@example.com'); };
  await assert.rejects(worker.scheduled({}, env), fixedText);
});

// --- the config, as text: CI has no installed packages ---

test("29: the config switches request logging off and has the app's own AUDs", () => {
  const config = readFileSync(new URL('../cloudflare.config.ts', import.meta.url), 'utf8');
  assert.match(config, /^ {4}observability: \{ enabled: false, logs: \{ enabled: false, invocationLogs: false \}, traces: \{ enabled: false \} \},$/m);
  const app = readFileSync(new URL('../../../web/src/main/resources/application.properties', import.meta.url), 'utf8');
  const auds = (s: string): string[] => s.match(/\b[0-9a-f]{64}\b/g) ?? [];
  assert.equal(auds(app).length, 5);
  assert.deepEqual(auds(config.slice(config.indexOf('ACTOR_AUDS'))), auds(app));
});

test("no workers.dev address and no preview URLs beside the Worker's own domain", () => {
  const config = readFileSync(new URL('../cloudflare.config.ts', import.meta.url), 'utf8');
  assert.match(config, /^\s*workersDev: false,/m);
  assert.match(config, /^\s*previewUrls: false,/m);
});
