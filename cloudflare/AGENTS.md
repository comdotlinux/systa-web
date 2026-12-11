<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# cloudflare

## Purpose
Everything on the Cloudflare side of the heating page's auth: two Workers (Apple sign-in bridge, names store), notes and saved JSON for the own sign-in page (redirect rules, Access apps, tunnel), the owner's `manage-access.sh` for Access groups and names, and its bats tests. The Java app (`CloudflareAccessFilter`, `Names`) is the other half; its design is in `docs/auth-cloudflare.md`. Cloudflare changes (deploys, Access apps, rules, tunnel config, KV) are made by the owner with the `cf` CLI; this directory only holds code, notes and reverts.

## Key Files
| File | Description |
|------|-------------|
| `manage-access.sh` | Owner's CLI: `list`, `awaiting-approvals`, `view`, `admin`, `name`, `unname`, `unadmin`, `remove`. Edits the Access groups "Heating viewers" / "Heating admins" and the KV names, through `mise x npm:cf@1.0.0-rc.7 -- cf` and the owner's `cf` login |
| `names.md` | Design of the greeting ("Hallo Anna"): name order (KV, provider claim, email part), the Pi to Worker to KV path, owner steps 1-7 with reverts |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `apple-bridge/` | Worker that lets Access offer Sign in with Apple (see `apple-bridge/AGENTS.md`) |
| `names-worker/` | Worker that reads and writes one KV namespace of names (see `names-worker/AGENTS.md`) |
| `login-page/` | Own sign-in page setup: redirect rules, tunnel config, revert steps (see `login-page/AGENTS.md`) |
| `test/` | bats tests for `manage-access.sh` with a fake `cf` (see `test/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Never deploy, run `cf deploy`, `wrangler`, `cf zero-trust ...`, `cf kv ...`, `cf rulesets ...` or `cf tunnels ...` against the real account, and never change anything in the Cloudflare dashboard. Those steps are the owner's; write them into the notes (with the revert) instead.
- Never run `manage-access.sh` except through the bats tests: it talks to the real account with the owner's login.
- Never print, log, read or commit secrets: Apple key, `CF_CLIENT_SECRET`, `SIGNING_KEY`, `STATE_KEY`, the Pi's Access service token secret, `/etc/systa-web/names.env`, any `.dev.vars`. Client IDs and AUDs are not secret but stay out of new prose where an id is not needed.
- Keep WiFi names, people's names and emails out of these files; tests use `example.com` addresses.
- Names must refuse control and format characters (`[\p{Cc}\p{Cf}]`) and be 1-40 code points; the app (`Names.valid`), the names Worker, the Apple bridge and `manage-access.sh` share that rule. Change all four together.
- A new public path needs an Access bypass destination AND the tunnel's public path regex (see `login-page/AGENTS.md`).
- Both Workers are TypeScript with erasable syntax only, no runtime dependencies, WebCrypto only. Node 26 type stripping runs the tests; do not use Bun.

### Testing Requirements
- Workers: `mise x node@26 -- node --test` in `apple-bridge/` or `names-worker/` (no network, Apple, KV and Access certs are mocked).
- Script: `bats cloudflare/test/` from the repo root (fake `mise`, nothing reaches Cloudflare). Both Worker suites and the bats suite run in CI.

### Common Patterns
- Owner steps in notes follow: what was done (date), the check, and a **Revert** line.
- Fail closed: a placeholder or empty config value lets nobody in.
- Nothing logs names, emails, codes or tokens.

## Dependencies
### Internal
- `web/` (`CloudflareAccessFilter`, `Names`, `SignInPage`, `anmelden.html`) consumes what is set up here.
- `docs/auth-cloudflare.md`, `OWNER-TODO.md`.

### External
- Cloudflare Access, Workers, KV, Tunnel; `cf` CLI (via `mise`), Node 26, Vite with `@cloudflare/vite-plugin`, bats, jq.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
