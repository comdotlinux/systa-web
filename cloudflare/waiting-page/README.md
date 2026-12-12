# Waiting page Worker

While the app on the Pi restarts (a deploy, a restart by `systa-health`, a crash), Cloudflare answers a page load
with its own error page (502 Bad gateway, or error 1033 when cloudflared is down). This Worker sits on the heating
page's route and shows a small page instead: "Back in a minute", the heating itself keeps running, and the page
reloads itself every 10 seconds (a meta refresh, no script) until the app answers again.

## What it does

| Request | Answer |
|---|---|
| any request that is not a page load: Vaadin's UIDL and heartbeat (POST), push, WebSocket upgrades, scripts, icons | passed to the origin and back unchanged |
| a page load (`GET` with `Sec-Fetch-Mode: navigate`, or without that header an `Accept` with `text/html`) | passed to the origin; its answer unchanged, unless it is 502, 503, 504, 520 to 527 or 530 |
| a page load the origin answers with one of those, or cannot be reached | 503 with `Retry-After: 10` and the waiting page |

The page is plain HTML and CSS inside the Worker (`PAGE` in `src/index.ts`): English, light or dark from the system
setting, the login page's colours and serif heading, nothing from other hosts. Nothing is logged.

## Order with Access

Redirect rules run first, then Access, then this Worker, then the tunnel. So the waiting page only reaches people who
passed Access or asked for a public path (`/anmelden`, `/login`, the icons). Someone without a login still sees
Access or the sign-in redirect, and the sign-in page itself is served by the app: while the app is down, a page load
of `/anmelden` gets the waiting page too.

The Worker passes the request on as it came, with the `Cf-Access-Jwt-Assertion` header Access added, so the tunnel's
Access check and the app's `CloudflareAccessFilter` see the same request as without the Worker. That Access runs
before a Worker on its route and that the Worker sees this header follows Cloudflare's docs; step 4 of the deploy
checks it.

## Plan

Custom error pages (Custom Errors) are not on the Free plan; Cloudflare's docs (2026-12) list them for Pro and up, and
error pages for origin errors for Enterprise only. Workers on a route are on the Free plan: 100,000 requests a day
for the whole account, which every request to the heating page counts against (a page load, its scripts, the
heartbeat every 30 s per open tab, each tap). Not measured: one tab open all day sends 2,880 heartbeats, so a
household stays far below the limit. Set the route's failure mode to
**fail open** (step 3), so the page keeps working without the Worker if the limit is ever reached.

## Files

| Path | What |
|---|---|
| `src/index.ts` | the Worker, TypeScript with erasable syntax only (no runtime dependencies) |
| `cloudflare.config.ts` | `cf` config: Worker `systa-waiting-page`, the route `wds3331.munich-tech.de/*` in zone `munich-tech.de`, `workersDev` off, no bindings |
| `tsconfig.json`, `vite.config.ts` | as in `../names-worker/` |
| `test/` | `node --test` suite; the origin is a stub, no network |

## Test

```sh
mise x node@26 -- node --test
```

## Deploy (the owner)

Written 2026-12-12, not deployed yet. From this directory:

1. `mise x node@26 -- npm ci`
2. `mise x node@26 -- npx cf deploy`. This uploads the Worker and adds the route `wds3331.munich-tech.de/*`. No DNS
   record, Access app or tunnel change is needed: the hostname keeps the tunnel as its origin.
3. Dashboard: Workers & Pages → `systa-waiting-page` → Settings → Domains & Routes → the route → set the request limit
   failure mode to fail open (proceed to the origin).
4. Check, phone included: the page loads and shows values, Take control works (it uses the WebSocket), the admin
   login on `/admin` works, and a fresh private window still lands on `/anmelden`. During the next deploy (the app is
   down for about a minute) the page shows "Back in a minute" and comes back by itself.

Revert: Workers & Pages → `systa-waiting-page` → Settings → Domains & Routes → remove the route. Requests go straight
to the tunnel again; the Worker may stay or be deleted.
