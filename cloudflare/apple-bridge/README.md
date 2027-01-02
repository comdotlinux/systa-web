# Apple OIDC bridge

A Cloudflare Worker that lets Cloudflare Access (Zero Trust) offer **Sign in with Apple**.

Cloudflare's generic OIDC login can't talk to Apple directly: it always adds the `profile` scope, which
Apple rejects ("invalid_request: Invalid client scope"), and it can't send `response_mode=form_post`,
which Apple requires when the email is requested. So the Worker sits in between:

- towards Cloudflare Access it is a minimal OIDC provider (`/authorize`, `/token`, `/keys`, `/userinfo`,
  `/.well-known/openid-configuration`);
- towards Apple it is an OIDC client (`/apple/callback` receives Apple's form_post).

```mermaid
sequenceDiagram
    participant B as Browser
    participant A as Cloudflare Access
    participant W as Bridge (this Worker)
    participant P as Apple

    B->>A: sign in
    A->>W: /authorize
    W->>P: Apple login (form_post)
    P->>W: /apple/callback
    W->>A: Access callback
    A->>W: /token (server to server)
    W-->>A: id_token signed by the bridge
    A->>W: /keys (verifies the id_token)
```

It keeps no storage. The Apple `state`, the authorization code (60 s) and the access token (5 min)
are AES-256-GCM sealed blobs; the purpose is bound as additional data, so one can't stand in for
another. Apple's `client_secret` (ES256 JWT) is built fresh on every exchange, so it never needs the
6-month manual renewal. Nothing is logged.

Known limits:

- A code can be replayed until it expires (60 s). That is accepted because only Cloudflare holds the
  client secret (`shortcut:` comment in `src/index.ts`).
- No PKCE: keep `pkce_enabled` off in Access.
- Apple's `user` form field (the name, sent on first sign-in only) is not signed by Apple. The bridge
  passes its first and last name on as the claim `name` (id_token, `/userinfo`) for display only
  (type and length checked, control characters dropped); nothing decides on it. Otherwise only `sub`
  and the verified email are passed on. Greeting design: `cloudflare/names.md`.

## Files

| Path | What |
|---|---|
| `src/index.ts` | the Worker, TypeScript with erasable syntax only (no runtime dependencies, WebCrypto only, own `Env` type) |
| `cloudflare.config.ts` | `cf` config: Worker `systa-apple-bridge`, vars, secrets, custom domain |
| `tsconfig.json` | editor type checking only (`noEmit`); tests run on Node 26 type stripping, Vite bundles `src/` |
| `vite.config.ts` | build tool `cf build` / `cf deploy` delegate to (Cloudflare Vite plugin) |
| `scripts/gen-secrets.ts` | creates the bridge's own secrets |
| `scripts/secrets-json.ts` | prints all four secrets as JSON into a pipe for `--secrets-file` |
| `test/` | `node --test` suites (`*.test.ts`); Apple is mocked, no network |

## Config

Vars (in `cloudflare.config.ts`): `BRIDGE_ORIGIN`, `CF_CLIENT_ID`, `CF_REDIRECT_URI`, `APPLE_TEAM_ID`,
`APPLE_KEY_ID`, `APPLE_SERVICES_ID`.

Secrets:

| Secret | Source |
|---|---|
| `APPLE_PRIVATE_KEY` | `~/.config/systa/apple/AuthKey_M3WGR4N7V2.p8` (PKCS#8 PEM from the Apple portal) |
| `CF_CLIENT_SECRET` | `~/.config/systa/apple-bridge/CF_CLIENT_SECRET` |
| `SIGNING_KEY` | `~/.config/systa/apple-bridge/SIGNING_KEY` (private RSA-2048 JWK, `kid` = RFC 7638 thumbprint) |
| `STATE_KEY` | `~/.config/systa/apple-bridge/STATE_KEY` (32 random bytes, base64url) |

## Test

```sh
mise x node@26 -- node --test
```

No build step: Node 26 strips the types. Do not use Bun: `cf` refuses to load `cloudflare.config.ts`
under Bun, and production runs on workerd anyway. Type check `src/` with any TypeScript 5.8+
(`tsc -p .`); `test/` and `scripts/` additionally need Node's types, which are not a dependency here.

## Deploy

From this directory. `cf` is a dev dependency, so `npx cf` uses the pinned version.

1. Install the build tools (dev only; the Worker itself has no dependencies):

   ```sh
   mise x node@26 -- npm ci
   ```

2. Create the bridge's own secrets, once. The script writes new files (dir 700, files 600), refuses
   to overwrite and prints only paths:

   ```sh
   mise x node@26 -- node scripts/gen-secrets.ts
   ```

3. Sign in if needed (`npx cf auth login`), then build and deploy with the secrets in the same
   version. `secrets-json.ts` refuses to write to a terminal, so nothing is echoed:

   ```sh
   mise x node@26 -- npx cf deploy --secrets-file <(mise x node@26 -- node scripts/secrets-json.ts)
   ```

   If `cf` does not accept the `/dev/fd/N` path of process substitution, write the JSON to a private
   file instead (this leaves a second copy of the Apple key on disk):

   ```sh
   (umask 077; mise x node@26 -- node scripts/secrets-json.ts > ~/.config/systa/apple-bridge/secrets.json)
   mise x node@26 -- npx cf deploy --secrets-file ~/.config/systa/apple-bridge/secrets.json
   ```

   The custom domain `wds3331-login.munich-tech.de` comes from `domains` in `cloudflare.config.ts`;
   `cf deploy` creates its DNS record and certificate. `workersDev` and `previewUrls` are off.

4. Check: `curl -s https://wds3331-login.munich-tech.de/.well-known/openid-configuration` and
   `curl -s https://wds3331-login.munich-tech.de/keys` (public key only).

## Cloudflare Access login method

Zero Trust > Integrations > Identity providers > OpenID Connect (or update the existing one), or the
API / `npx cf zero-trust identity-providers update <idp-id> --body '<json>'`:

```json
{
  "name": "Apple",
  "type": "oidc",
  "config": {
    "client_id": "systa-cloudflare-access",
    "client_secret": "<contents of ~/.config/systa/apple-bridge/CF_CLIENT_SECRET>",
    "auth_url": "https://wds3331-login.munich-tech.de/authorize",
    "token_url": "https://wds3331-login.munich-tech.de/token",
    "certs_url": "https://wds3331-login.munich-tech.de/keys",
    "email_claim_name": "email",
    "claims": ["name"],
    "scopes": ["openid", "email"],
    "pkce_enabled": false
  }
}
```

`claims` makes Access pass the bridge's `name` (first sign-in only) on in the JWT's `custom` claim;
leave it out and nothing else changes.

Access reads the claims from the id_token (it has no userinfo setting); the bridge still serves
`/userinfo`. The token endpoint accepts both `client_secret_basic` and `client_secret_post`.

## Apple portal (owner step)

Certificates, Identifiers & Profiles > Identifiers > Services IDs > `de.munich-tech.wds3331` >
Sign in with Apple > Configure > Website URLs:

- Domains and Subdomains: `wds3331-login.munich-tech.de`
- Return URLs: `https://wds3331-login.munich-tech.de/apple/callback`
