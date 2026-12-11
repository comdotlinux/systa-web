<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# names-worker

## Purpose
Cloudflare Worker `wds3331-names`: the only code that reads and writes the Workers KV namespace of names (key = lower-case email, value = the name the page greets that person with). A Cloudflare API token for KV is account-wide, a Worker's KV binding reaches one namespace, so the Pi holds an Access service token for this Worker instead. It offers `GET` and `PUT /names/<url-encoded email>` only (no list, no delete; the owner does those with `../manage-access.sh`). It checks Access's JWT itself (signature against the team certs, `iss`, `aud`, `exp`, `nbf`, and `common_name` equal to the Pi's service token Client ID), so a request that skipped Access gets 403.

## Key Files
| File | Description |
|------|-------------|
| `README.md` | API table (status codes), JWT checks, files, config bindings, test, deploy |
| `src/index.ts` | The Worker; exports `MAX_NAME` (40 code points), `emailOf`, `validName`, `Env`, `NamesKv` |
| `cloudflare.config.ts` | `cf` config: Worker name, KV binding `NAMES`, vars `ACCESS_TEAM`, `ACCESS_AUD`, `SERVICE_CLIENT_ID`, custom domain; `workersDev: false`; no secrets |
| `test/names.test.ts` | `node --test` suite; KV and Access certs mocked, own RSA keys |
| `vite.config.ts`, `tsconfig.json` | As in `../apple-bridge/` |
| `package.json`, `package-lock.json` | Dev dependencies only; script `test` = `node --test` |
| `.gitignore` | Same list as `../apple-bridge/` |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `src/` | The Worker source (`index.ts`) |
| `test/` | `node --test` suite; no network |

## For AI Agents
### Working In This Directory
- Do not deploy, delete the Worker, change the KV namespace, the Access app or the service token. Owner steps and reverts are in `../names.md`. Never print the service token secret or read `/etc/systa-web/names.env`.
- Do not add list or delete routes, and do not widen the JWT checks: the point is that this Worker can do one name at a time, only for the Pi's token.
- A config value that is empty or still starts with `SYSTA_NAMES_` lets nobody in. `README.md`'s config table still describes the AUD and Client ID as placeholders to replace, while `cloudflare.config.ts` now holds real values (set 2026-12-08); trust the config file.
- Name rule: trimmed 1-40 code points, none matching `[\p{Cc}\p{Cf}]`; body at most 1 KB; email must be lower case and look like an email. It must match the app's `Names.valid`, the Apple bridge and `../manage-access.sh`.
- Nothing may log names, emails or tokens. Certs are cached 1 h; an unknown `kid` refetches at most once a minute; no `kid` is refused without a fetch.

### Testing Requirements
`mise x node@26 -- node --test` in this directory. Runs in CI. Update the README status table if a status code changes.

### Common Patterns
- Erasable TypeScript only, no runtime dependencies, WebCrypto only; the KV type is a two-method interface (`NamesKv`) so tests pass a fake.
- Fail closed: validation of the JWT happens before routing.

## Dependencies
### Internal
- `../names.md`, `../manage-access.sh`; consumer: `Names` in `web/` (3 s timeout, 10 min cache).

### External
- Cloudflare Workers KV, Access (Service Auth policy, team certs); dev only: `cf` CLI, Vite, Node 26.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
