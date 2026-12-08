# Names: "Hallo Anna" at the top of the page

After login the page greets each person by name, only on their own page. The name comes from, in this order:

1. **Workers KV**, namespace `wds3331-heating-system-names`: key = the lower-case email, value = the name (at most 40 characters,
   no control characters). The owner sets names with `cloudflare/manage-access.sh`; people can set their own on the
   page (below).
2. **The login provider**, when Cloudflare passes it in the Access JWT: an identity provider's OIDC claims arrive in
   the JWT's `custom` claim, and the app reads `custom.name`.
   - **Apple** (through our bridge Worker `cloudflare/apple-bridge/`): Apple sends the name only on a person's
     **first** sign-in with this Services ID, as the unsigned form field `user`. The bridge passes it on as the claim
     `name`, for display only. Later sign-ins carry no name.
   - **Google**: only if the Google identity provider in Cloudflare passes the `name` claim (owner step 6).
   - **Email PIN**: never a name.
3. Otherwise the part of the email before the @.

**Asking for a name:** someone logged in through Cloudflare (viewer or admin) with neither a KV name nor a provider
name gets a small dialog once: "Wie dürfen wir dich nennen?" / "What should we call you?". Save writes the name for
their own email (from the server's login, never from the browser); "Später" / "Later" (or Esc) stores
`systa.name-asked` in the browser's localStorage, so that browser isn't asked again. No dialog on the home LAN
without login, while the names can't be read, or while the feature is off.

People on the home LAN without login see no greeting. Nobody ever sees another person's name or email.

## How the app reaches the names

```
Pi (app) --HTTPS, Access service token--> Cloudflare Access app --> names Worker (KV binding NAMES) --> KV wds3331-heating-system-names
```

- **Why a Worker:** a Cloudflare API token with KV permission is account-wide; it can't be limited to one
  namespace. A Worker's KV binding reaches only `wds3331-heating-system-names`. So the Pi holds an Access service token that opens
  only this Worker, which can only read or write one name at a time (`GET` / `PUT /names/<email>`; no list, no
  delete). Details: `cloudflare/names-worker/README.md`.
- The app (`Names`) sends `CF-Access-Client-Id` / `CF-Access-Client-Secret`, waits at most 3 s, caches each name for
  10 minutes (a failed read for 1 minute) and never logs the secret. If the Worker can't be reached, it logs a warning
  and greets with the provider's name or the email part.
- The Worker checks Access's JWT itself too (signature, issuer, the app's AUD, expiry, and that its `common_name` is
  the Pi's service token Client ID), so a request that skipped Access, or came with another service token or a
  person's login, gets 403. `workers.dev` is off; the Worker runs on its own custom domain, no tunnel.
- The owner's `manage-access.sh` talks to KV directly with the owner's own `cf` login; that never leaves the laptop.

## Keeping names

From the repo root, with the `cf` CLI login the script already uses:

```
cloudflare/manage-access.sh view    anna@example.com "Anna"     # let in and name in one go (admin takes a name too)
cloudflare/manage-access.sh name    anna@example.com "Anna B."  # set or change a name
cloudflare/manage-access.sh unname  anna@example.com            # delete this one name (cf asks to confirm)
cloudflare/manage-access.sh list                                # per group: email, name, created, last login
```

`list` shows the name from KV, else the one Cloudflare got from the login provider, marked "(Cloudflare)". CREATED
and LAST LOGIN come from Cloudflare's Access users (`cf zero-trust access users list`, all pages), in local time.
CREATED is the person's first login through Access, not when they were added to a group; "never" means they have
not logged in yet. `remove` leaves the name in KV; `list` then shows it under "Names of people in no group" until you
`unname` it.

## Owner steps

The feature stays off until steps 1-5 are done; nothing breaks meanwhile. Order matters: the Access app (step 2)
must exist before the Worker is deployed (step 3), so the Worker is never reachable without Access.

1. [x] **KV namespace**, done 2026-12-08: `wds3331-heating-system-names`, id `968f5f14206043ba8d4fe3ea0fa56e05` (classic, no jurisdiction). The id
   (not secret) is in `cloudflare/names-worker/cloudflare.config.ts` and `NAMES_NS` in `cloudflare/manage-access.sh`.
   **Revert** (owner-run; drops every stored name, the Worker then answers 500 and the page greets without KV names):
   `mise x npm:cf@1.0.0-rc.7 -- cf kv namespaces delete --namespace-id 968f5f14206043ba8d4fe3ea0fa56e05`, then put the placeholder back in both
   files.
2. **Access app for the Worker.** Zero Trust → Access controls → Applications → Add → Self-hosted. Name
   `wds3331-names`, domain `wds3331-names.munich-tech.de`, session duration short (e.g. 15 min). Policy: action
   **Service Auth**, include **Service Token** `systa-web names` (create it first under Access controls → Service
   credentials → Service tokens → Create, duration e.g. 1 year; copy the Client ID and Client Secret straight into
   step 4, the secret is shown once). No other policy, no identity providers needed. Copy the app's **AUD** into
   `cloudflare/names-worker/cloudflare.config.ts` (replacing `SYSTA_NAMES_ACCESS_AUD`), and the service token's
   **Client ID** (not the secret; it ends in `.access`) there too (replacing `SYSTA_NAMES_SERVICE_CLIENT_ID`): the
   Worker lets in only that token. While either is still a placeholder, the Worker answers 403 to everything.
   A new service token later (rotation) means a new Client ID: update the config and deploy again (step 3).
   **Revert:** delete the Access app and revoke the service token (Service tokens → the token → Delete). Undeploy or
   leave the Worker: without Access's JWT it answers 403 to everything.
3. **Deploy the Worker** (`cloudflare/names-worker/README.md`, Deploy): `mise x node@26 -- npm ci`, then
   `mise x node@26 -- npx cf deploy`. Its custom domain `wds3331-names.munich-tech.de` gets its DNS record and
   certificate from the deploy; no tunnel. Check: `curl -s -o /dev/null -w '%{http_code}\n'
   https://wds3331-names.munich-tech.de/names/x%40example.com` gives 403 (or Access's login redirect), never 404/200.
   **Revert:** Workers & Pages → `wds3331-names` → Settings → delete the Worker (or remove its custom domain).
4. **Give the app the service token**, on the Pi (as with `grafana.env`, root-only):
   ```
   sudo install -m 600 /dev/null /etc/systa-web/names.env
   sudoedit /etc/systa-web/names.env
   ```
   with these three lines:
   ```
   SYSTA_NAMES_URL=https://wds3331-names.munich-tech.de
   SYSTA_NAMES_CLIENT_ID=<Client ID from step 2>
   SYSTA_NAMES_CLIENT_SECRET=<Client Secret from step 2>
   ```
   Then `sudo systemctl edit systa-web`, add under `[Service]` (next to the `grafana.env` line, if there is one):
   ```
   EnvironmentFile=/etc/systa-web/names.env
   ```
   save, and `sudo systemctl restart systa-web` (after the deploy of this app change).
   **Revert:** remove the `EnvironmentFile=/etc/systa-web/names.env` line with `sudo systemctl edit systa-web` and
   restart. With any of the three values unset the feature is off: no KV names, no dialog.
5. **Check:** open the page logged in as someone without a name: the dialog asks once; after Save,
   `cloudflare/manage-access.sh list` shows the name. `journalctl -u systa-web --since -5min` shows no
   "names Worker" warning.
6. **Google name** (optional): Zero Trust → Integrations → Identity providers → Google → Edit → **OIDC Claims**: add
   `name` → Save, then **Test**: the result should list `custom.name`. Not verified that Cloudflare's built-in Google
   provider offers this field; if it doesn't, Google people get the dialog instead.
   **Revert:** remove `name` from OIDC Claims and save.
7. **Apple name** (optional): deploy the bridge Worker as in `cloudflare/apple-bridge/README.md` (Deploy), then in
   Zero Trust → Identity providers → the Apple (OIDC) provider → Edit → **OIDC Claims**: add `name` → Save. Only
   people signing in with Apple for the first time bring a name; everyone else gets the dialog.
   **Revert:** remove `name` from OIDC Claims; to take the bridge back too, deploy it from the commit before this
   change. The bridge works the same without the claim.
