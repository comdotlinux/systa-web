# Names Worker

Reads and writes the Workers KV namespace `wds3331-heating-system-names` for the heating page: key = lower-case email, value = the
name the page greets that person with ("Hallo Anna"). Why a Worker: a Cloudflare API token for KV is account-wide
and can't be limited to one namespace; this Worker's binding reaches `wds3331-heating-system-names` only, so the Pi holds an Access
service token for this Worker, not a KV token. Owner steps and the whole picture: `../names.md`.

## API (behind Cloudflare Access, Service Auth)

| Request | Answer |
|---|---|
| `GET /names/<url-encoded lower-case email>` | 200 `text/plain` name, or 404 |
| `PUT /names/<email>`, body = the name (UTF-8, at most 1 KB) | 204; 400 unless trimmed 1-40 code points without control characters; 413 over 1 KB |
| any other method on `/names/<email>` | 405 (`Allow: GET, PUT`) |
| any other path | 404 |
| no valid Access JWT | 403, before any of the above |

An email that isn't lower case or doesn't look like an email is 400. No list, no delete: the owner does those with
`cloudflare/manage-access.sh` (`list`, `unname`) on their own `cf` login.

The Worker checks `Cf-Access-Jwt-Assertion` itself (signature against the team's certs, `iss` = `ACCESS_TEAM`,
`aud` contains `ACCESS_AUD`, `exp`, `nbf`, and `common_name` = `SERVICE_CLIENT_ID`, the Pi's service token), so a
request that did not pass Access, or passed it with another service token or a person's login, gets nothing even if
a route or policy is misconfigured. The certs are cached for an hour; a JWT with an unknown `kid` refetches them at
most once a minute, and one without a `kid` is refused without a fetch. `workersDev` is off. Nothing is logged.

Names refuse control and format characters (`[\p{Cc}\p{Cf}]`: C0/C1 controls, bidi overrides, zero-width
characters), the same as the app (`Names.valid`), the Apple bridge and `manage-access.sh`.

## Files

| Path | What |
|---|---|
| `src/index.ts` | the Worker, TypeScript with erasable syntax only (no runtime dependencies, WebCrypto only) |
| `cloudflare.config.ts` | `cf` config: Worker `wds3331-names`, KV binding `NAMES`, vars, custom domain |
| `tsconfig.json`, `vite.config.ts` | as in `../apple-bridge/` |
| `test/` | `node --test` suites; KV and Access's certs are mocked, no network |

## Config (`cloudflare.config.ts`)

| Binding | Value |
|---|---|
| `NAMES` | KV namespace `wds3331-heating-system-names`, id `968f5f14206043ba8d4fe3ea0fa56e05` (created 2026-12-08) |
| `ACCESS_TEAM` | `https://kulkarni.cloudflareaccess.com` |
| `ACCESS_AUD` | the AUD of the Access app for `wds3331-names.munich-tech.de`: replace the placeholder `SYSTA_NAMES_ACCESS_AUD` |
| `SERVICE_CLIENT_ID` | the Client ID (not secret) of the Pi's service token: replace the placeholder `SYSTA_NAMES_SERVICE_CLIENT_ID` |

A value still starting with `SYSTA_NAMES_` (a placeholder) or empty lets nobody in.

No secrets.

## Test

```sh
mise x node@26 -- node --test
```

## Deploy

From this directory, after the AUD and the service token's Client ID are filled in and the Access app exists (`../names.md`, step 2):

```sh
mise x node@26 -- npm ci
mise x node@26 -- npx cf deploy
```

The custom domain `wds3331-names.munich-tech.de` comes from `domains`; `cf deploy` creates its DNS record and
certificate. No tunnel is involved.

## Follow-up

- Bump the dev dependency `cf` from `1.0.0-rc.7` to `1.0.0-rc.9` (here and in `../apple-bridge/`), which needs an
  `npm install` to refresh `package-lock.json`; the Worker itself has no runtime dependencies.
