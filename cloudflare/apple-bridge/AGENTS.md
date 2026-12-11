<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# apple-bridge

## Purpose
Cloudflare Worker `systa-apple-bridge` that lets Cloudflare Access offer Sign in with Apple. Access's generic OIDC login always adds the `profile` scope (Apple rejects it) and cannot send `response_mode=form_post`, so the Worker is a minimal OIDC provider towards Access (`/authorize`, `/token`, `/keys`, `/userinfo`, `/.well-known/openid-configuration`) and an OIDC client towards Apple (`/apple/callback`). It keeps no storage: state, code (60 s) and access token (5 min) are AES-256-GCM sealed blobs with the purpose bound as additional data. Apple's `client_secret` (ES256 JWT) is built fresh on every exchange. It passes on `sub`, the verified email and, for display only, the name Apple sends on a first sign-in.

## Key Files
| File | Description |
|------|-------------|
| `README.md` | Flow, known limits, secrets table, test, deploy, the Access identity-provider JSON |
| `src/index.ts` | The Worker: own `Env` type, `shortcut:` comment for the 60 s code replay limit |
| `cloudflare.config.ts` | `cf` config: Worker name, custom domain, vars, the four `bindings.secret()` entries; `workersDev: false` |
| `scripts/gen-secrets.ts` | Writes `CF_CLIENT_SECRET`, `SIGNING_KEY` (RSA JWK, `kid` = RFC 7638 thumbprint), `STATE_KEY` to new files (dir 700, files 600); refuses to overwrite; prints paths only |
| `scripts/secrets-json.ts` | Prints all four secrets as one JSON object for `cf deploy --secrets-file`; refuses to write to a terminal |
| `test/bridge.test.ts` | `node --test` suite for the Worker, Apple mocked |
| `test/gen-secrets.test.ts` | Checks file modes, no secret on stdout, no overwrite |
| `vite.config.ts` | Build tool that `cf build` / `cf deploy` delegate to |
| `tsconfig.json` | Editor type checking only (`noEmit`) |
| `package.json`, `package-lock.json` | Dev dependencies only (`cf`, `vite`, the Cloudflare Vite plugin); script `test` = `node --test` |
| `.gitignore` | `node_modules/`, `.cloudflare/`, `.wrangler/`, `dist/`, `.dev.vars*`, `.env*` |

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
- Keep PKCE off in Access (the bridge has none). The `name` claim stays display-only, type and length checked, control characters dropped.
- Changing the claims or the name rule: also update `../names.md` and the names rule in `../AGENTS.md`.

### Testing Requirements
`mise x node@26 -- node --test` in this directory. Type check `src/` with `tsc -p .` (TypeScript 5.8+) if available. Runs in CI.

### Common Patterns
- Sealed-blob helpers bind a purpose string as AES-GCM additional data so one blob cannot stand in for another.
- Tests build their own RSA and ECDSA keys and a fake Apple; no fixture files.

## Dependencies
### Internal
- `../names.md` (greeting design), identity-provider setup in Cloudflare Access (owner).

### External
- Apple Sign in with Apple (Services ID, key), Cloudflare Access OIDC, Workers runtime (workerd), WebCrypto; dev only: `cf` CLI, Vite, Node 26.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
