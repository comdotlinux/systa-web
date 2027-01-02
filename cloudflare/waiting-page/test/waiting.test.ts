// SPDX-License-Identifier: GPL-3.0-or-later
import { test, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import worker, { PAGE, isNavigation } from '../src/index.ts';

const ORIGIN = 'https://heating.example';
const NAVIGATE = { accept: 'text/html,application/xhtml+xml', 'sec-fetch-mode': 'navigate' };

// Stand-in for the origin behind the route: answers with `origin`, and records what reached it.
let origin: () => Response;
let reached: Request[];
beforeEach(() => {
  reached = [];
  origin = () => new Response('the app', { status: 200 });
  globalThis.fetch = (async (input: Request) => {
    reached.push(input);
    return origin();
  }) as typeof fetch;
});

const call = (path: string, init: RequestInit = {}) => worker.fetch(new Request(`${ORIGIN}${path}`, init));

test('origin ok: a page load gets the origin answer unchanged', async () => {
  const res = await call('/', { headers: NAVIGATE });
  assert.equal(res.status, 200);
  assert.equal(await res.text(), 'the app');
  assert.equal(reached.length, 1);
});

test('origin 403 and redirects pass through on a page load', async () => {
  origin = () => new Response('forbidden', { status: 403 });
  assert.equal((await call('/', { headers: NAVIGATE })).status, 403);
  origin = () => new Response(null, { status: 302, headers: { location: '/anmelden' } });
  const res = await call('/', { headers: NAVIGATE });
  assert.equal(res.status, 302);
  assert.equal(res.headers.get('location'), '/anmelden');
});

for (const status of [502, 503, 504, 520, 521, 522, 523, 524, 530]) {
  test(`origin ${status} on a page load: the waiting page with 503 and Retry-After`, async () => {
    origin = () => new Response('Cloudflare error page', { status });
    const res = await call('/', { headers: NAVIGATE });
    assert.equal(res.status, 503);
    assert.equal(res.headers.get('retry-after'), '10');
    assert.equal(res.headers.get('content-type'), 'text/html; charset=utf-8');
    assert.equal(res.headers.get('cache-control'), 'no-store');
    assert.equal(await res.text(), PAGE);
  });
}

test('origin unreachable (fetch throws) on a page load: the waiting page', async () => {
  globalThis.fetch = (async () => {
    throw new Error('network');
  }) as typeof fetch;
  assert.equal((await call('/', { headers: NAVIGATE })).status, 503);
});

test('an old browser without Sec-Fetch-Mode that asks for HTML gets the page too', async () => {
  origin = () => new Response('', { status: 502 });
  assert.equal((await call('/', { headers: { accept: 'text/html' } })).status, 503);
});

test("Vaadin's requests pass through unchanged, also when the origin is down", async () => {
  origin = () => new Response('bad gateway', { status: 502 });
  const requests: [string, RequestInit][] = [
    ['/?v-r=uidl&v-uiId=0', { method: 'POST', body: '{}', headers: { 'content-type': 'application/json', 'sec-fetch-mode': 'cors' } }],
    ['/?v-r=heartbeat&v-uiId=0', { method: 'POST', headers: { 'sec-fetch-mode': 'cors' } }],
    ['/VAADIN/push?v-r=push&v-uiId=0', { headers: { accept: '*/*', 'sec-fetch-mode': 'cors' } }],
    ['/VAADIN/build/index.js', { headers: { accept: '*/*', 'sec-fetch-mode': 'no-cors' } }],
    ['/', { method: 'POST', headers: NAVIGATE }],
  ];
  for (const [path, init] of requests) {
    const res = await call(path, init);
    assert.equal(res.status, 502, path);
    assert.equal(await res.text(), 'bad gateway', path);
  }
  assert.equal(reached.length, requests.length);
});

test('a WebSocket upgrade goes to the origin as it came, even with navigation headers', async () => {
  const upgrade = new Response('switching', { status: 200 });
  origin = () => upgrade;
  const req = new Request(`${ORIGIN}/VAADIN/push?v-r=push`, { headers: { ...NAVIGATE, upgrade: 'websocket' } });
  assert.equal(await worker.fetch(req), upgrade);
  assert.equal(reached[0], req);
});

test('isNavigation: only GET page loads', () => {
  const req = (init: RequestInit) => new Request(ORIGIN, init);
  assert.equal(isNavigation(req({ headers: NAVIGATE })), true);
  assert.equal(isNavigation(req({ headers: { 'sec-fetch-mode': 'cors', accept: 'text/html' } })), false);
  assert.equal(isNavigation(req({ headers: { accept: 'application/json' } })), false);
  assert.equal(isNavigation(req({ method: 'HEAD', headers: NAVIGATE })), false);
});

test('the page: English, a title, reloads every 10 s, nothing from other hosts, no script', () => {
  assert.match(PAGE, /<html lang="en">/);
  assert.match(PAGE, /<title>[^<]+<\/title>/);
  assert.match(PAGE, /<meta http-equiv="refresh" content="10" \/>/);
  assert.match(PAGE, /<meta name="viewport"/);
  assert.doesNotMatch(PAGE, /https?:\/\//);
  assert.doesNotMatch(PAGE, /<script|src=/);
});

test("no workers.dev address and no preview URLs beside the Worker's route", () => {
  const config = readFileSync(new URL('../cloudflare.config.ts', import.meta.url), 'utf8');
  assert.match(config, /^\s*workersDev: false,/m);
  assert.match(config, /^\s*previewUrls: false,/m);
});
