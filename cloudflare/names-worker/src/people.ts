// SPDX-License-Identifier: GPL-3.0-or-later
// Who may use the heating page: lists and changes the members of the two Cloudflare Access groups, and remembers denied
// logins for 7 days in the KV namespace PENDING (Access keeps its login log for 24 hours only on the Free plan).
// index.ts does the HTTP part, lets in only the Pi's service token and checks who the acting admin is.
// Nothing here logs emails, names or the token, and no error text contains one.

import type { NamesKv } from './index.ts';

const EMAIL = /^[a-z0-9._%+'-]+@[a-z0-9-]+(\.[a-z0-9-]+)+$/;
const DAY = 86_400_000; // milliseconds
const KEEP = 7 * DAY; // how long a denied login stays after the last try, and a rejection after it was made
const CALL_LIMIT = 5000; // milliseconds for one call to Cloudflare
const KV_LIMIT = 3000; // milliseconds for one KV call: a list waits for up to three in a row, and the Pi 15 seconds
const REQUEST_LIMIT = 25_000; // milliseconds after which no new call starts; with one last call the group writes end before the Pi's 35 s
const USERS_PAGE = 1000; // the API's maximum
const MAX_PENDING = 100; // listed, and stored per run
const REJECTED = 'rejected:'; // key prefix; no email contains a colon
const VIA = new Map([['oidc', 'Apple'], ['google', 'Google'], ['onetimepin', 'email code']]); // Access's connection -> what the page shows

/** A person who was not let in: the metadata of the key (lower-case email) in PENDING. */
export interface Denied {
  email: string; // as typed
  lastTry: string; // ISO time
  via: string[]; // login methods, newest first
}

/** The metadata of the key rejected:<email>: hides the person until a newer try. `collect` never writes it. */
export interface Rejected {
  at: string; // ISO time, also the key's value
}

/** The part of the KV namespace PENDING this Worker uses. */
export interface PendingKv {
  get(key: string): Promise<string | null>;
  list(options: { cursor?: string }): Promise<{ keys: { name: string; metadata?: unknown }[]; list_complete: boolean; cursor?: string }>;
  put(key: string, value: string, options: { expiration: number; metadata: Denied | Rejected }): Promise<void>;
}

export interface PeopleEnv {
  PENDING: PendingKv;
  CF_API_TOKEN: string; // secret
  FIXED_ADMINS: string; // secret: comma separated emails nobody can change here
  ACCOUNT_ID: string;
  VIEWERS_GROUP: string;
  ADMINS_GROUP: string;
  APP_DOMAIN: string; // the heating page's host, as in Access's login log
  ACTOR_AUDS: string; // comma separated AUDs of the heating page's Access apps: whose JWTs prove the acting admin
}

/** The settings, and the time after which this request starts no new call to Cloudflare. */
export type Run = PeopleEnv & { until: number };
export const run = <E extends PeopleEnv>(env: E, started: number): E & Run => ({ ...env, until: started + REQUEST_LIMIT });

export interface Person {
  email: string;
  name: string | null;
  role: 'admin' | 'viewer' | 'pending';
  fixed: boolean;
  lastLogin?: string | null;
  lastTry?: string;
  via?: string[];
}

type Rule = { email?: { email?: unknown } };
type Group = { name: string; include: Rule[]; exclude: unknown[]; require: unknown[] };
type User = { email?: string; name?: string; last_successful_login?: string | null };
type Login = { user_email?: string; allowed?: boolean; app_domain?: string; connection?: string; created_at: string };

/** What PUT /people/<email> can do. `viewer` never takes admin rights away: that is `unadmin`. */
export type Verb = 'viewer' | 'admin' | 'unadmin';

type Step = 'group-read' | 'group-write' | 'users' | 'logs' | 'revoke' | 'pending' | 'check';

/** A failed step. The message, "<step> <HTTP status or 0>", is the answer's body. */
export class CloudflareFailed extends Error {
  constructor(step: Step, status: number) {
    super(`${step} ${status}`);
  }
}

/** Lower case for A to Z only: toLowerCase() also turns the Kelvin sign into k, and so one address into another. */
export const lower = (email: string): string => email.replace(/[A-Z]+/g, (c) => c.toLowerCase());

/** Lower case, at most 254 characters, no quotes, brackets or invisible characters. The same rule as `People` in web/. */
export const isEmail = (email: string): boolean => email.length <= 254 && EMAIL.test(email);

const entries = (list: string): string[] => list.split(',').map((e) => e.trim()).filter(Boolean);
const fixedAdmins = (env: PeopleEnv): string[] => entries(lower(env.FIXED_ADMINS));
export const isFixed = (env: PeopleEnv, email: string): boolean => fixedAdmins(env).includes(email);
export const actorAuds = (env: PeopleEnv): string[] => entries(env.ACTOR_AUDS);

/** False while a setting is missing or a placeholder, or FIXED_ADMINS is not a list of emails: a typo there must not unprotect anyone. */
export function peopleReady(env: Partial<PeopleEnv>): env is PeopleEnv {
  const settings = [env.CF_API_TOKEN, env.FIXED_ADMINS, env.ACCOUNT_ID, env.VIEWERS_GROUP, env.ADMINS_GROUP, env.APP_DOMAIN, env.ACTOR_AUDS];
  if (!env.PENDING || !settings.every((v) => v && !v.startsWith('SYSTA_'))) return false;
  const fixed = fixedAdmins(env as PeopleEnv);
  return fixed.length > 0 && fixed.every(isEmail) && actorAuds(env as PeopleEnv).length > 0;
}

// --- Cloudflare's API ---

async function api(env: Run, step: Step, path: string, method = 'GET', body?: unknown, valid = (_result: any): boolean => true): Promise<unknown> {
  if (Date.now() > env.until) throw new CloudflareFailed(step, 0);
  let status = 0;
  try {
    const res = await fetch(`https://api.cloudflare.com/client/v4/accounts/${env.ACCOUNT_ID}/access/${path}`, {
      method,
      headers: { authorization: `Bearer ${env.CF_API_TOKEN}`, 'content-type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: AbortSignal.timeout(CALL_LIMIT),
    });
    status = res.status;
    const answer = (await res.json()) as { success?: boolean; result?: unknown } | null;
    if (res.ok && answer?.success === true && valid(answer.result)) return answer.result;
  } catch (e) {
    // an answer that is no JSON keeps its status; no connection or a timeout is 0
    if (!(e instanceof SyntaxError)) status = 0;
  }
  throw new CloudflareFailed(step, status);
}

const apiList = async <T>(env: Run, step: Step, path: string): Promise<T[]> =>
  (await api(env, step, path, 'GET', undefined, Array.isArray)) as T[];

// Everyone who ever logged in, one page: 20 times the 50 seats.
const accessUsers = (env: Run): Promise<User[]> => apiList<User>(env, 'users', `users?per_page=${USERS_PAGE}`);

// --- groups ---

const emailIn = (rule: Rule): string | null => (typeof rule.email?.email === 'string' ? lower(rule.email.email) : null);
const has = (group: Group, email: string): boolean => group.include.some((r) => emailIn(r) === email);

// All three lists must be there: a write without `exclude` could drop a block rule.
const isGroup = (g: any): boolean => typeof g?.name === 'string' && [g.include, g.exclude, g.require].every(Array.isArray);
const readGroup = async (env: Run, id: string): Promise<Group> =>
  (await api(env, 'group-read', `groups/${id}`, 'GET', undefined, isGroup)) as Group;
const readGroups = (env: Run): Promise<[viewers: Group, admins: Group]> =>
  Promise.all([readGroup(env, env.VIEWERS_GROUP), readGroup(env, env.ADMINS_GROUP)]);

/** Read fresh every time: the Pi's own idea of who is admin may be 15 minutes old. */
export const isAdmin = async (env: Run, email: string): Promise<boolean> => has(await readGroup(env, env.ADMINS_GROUP), email);

/** The group's include with the email in or out, every other rule as it was; the same array when nothing changes. Never empty. */
export function includeWith(group: Pick<Group, 'include'>, email: string, member: boolean): Rule[] {
  const others = group.include.filter((r) => emailIn(r) !== email);
  if ((others.length < group.include.length) === member) return group.include;
  const after = member ? [...others, { email: { email } }] : others;
  if (after.length === 0) throw new CloudflareFailed('check', 0);
  return after;
}

// Cloudflare replaces the whole group and has no version check, so the group is read right before the write.
async function setMember(env: Run, id: string, email: string, member: boolean): Promise<void> {
  const group = await readGroup(env, id);
  const include = includeWith(group, email, member);
  if (include === group.include) return;
  await api(env, 'group-write', `groups/${id}`, 'PUT', { name: group.name, include, exclude: group.exclude, require: group.require });
}

// --- denied logins ---

type Store = { denied: Map<string, Denied>; rejected: Map<string, string> };

const time = (iso: string): number => Date.parse(iso);
const seconds = (ms: number): number => Math.ceil(ms / 1000);
const waiting = (d: Denied | undefined, rejected: string | null | undefined): d is Denied =>
  d !== undefined && (!rejected || time(d.lastTry) > time(rejected));

// KV has no abort: the wait ends, the work itself may still finish.
async function inTime<T>(work: Promise<T>): Promise<T> {
  let timer;
  const late = new Promise<never>((_, refuse) => {
    timer = setTimeout(() => refuse(new Error('KV is too slow')), KV_LIMIT);
  });
  try {
    return await Promise.race([work, late]);
  } finally {
    clearTimeout(timer);
  }
}

const kv = async <T>(work: Promise<T>): Promise<T> => {
  try {
    return await inTime(work);
  } catch {
    throw new CloudflareFailed('pending', 0);
  }
};

async function readStore(env: Run): Promise<Store> {
  const store: Store = { denied: new Map(), rejected: new Map() };
  let cursor: string | undefined;
  do {
    const page = await kv(env.PENDING.list({ cursor }));
    for (const { name, metadata } of page.keys) {
      if (!metadata) continue;
      if (name.startsWith(REJECTED)) store.rejected.set(name.slice(REJECTED.length), (metadata as Rejected).at);
      else store.denied.set(name, metadata as Denied);
    }
    cursor = page.list_complete ? undefined : page.cursor;
  } while (cursor);
  return store;
}

// A list may miss a fresh write for a minute, a read of the key from the same place does not.
const rejectedAt = async (env: Run, store: Store, email: string): Promise<string | null> =>
  store.rejected.get(email) ?? (await kv(env.PENDING.get(REJECTED + email)));

// The key outlives the denied login it hides, which goes 7 days after a try before now.
const reject = (env: Run, email: string): Promise<void> => {
  const at = new Date().toISOString();
  return kv(env.PENDING.put(REJECTED + email, at, { expiration: seconds(time(at) + KEEP), metadata: { at } }));
};

// Adds the denied logins of the last 24 hours to `denied`; returns the emails whose record is new or changed.
async function addRecent(env: Run, denied: Map<string, Denied>): Promise<string[]> {
  const since = `${new Date(Date.now() - DAY).toISOString().slice(0, 19)}Z`;
  // shortcut: the newest 1000 logins of all apps, page when the house has more in 3 hours
  const log = await apiList<Login>(env, 'logs', `logs/access_requests?limit=1000&per_page=1000&direction=desc&since=${since}`);

  const tries = new Map<string, Login[]>();
  for (const login of log) {
    const key = lower(login.user_email ?? '');
    const here = login.app_domain === env.APP_DOMAIN || login.app_domain?.startsWith(`${env.APP_DOMAIN}/`);
    if (login.allowed !== false || !here || !isEmail(key) || Number.isNaN(time(login.created_at))) continue;
    tries.set(key, [...(tries.get(key) ?? []), login]);
  }

  const changed: string[] = [];
  for (const [key, logins] of tries) {
    logins.sort((a, b) => time(b.created_at) - time(a.created_at));
    const [last] = logins;
    const old = denied.get(key);
    const newer = !old || time(last.created_at) > time(old.lastTry);
    const methods = logins.map((l) => VIA.get(l.connection ?? '') ?? l.connection ?? '').filter(Boolean);
    const via = [...new Set([...methods, ...(old?.via ?? [])])];
    if (!newer && via.length === old.via.length) continue;
    denied.set(key, { ...(newer ? { email: last.user_email ?? key, lastTry: last.created_at } : old), via });
    changed.push(key);
  }
  return changed;
}

const newest = (denied: Map<string, Denied>) => (a: string, b: string): number => time(denied.get(b)!.lastTry) - time(denied.get(a)!.lastTry);

/** Stores the newest denied logins of the last 24 hours. `complete` is false when a write failed: the next run tries again. */
export async function collect(env: Run): Promise<Store & { complete: boolean }> {
  const store = await readStore(env);
  const changed = (await addRecent(env, store.denied)).sort(newest(store.denied)).slice(0, MAX_PENDING);
  const writes = await Promise.allSettled(
    changed.map((key) => {
      const metadata = store.denied.get(key)!;
      return kv(env.PENDING.put(key, '', { expiration: seconds(time(metadata.lastTry) + KEEP), metadata }));
    }),
  );
  return { ...store, complete: writes.every((w) => w.status === 'fulfilled') };
}

async function pendingPeople(env: Run): Promise<Map<string, Denied>> {
  const store = await collect(env);
  const shown = [...store.denied.keys()].filter((e) => waiting(store.denied.get(e), store.rejected.get(e))).sort(newest(store.denied));
  return new Map(shown.map((e) => [e, store.denied.get(e)!]));
}

// --- the three operations ---

/** Fixed admins, other admins, viewers, pending (newest try first); members by email. Only the groups are required. */
export async function listPeople(env: Run & { NAMES: NamesKv }): Promise<{ pending: string; people: Person[] }> {
  let status = 'ok';
  const failed = (e: unknown): [] => {
    status = e instanceof CloudflareFailed ? e.message : 'pending 0';
    return [];
  };
  const [[viewers, admins], users, denied] = await Promise.all([
    readGroups(env),
    accessUsers(env).catch((): User[] => []),
    pendingPeople(env).then((d) => [...d], failed),
  ]);
  const seen = new Map(users.map((u) => [lower(u.email ?? ''), u]));
  const emails = new Set([...admins.include, ...viewers.include].map(emailIn).filter((e) => e !== null));

  const rank = (p: Person): number => (p.role === 'viewer' ? 2 : p.fixed ? 0 : 1);
  const members = [...emails]
    .map((email): Person => ({
      email,
      name: null,
      role: has(admins, email) ? 'admin' : 'viewer',
      fixed: isFixed(env, email),
      lastLogin: seen.get(email)?.last_successful_login ?? null,
    }))
    .sort((a, b) => rank(a) - rank(b) || (a.email < b.email ? -1 : 1));

  const candidates = denied.filter(([email]) => !emails.has(email) && !isFixed(env, email)).slice(0, MAX_PENDING);
  const rejections = await Promise.all(candidates.map(([email]) => kv(env.PENDING.get(REJECTED + email)))).catch(failed);
  const pending = (status === 'ok' ? candidates : [])
    .filter(([, d], i) => waiting(d, rejections[i]))
    .map(([email, d]): Person => ({ email, name: null, role: 'pending', fixed: false, lastTry: d.lastTry, via: d.via }));

  const people = await Promise.all(
    [...members, ...pending].map(async (p) => ({
      ...p,
      name: (await inTime(env.NAMES.get(p.email)).catch(() => null)) || seen.get(p.email)?.name || null,
    })),
  );
  return { pending: status, people };
}

/** `viewer` lets anyone in; `admin` and `unadmin` are for members only: false when the email is in no group. Ends no session. */
export async function setRole(env: Run, email: string, verb: Verb): Promise<boolean> {
  if (verb !== 'viewer') {
    const [viewers, admins] = await readGroups(env);
    const admin = has(admins, email);
    if (!admin && !has(viewers, email)) return false;
    if (!admin && verb === 'unadmin') return true;
  }
  await setMember(env, env.VIEWERS_GROUP, email, true);
  if (verb !== 'viewer') await setMember(env, env.ADMINS_GROUP, email, verb === 'admin');
  return true;
}

/** Ends a member's sessions and takes them out of both groups, or hides a pending person. False when the email is neither. */
export async function removePerson(env: Run, email: string): Promise<boolean> {
  const [viewers, admins] = await readGroups(env);
  if (!has(viewers, email) && !has(admins, email)) return rejectPending(env, email);

  // both changes must be allowed before anything happens
  includeWith(admins, email, false);
  includeWith(viewers, email, false);
  // Someone who never logged in is no Access user and has no session to end.
  const known = await accessEmails(env, email);
  await revoke(env, known);
  let late: PromiseSettledResult<unknown>[];
  try {
    await setMember(env, env.ADMINS_GROUP, email, false);
    await setMember(env, env.VIEWERS_GROUP, email, false);
  } finally {
    // A login between the first revoke and the writes ends here, also past the request's time limit. It may have been the
    // person's first, so the users are read again; the known ones do not wait for that. An old denied login stays hidden.
    // Also after a failed write: Cloudflare may have applied it, and then a repeated removal finds no member. The write's
    // failure stays the answer then, and a failed rejection never changes it.
    const unlimited = { ...env, until: Infinity };
    late = await Promise.allSettled([
      revoke(unlimited, known),
      accessEmails(unlimited, email).then((now) => revoke(unlimited, now.filter((e) => !known.includes(e)))),
      reject(env, email).catch(() => undefined),
    ]);
  }
  // The person is out, but a session may live on: that must not look like a success.
  const failed = late.find((step) => step.status === 'rejected');
  if (failed) throw failed.reason;
  return true;
}

// The spellings under which Access knows the person. The whole list and not the API's email filter: a filter that minds
// upper case would miss a user, and their session would go on. So would a cut-off list.
async function accessEmails(env: Run, email: string): Promise<string[]> {
  const users = await accessUsers(env);
  if (users.length >= USERS_PAGE) throw new CloudflareFailed('users', 200);
  return [...new Set(users.map((u) => u.email ?? '').filter((e) => lower(e) === email))];
}

// `result: false` would mean that nothing was revoked.
const revoke = (env: Run, emails: string[]): Promise<unknown> =>
  Promise.all(emails.map((email) => api(env, 'revoke', 'organizations/revoke_user', 'POST', { email }, (r) => r !== false)));

async function rejectPending(env: Run, email: string): Promise<boolean> {
  const store = await readStore(env);
  const rejected = await rejectedAt(env, store, email);
  // the log only when the store does not know the person as pending: a rejection must not depend on it
  if (!waiting(store.denied.get(email), rejected)) await addRecent(env, store.denied);
  if (!waiting(store.denied.get(email), rejected)) return false;
  await reject(env, email);
  return true;
}
