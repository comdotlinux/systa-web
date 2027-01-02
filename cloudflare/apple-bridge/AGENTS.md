<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# apple-bridge

## Purpose
Cloudflare Worker `systa-apple-bridge` that lets Cloudflare Access offer Sign in with Apple. Access's generic OIDC login always adds the `profile` scope (Apple rejects it) and cannot send `response_mode=form_post`, so the Worker is a minimal OIDC provider towards Access (`/authorize`, `/token`, `/keys`, `/userinfo`, `/.well-known/openid-configuration`) and an OIDC client towards Apple (`/apple/callback`). It keeps no storage: Apple's state (10 min), the code (60 s) and the access token (5 min) are AES-256-GCM sealed blobs with the purpose bound as additional data. A `__Host-ab` cookie set by `/authorize` binds the callback to the same browser (login CSRF). Apple's `client_secret` (ES256 JWT, 5 min) is built fresh on every exchange. It checks Apple's id_token (RS256 against Apple's keys, `iss`, `aud`, `exp`/`iat` with 60 s skew, nonce, `email_verified`) and passes on `sub`, the email and, for display only, the name Apple sends on a first sign-in. Its own id_token (RS256, 5 min) is signed with `SIGNING_KEY`.

## Key Files
| File | Description |
|------|-------------|
| `README.md` | Flow, known limits, secrets table, test, deploy, the Access identity-provider JSON |
| `src/index.ts` | The Worker: routes `GET /authorize`, `POST /apple/callback`, `POST /token` (Basic or form client auth), `GET /userinfo`, `GET /keys`, `GET /.well-known/openid-configuration`, else 404; own `Env` type; `shortcut:` comment for the 60 s code replay limit |
| `cloudflare.config.ts` | `cf` config: Worker name, custom domain, six text vars (`BRIDGE_ORIGIN`, `CF_CLIENT_ID`, `CF_REDIRECT_URI`, `APPLE_TEAM_ID`, `APPLE_KEY_ID`, `APPLE_SERVICES_ID`), four `bindings.secret()` entries (`APPLE_PRIVATE_KEY`, `CF_CLIENT_SECRET`, `SIGNING_KEY`, `STATE_KEY`); `workersDev: false`, `previewUrls: false` |
| `scripts/gen-secrets.ts` | Writes `CF_CLIENT_SECRET` and `STATE_KEY` (32 random bytes, base64url) and `SIGNING_KEY` (RSA-2048 JWK, `kid` = RFC 7638 thumbprint) to new files in `[dir]` (default under `~/.config/systa/`; dir 700, files 600); refuses to overwrite; prints paths only |
| `scripts/secrets-json.ts` | Reads the four secrets from fixed paths under `~/.config/systa/` and prints them as one JSON object for `cf deploy --secrets-file`; refuses to write to a terminal |
| `test/bridge.test.ts` | `node --test` suite for the Worker with a fake Apple (`globalThis.fetch`): happy path, Basic auth, bad `/authorize` requests, tampered or expired state, binding cookie, size limits, bad Apple id_tokens, `/token` errors, `/userinfo`, `/keys` without private fields, discovery, the `name` claim |
| `test/gen-secrets.test.ts` | Checks file modes, no secret on stdout, no overwrite |
| `vite.config.ts` | Build tool that `cf build` / `cf deploy` delegate to |
| `tsconfig.json` | Editor type checking only (`noEmit`) |
| `package.json`, `package-lock.json` | Dev dependencies only: `cf` 1.0.0-rc.8, `vite` ^8.4.1, `@cloudflare/vite-plugin` ^2.0.0-rc.10; script `test` = `node --test` |
| `.gitignore` | `node_modules/`, `.cloudflare/`, `.wrangler/`, `dist/`, `.dev.vars*`, `.env*`, `*.log`, `.omc/`, `junit.xml` |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `src/` | The Worker source (`index.ts`) |
| `scripts/` | Secret generation and the secrets JSON pipe for deploys |
| `test/` | `node --test` suites; no network |

## For AI Agents
### Working In This Directory
- Do not deploy (`cf deploy`), run `scripts/gen-secrets.ts` or `scripts/secrets-json.ts` against the owner's `~/.config/systa`, or touch the Access identity provider. All of that is the owner's. Never read the secret files or the Apple `.p8` key, and never print a secret value.
- Do not log codes, tokens, emails or secrets in the Worker.
- Keep the Worker free of runtime dependencies and of non-erasable TypeScript syntax (enums, namespaces, parameter properties), since tests run on Node type stripping.
- Keep PKCE off in Access (the bridge has none). The `name` claim stays display-only: Apple's `user` form field (at most 1 KB) is not signed, so the bridge drops control and format characters from the first and last name, keeps parts of at most 64 characters and never decides anything on it.
- Changing the claims or the name rule: also update `../names.md` and the names rule in `../AGENTS.md`.

### Testing Requirements
`mise x node@26 -- node --test` in this directory (no build step, no network). Type check `src/` with `tsc -p .` (TypeScript 5.8+) if available; `test/` and `scripts/` also need Node's types, which are not installed. Do not use Bun: `cf` refuses to load the config under it. Runs in CI.

### Common Patterns
- Sealed-blob helpers bind a purpose string as AES-GCM additional data so one blob cannot stand in for another.
- Tests generate their own RSA and ECDSA keys and fake Apple by replacing `globalThis.fetch`; no fixture files.

## Dependencies
### Internal
- `../names.md` (greeting design), identity-provider setup in Cloudflare Access (owner).

### External
- Apple Sign in with Apple (Services ID, key), Cloudflare Access OIDC, Workers runtime (workerd), WebCrypto; dev only: `cf` CLI, Vite, Node 26.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
