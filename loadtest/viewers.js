// SPDX-License-Identifier: GPL-3.0-or-later
// How many people can watch the heating page at once: real headless browsers open the page from the home LAN
// (view only) and keep it open, in steps of 1, 5, 10, 20 and 40 viewers arriving over 30 s (ARRIVE_SECONDS). Run it with loadtest/run.sh, which also
// samples the Pi and stops k6 before the Pi runs out of memory.
//
//   BASE_URL=http://192.168.0.108:8095 k6 run loadtest/viewers.js
import { browser } from 'k6/browser';
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { Trend } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://192.168.0.108:8095';
const STEP_SECONDS = Number(__ENV.STEP_SECONDS || 120);
const STEPS = (__ENV.STEPS || '1,5,10,20,40').split(',').map(Number);
// viewers of a step arrive spread over this many seconds (0: all in the same second, the worst case)
const ARRIVE_SECONDS = Number(__ENV.ARRIVE_SECONDS ?? 30);

// time from opening the page until the values (or the status card before the first reading) are shown
const pageReady = new Trend('page_ready', true);

export const options = {
  scenarios: Object.fromEntries(STEPS.map((vus, i) => [`viewers_${String(vus).padStart(2, '0')}`, {
    executor: 'constant-vus',
    vus,
    duration: `${STEP_SECONDS}s`,
    startTime: `${i * STEP_SECONDS}s`,
    gracefulStop: '15s',
    options: { browser: { type: 'chromium' } },
  }])),
  thresholds: {
    // a page that needs more than 15 s is broken for a person (marks the run failed; run.sh's watchdog guards the Pi)
    page_ready: ['p(95)<15000'],
    checks: ['rate>0.99'],
    // listed per step only so the summary shows each step's page times
    ...Object.fromEntries(STEPS.map((vus) => [`page_ready{scenario:viewers_${String(vus).padStart(2, '0')}}`, ['p(95)<60000']])),
  },
};

export default async function () {
  // one page per viewer and step: a viewer whose page closed near the end of the step doesn't open another
  const stepLeft = exec.scenario.startTime + STEP_SECONDS * 1000 - Date.now();
  if (stepLeft < 20000) {
    sleep(Math.max(1, stepLeft / 1000)); // never a busy loop once the step is over
    return;
  }
  if (exec.vu.iterationInScenario === 0) {
    sleep(Math.random() * ARRIVE_SECONDS);
  }
  const context = await browser.newContext(); // a fresh session per viewer, like a separate phone
  const page = await context.newPage();
  try {
    const start = Date.now();
    await page.goto(BASE_URL, { waitUntil: 'load', timeout: 60000 });
    await page.locator('.bar').waitFor({ state: 'visible', timeout: 60000 });
    pageReady.add(Date.now() - start);
    check(page, { 'heating page shown': () => true });
    // keep the page open like someone watching it, for the rest of this step: push updates and heartbeats flow
    await page.waitForTimeout(Math.max(5000, exec.scenario.startTime + STEP_SECONDS * 1000 - Date.now() - 3000));
  } catch (e) {
    check(null, { 'heating page shown': () => false });
    console.error(`viewer failed: ${e}`);
  } finally {
    await page.close();
    await context.close();
  }
}
