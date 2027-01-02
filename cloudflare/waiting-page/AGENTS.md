<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-12 | Updated: 2026-12-12 -->

# waiting-page

## Purpose
Cloudflare Worker `systa-waiting-page` on the route `wds3331.munich-tech.de/*`, in front of the tunnel. It passes every request to the origin unchanged; only a page load (GET with `Sec-Fetch-Mode: navigate`, or without that header an `Accept` with `text/html`) that the origin answers with 502, 503, 504, 520-527 or 530, or cannot reach, gets a 503 with `Retry-After: 10` and a small "Back in a minute" page that reloads itself every 10 s. Access runs before it, so only people who passed Access (or a bypass path) see the page.

## Key Files
| File | Description |
|------|-------------|
| `README.md` | What it answers, the order with Access, the plan limits (Custom Errors are not on Free), files, test, the owner's deploy steps with revert |
| `src/index.ts` | The Worker; exports `PAGE` (the HTML) and `isNavigation` |
| `cloudflare.config.ts` | `cf` config: Worker name, the route (`triggers.fetch` with `pattern` and `zone`, not a custom domain: the hostname keeps the tunnel as origin), `workersDev: false`, `previewUrls: false`, no bindings, no secrets |
| `test/waiting.test.ts` | `node --test` suite with a stub origin: pass-through when the origin is fine (also 403 and redirects), the page for each "down" status and a thrown fetch, Vaadin's UIDL, heartbeat, push, static files and WebSocket upgrades untouched, the page's own rules (lang, title, refresh, no external URL, no script) |
| `vite.config.ts`, `tsconfig.json`, `.gitignore` | As in `../names-worker/` |
| `package.json`, `package-lock.json` | Dev dependencies only, as in `../names-worker/` |

## For AI Agents
### Working In This Directory
- Do not deploy, add or remove the route, or change the Worker in the dashboard. Owner steps and the revert are in `README.md`.
- Never change a request that is not a page load: Vaadin's client handles a lost server itself, and a page instead of its JSON would break it. A WebSocket upgrade must reach the origin as the same request.
- The page stays plain HTML and CSS inside the Worker: no script, nothing from other hosts, English, readable on a phone. It carries the SPDX line.
- Nothing may log requests, headers or tokens.

### Testing Requirements
`mise x node@26 -- node --test` in this directory. Runs in CI (job `waiting-page`).

### Common Patterns
- Erasable TypeScript only, no runtime dependencies; tests replace `globalThis.fetch` with a stub origin.

## Dependencies
### Internal
- `../../deploy/pi/systa-health.sh` and `systa-deploy` restart the app; this page covers those minutes.

### External
- Cloudflare Workers routes (this account: Workers Paid, no daily limit; Free would be 100,000 requests a day per account), Access, Tunnel; dev only: `cf` CLI, Vite, Node 26.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
