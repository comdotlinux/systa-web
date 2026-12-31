<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# cloudflare

## Purpose
Everything on the Cloudflare side of the heating page's auth: three Workers (Apple sign-in bridge, names store, waiting page), notes and saved JSON for the own sign-in page (redirect rules, Access apps, tunnel), the owner's `manage-access.sh` for Access groups and names, and its bats tests. The Java app (`CloudflareAccessFilter`, `Names`) is the other half; its design is in `docs/auth-cloudflare.md`. Cloudflare changes (deploys, Access apps, rules, tunnel config, KV) are made by the owner with the `cf` CLI; this directory only holds code, notes and reverts.

## Key Files
| File | Description |
|------|-------------|
| `manage-access.sh` | Owner's CLI: `list` (groups with name, first and last login, plus KV names of people in no group), `awaiting-approvals [days]` (alias `ap`, denied logins of people in no group, default 7 days), `view <email> [name]`, `admin <email> [name]` (adds to both groups), `name`, `unname`, `unadmin`, `remove` (the KV name stays). Refuses to empty a group. Edits the Access groups "Heating viewers" / "Heating admins" and the KV names through `mise x npm:cf@1.0.0-rc.7 -- cf` and the owner's `cf` login. Account and group ids are in the script; the KV namespace id can be overridden with `SYSTA_NAMES_NAMESPACE` (the tests do) |
| `names.md` | Design of the greeting ("Hallo Anna"): name order (KV, provider claim, email part), the Pi to Worker to KV path, owner steps 1-7 with reverts (1-4 done 2026-12-08; step 4 still describes the systemd unit, not the container) |
| `people.md` | Design of user management in the admin area (the Pi to names Worker `/people` to Cloudflare API path, the Worker's rules, residual risks), the owner steps with checks and reverts (as of 2026-12-31: app published and installed on the Pi, Worker deployed with placeholder secrets; API token and real secrets open), checks A and B, kill switch |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `apple-bridge/` | Worker that lets Access offer Sign in with Apple (see `apple-bridge/AGENTS.md`) |
| `names-worker/` | Worker that reads and writes the KV namespace of names, and lists and changes who may use the page (`/people`) (see `names-worker/AGENTS.md`) |
| `waiting-page/` | Worker on the heating page's route: a "back in a minute" page instead of Cloudflare's error page while the app restarts (see `waiting-page/AGENTS.md`) |
| `login-page/` | Own sign-in page setup: redirect rules, tunnel config, revert steps (see `login-page/AGENTS.md`) |
| `test/` | bats tests for `manage-access.sh` with a fake `cf` (see `test/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Never deploy, run `cf deploy`, `wrangler`, `cf zero-trust ...`, `cf kv ...`, `cf rulesets ...` or `cf tunnels ...` against the real account, and never change anything in the Cloudflare dashboard. Those steps are the owner's; write them into the notes (with the revert) instead.
- Membership changes from the app go only through the names Worker's `/people` routes. The API token and the fixed-admin list exist only as that Worker's secrets.
- Never run `manage-access.sh` except through the bats tests: it talks to the real account with the owner's login.
- Never print, log, read or commit secrets: Apple key, `CF_CLIENT_SECRET`, `SIGNING_KEY`, `STATE_KEY`, the Pi's Access service token secret, `/etc/systa-web/names.env`, any `.dev.vars`. Client IDs and AUDs are not secret but stay out of new prose where an id is not needed.
- Keep WiFi names, people's names and emails out of these files; tests use `example.com` addresses.
- A typed name is trimmed, 1-40 code points, and refused when it has control or format characters (`[\p{Cc}\p{Cf}]`). The app (`Names.valid`), the names Worker and `manage-access.sh` share that rule: change them together. The Apple bridge differs: it drops those characters from Apple's first and last name, keeps parts of at most 64 UTF-16 units, and the app cuts a provider name to 40 code points.
- A new public path needs an Access bypass destination AND the tunnel's public path regex (see `login-page/AGENTS.md`).
- The Workers are TypeScript with erasable syntax only, no runtime dependencies, WebCrypto only. Node 26 type stripping runs the tests; do not use Bun.

### Testing Requirements
- Workers: `mise x node@26 -- node --test` in `apple-bridge/`, `names-worker/` or `waiting-page/` (no network, Apple, KV and Access certs are mocked).
- Script: `bats cloudflare/test/` from the repo root (fake `mise`, nothing reaches Cloudflare; needs `jq` and `column`). The Worker suites and the bats suite run in CI.

### Common Patterns
- Owner steps in notes give what was done (date), the check, and a **Revert** line where there is something to undo.
- Fail closed: a placeholder or empty config value lets nobody in.
- Nothing logs names, emails, codes or tokens.

## Dependencies
### Internal
- `web/` (`CloudflareAccessFilter`, `Names`, `SignInPage`, `anmelden.html`) consumes what is set up here.
- `docs/auth-cloudflare.md`, `OWNER-TODO.md`.

### External
- Cloudflare Access, Workers, KV, Tunnel; `cf` CLI (`1.0.0-rc.7` via `mise` for the script, `1.4.0` as the Workers' dev dependency), Node 26, Vite 8 with `@cloudflare/vite-plugin` 2.0.0-rc, bats, jq.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
