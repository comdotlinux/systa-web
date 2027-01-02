# Names Worker

Reads and writes the Workers KV namespace `wds3331-heating-system-names` for the heating page: key = lower-case email, value = the
name the page greets that person with ("Hallo Anna"). Why a Worker: a Cloudflare API token for KV is account-wide
and can't be limited to one namespace; this Worker's binding reaches `wds3331-heating-system-names` only, so the Pi holds an Access
service token for this Worker, not a KV token. Owner steps and the whole picture: `../names.md`.

`/people` lists and changes who may use the heating page (the Access groups "Heating viewers" and "Heating admins") for
the page's admin area. The Cloudflare API token for that stays in this Worker as a secret. The design and the owner's
steps: `../people.md`.

## API (behind Cloudflare Access, Service Auth)

| Request | Answer |
|---|---|
| `GET /names/<url-encoded lower-case email>` | 200 `text/plain` name, or 404 |
| `PUT /names/<email>`, body = the name (UTF-8, at most 1 KB) | 204; 400 unless trimmed 1-40 code points without control characters; 413 over 1 KB |
| any other method on `/names/<email>` | 405 (`Allow: GET, PUT`) |
| `GET /people` | 200 JSON `{"pending": "ok", "people": [...]}`: fixed admins, admins, viewers, then at most 100 pending people (denied logins of the last 7 days), newest first. `email` is always lower case |
| `PUT /people/<email>`, body `viewer`, `admin` or `unadmin` | 204; `viewer` lets anyone in and never touches the admins group; `admin` adds a member to both groups; `unadmin` takes an admin out of the admins group and keeps them as a viewer; 404 for `admin` and `unadmin` when the email is in no group; 400 for another body |
| `DELETE /people/<email>` | 204. A member: sessions ended (`revoke_user`; skipped for someone who never logged in), out of the admins group, out of the viewers group, then a second users lookup and revoke, and a rejection key, also after a failed group write. When only the second lookup or revoke fails, the answer is 502 `users <status>` or `revoke <status>` although the person is out of both groups; a failed rejection key changes nothing. A pending person: hidden until a newer denied login. 404 when neither |
| any other method on `/people` or `/people/<email>` | 405 (`Allow: GET` or `Allow: PUT, DELETE`) |
| `/people*` without a valid `X-Systa-Actor-Jwt` | 401, body `actor jwt` |
| `/people*` when the actor is not in the admins group now | 401, body `not admin` |
| `PUT` or `DELETE` for the actor's own email | 422 |
| `PUT` or `DELETE` for a fixed admin | 409, no group write and no revoke |
| `/people` while a setting is missing or a placeholder | 503; `/names` works |
| `/people` when Cloudflare's API fails or a write would empty a group | 502, body `<step> <status>`: the step is `group-read`, `group-write`, `users`, `logs`, `revoke`, `pending` (the KV namespace) or `check` (an empty group), the status Cloudflare's HTTP status, or 0 when the call threw, timed out or came too late. Example: `revoke 403` |
| any other path | 404 |
| the names KV fails on `/names` | 500 |
| no valid Access JWT | 403, before any of the above |

An email that isn't lower case or doesn't look like an email is 400. No list, no delete for names: the owner does those with
`cloudflare/manage-access.sh` (`list`, `unname`) on their own `cf` login.

The Worker checks `Cf-Access-Jwt-Assertion` itself (signature against the team's certs, `iss` = `ACCESS_TEAM`,
`aud` contains `ACCESS_AUD`, `exp`, `nbf`, and `common_name` = `SERVICE_CLIENT_ID`, the Pi's service token), so a
request that did not pass Access, or passed it with another service token or a person's login, gets nothing even if
a route or policy is misconfigured. The certs are cached for an hour; a JWT with an unknown `kid` refetches them at
most once a minute, and one without a `kid` is refused without a fetch. `workersDev` and `previewUrls` are off. Nothing is logged.

Names refuse control and format characters (`[\p{Cc}\p{Cf}]`: C0/C1 controls, bidi overrides, zero-width
characters), the same as the app (`Names.valid`), the Apple bridge and `manage-access.sh`.

The checks run in this order: 403, 404/405, 503, 400, 401, 422, 409.

**The actor.** `X-Systa-Actor-Jwt` is the Access JWT of the acting admin's own current request, forwarded by the Pi. The
Worker checks it like the service token's JWT (signature, `iss`, `exp`, `nbf`), with one of the `ACTOR_AUDS` as `aud`, and
takes the lower-cased `email` claim as the actor. Then it reads the admins group fresh and requires the actor in it. So a
leaked service token alone changes nothing, and a just demoted admin is refused at once.

**The email rule** of `/people`, the same as in the app's `People`: lower case, at most 254 characters, letters, digits and
`._%+'-` before the `@`, a host name with a dot after it. It holds for the target and for every entry of `FIXED_ADMINS`.

**A group write** replaces the whole group, so the Worker reads the group right before it (an answer without `include`,
`exclude` and `require` is a failure), changes the target email only, passes every other rule through and refuses an
empty group. Cloudflare has no version check: a change made elsewhere between the read and the write is lost.

**Optional parts.** `GET` needs the two groups only. When the login log or the pending store fails, `pending` in the answer
is the failed step and status instead of `ok`, and no pending people are listed. Without the users list `lastLogin` is
null. Removing a member never needs the log or the store.

**The second revoke.** Someone may log in between the first revoke and the group writes. The second revoke ends that session.
It may have been the person's first login, so the Access users are read again after the writes, and every spelling found then or
before is revoked. A failure of that lookup (also 1000 rows or more) or of the revoke is reported. The person is no member any more then: repeating the removal finds nobody (404) and revokes nothing.

**Time.** A call to Cloudflare is aborted after 5 seconds, and no call starts later than 25 seconds after the request
began (`<step> 0`), except the second lookup and revoke of a removal, which end a session made during the change. So the group writes have ended when the Pi
stops waiting at 35 seconds; that late part of a slow removal may take until about 40 and goes on without the Pi. The abort ends the wait, not
Cloudflare's work: a write answered with `group-write 0` may still be applied later. A KV call of `/people` is given up
after 3 seconds. A change is handed to
`ctx.waitUntil`: Cloudflare may cancel a request whose caller hung up, and `waitUntil` keeps it going for up to 30
seconds after that.

**Denied logins.** Every 3 hours and at every `GET /people` the Worker reads Access's login log of the last 24 hours and
stores denied logins on the heating host in `PENDING`, at most the 100 newest changed ones per run: key = lower-case email,
empty value, the record in the key's metadata, expiry 7 days after the last try. A rejection is its own key
`rejected:<email>` with its time, expiry 7 days after the rejection.

## Files

| Path | What |
|---|---|
| `src/people.ts` | `/people`: Cloudflare's API, the group change, the denied logins |
| `src/index.ts` | the Worker: JWT check, routes, `/names`, the `scheduled` handler; TypeScript with erasable syntax only (no runtime dependencies, WebCrypto only) |
| `cloudflare.config.ts` | `cf` config: Worker `wds3331-names`, KV bindings, secrets, vars, cron trigger, custom domain |
| `tsconfig.json`, `vite.config.ts` | as in `../apple-bridge/` |
| `test/` | `node --test` suites; KV, Access's certs and Cloudflare's API are mocked, no network |

## Config (`cloudflare.config.ts`)

| Binding | Value |
|---|---|
| `NAMES` | KV namespace `wds3331-heating-system-names`, id `968f5f14206043ba8d4fe3ea0fa56e05` (created 2026-12-08) |
| `ACCESS_TEAM` | `https://kulkarni.cloudflareaccess.com` |
| `ACCESS_AUD` | the AUD of the Access app for `wds3331-names.munich-tech.de` |
| `SERVICE_CLIENT_ID` | the Client ID (not secret) of the Pi's service token |
| `PENDING` | KV namespace `wds3331-heating-system-pending`, id `5e70930f89a942948c46df117c3473cf` (created 2026-12-31) |
| `CF_API_TOKEN` | secret: the Cloudflare API token |
| `FIXED_ADMINS` | secret: comma separated emails that nobody can change through `/people` |
| `ACCOUNT_ID`, `VIEWERS_GROUP`, `ADMINS_GROUP`, `APP_DOMAIN` | the account, the two groups and the heating host, as in `../manage-access.sh` |
| `ACTOR_AUDS` | the AUDs of the heating page's viewer app and its four admin apps, comma separated, as in `web/src/main/resources/application.properties` (a test compares them) |

An `ACCESS_AUD` or `SERVICE_CLIENT_ID` still starting with `SYSTA_NAMES_` (a placeholder) or empty lets nobody in. A
`/people` setting that is empty or starts with `SYSTA_`, or a `FIXED_ADMINS` that is not a list of emails, turns off
`/people` only (503). The cron trigger is `triggers.scheduled({ schedule: "0 */3 * * *" })`.
`observability` is off: Cloudflare's request logs would hold the emails in the URLs and the acting admin's JWT.

## Test

```sh
mise x node@26 -- node --test
```

## Deploy

From this directory, after the Access app exists (`../names.md`, step 2) and
after the two secrets are in a private JSON file outside the repo (`../people.md`).
The secrets go in with `--secrets-file`, as in `../apple-bridge/README.md`:

```sh
mise x node@26 -- npm ci
mise x node@26 -- npx cf deploy --secrets-file ~/.config/systa/names-worker/secrets.json
```

The custom domain `wds3331-names.munich-tech.de` comes from `domains`; `cf deploy` creates its DNS record and
certificate. No tunnel is involved.
