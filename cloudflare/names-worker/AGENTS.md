<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# names-worker

## Purpose
Cloudflare Worker `wds3331-names`: the only code that reads and writes the Workers KV namespace of names (key = lower-case email, value = the name the page greets that person with). A Cloudflare API token for KV is account-wide, a Worker's KV binding reaches one namespace, so the Pi holds an Access service token for this Worker instead. For names it offers `GET` and `PUT /names/<url-encoded email>` only (no list, no delete; the owner does those with `../manage-access.sh`). `/people` lists and changes who may use the heating page (the two Access groups) with a Cloudflare API token kept as a Worker secret, and a cron trigger stores denied logins for 7 days; see `README.md` and `../people.md`. It checks Access's JWT (`Cf-Access-Jwt-Assertion`) itself before any routing: RS256 signature against the team certs, `iss` = `ACCESS_TEAM`, `aud` contains `ACCESS_AUD`, `exp` and `nbf` with 60 s skew, and `common_name` equal to the Pi's service token Client ID. A request that skipped Access, or came with another service token or a person's login, gets 403. Answers: GET 200 with the name or 404; PUT 204, 400 for a bad name or non-UTF-8 body, 413 over 1 KB; 400 for a bad email; 405 for another method; 404 for another path; 500 on any error, without details.

## Key Files
| File | Description |
|------|-------------|
| `README.md` | API table (status codes), JWT checks, files, config bindings, test, deploy |
| `src/index.ts` | The Worker; JWT check, routes, `/names`, the `scheduled` handler; exports `MAX_NAME` (40 code points), `accessAllowed`, `emailOf`, `validName`, `Env`, `NamesKv` |
| `src/people.ts` | Behind `/people`: Cloudflare's API calls, the group change (`includeWith`), the denied logins (`collect`), `run` (the request's time limit), `isAdmin`, `listPeople`, `setRole`, `removePerson`, `peopleReady` |
| `cloudflare.config.ts` | `cf` config: Worker name, KV bindings `NAMES` and `PENDING`, secrets `CF_API_TOKEN` and `FIXED_ADMINS`, vars `ACCESS_TEAM`, `ACCESS_AUD`, `SERVICE_CLIENT_ID`, `ACCOUNT_ID`, `VIEWERS_GROUP`, `ADMINS_GROUP`, `APP_DOMAIN`, `ACTOR_AUDS`, a cron trigger every 3 hours, `observability` off, custom domain; `workersDev: false`, `previewUrls: false`. Its comments still call the AUD and Client ID placeholders, but both hold the real values |
| `test/names.test.ts` | `node --test` suite with a fake KV, mocked Access certs and its own RSA key: PUT and GET, bad names and bodies, 413, email rules, no list or delete, 403 without a valid JWT, placeholder config, other tokens refused, no `kid`, cert caching, KV failure as 500, `validName` |
| `test/people.test.ts` | `node --test` suite for `/people` and `scheduled` with a fake Cloudflare API that records every call and fake KVs; fails when anything calls `console` or an answer holds the token; the numbers in its test names are the acceptance criteria of the plan. Reads `cloudflare.config.ts` and the app's properties as text |
| `vite.config.ts`, `tsconfig.json` | As in `../apple-bridge/` |
| `package.json`, `package-lock.json` | Dev dependencies only: `cf` 1.4.0, `vite` ^8.4.1, `@cloudflare/vite-plugin` ^2.0.0-rc.10; script `test` = `node --test` |
| `.gitignore` | Same list as `../apple-bridge/` |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `src/` | The Worker source (`index.ts`, `people.ts`) |
| `test/` | `node --test` suites; no network |

## For AI Agents
### Working In This Directory
- Do not deploy, delete the Worker, change the KV namespace, the Access app or the service token. Owner steps and reverts are in `../names.md`. The API token, `FIXED_ADMINS` and their file are the owner's (`../people.md`). Never print the service token secret or read `/etc/systa-web/names.env`.
- `/names` stays one name at a time (no list, no delete), and `/people` is the only place that lists or changes membership. Do not widen the JWT checks: only the Pi's token gets in.
- `/people` fails closed: a missing setting is 503; the actor is proven by their own Access JWT (`X-Systa-Actor-Jwt`, never a plain header), must be in the admins group at that moment (no cache) and cannot change their own row; a fixed admin is refused before any write or revoke; a group write changes the target email only and never empties a group. Two exceptions on purpose: the members are listed and a member is removed while the login log or the pending store fails.
- The email rule of `/people` (`isEmail`) must match the app's `People`. `/names` keeps its looser one (`emailOf`).
- Time limits (5 s per call, 3 s per KV call of `/people`, no new call after 25 s) belong to the Pi's waits (15 s for the list, 35 s for a change): change them together. Pass every call the `Run` that `run()` makes.
- Lower-case an email with `lower`, never with `toLowerCase()`: that one turns some other letters into A to Z.
- `ACTOR_AUDS` follows `web/src/main/resources/application.properties`. Keep `observability` off.
- `PUT` takes verbs, not target roles: `viewer` never takes admin rights away, only `unadmin` does. Keep it like `../manage-access.sh`.
- `DELETE` ends the sessions before the first group write and looks the person up in the whole list of Access users, not with the API's `email` filter (whether that filter minds upper case is not documented).
- A 502 body is `<step> <status>` and nothing else.
- An `ACCESS_AUD` or `SERVICE_CLIENT_ID` that is empty or still starts with `SYSTA_NAMES_` lets nobody in. `cloudflare.config.ts` holds the real values (set 2026-12-08).
- Name rule: trimmed 1-40 code points, none matching `[\p{Cc}\p{Cf}]`; body at most 1 KB and valid UTF-8. Email: URL-decoded, lower case, at most 254 characters, `x@y.z` without spaces or `/`. The name rule must match the app's `Names.valid` and `../manage-access.sh` (the Apple bridge strips instead of refusing, see `../AGENTS.md`).
- Nothing may log names, emails or tokens, and no error body or thrown text of `scheduled` may contain one. Certs are cached 1 h; an unknown `kid` refetches at most once a minute; no `kid` is refused without a fetch.

### Testing Requirements
`mise x node@26 -- node --test` in this directory. Runs in CI. Update the README status table if a status code changes.

### Common Patterns
- Erasable TypeScript only, no runtime dependencies, WebCrypto only; the KV types are small interfaces (`NamesKv`, `PendingKv`) so tests pass a fake.
- Fail closed: validation of the JWT happens before routing.

## Dependencies
### Internal
- `../names.md`, `../manage-access.sh`; `../people.md`; consumers in `web/`: `Names` (3 s timeout, 10 min cache) and `People` (15 s for the list, 35 s for a change, no cache).

### External
- Cloudflare Workers KV, Access (Service Auth policy, team certs; its API for groups, users, the login log and `revoke_user`); dev only: `cf` CLI, Vite, Node 26.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
