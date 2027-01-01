# Auth: Cloudflare Access in front, elevated admins operate, everyone else views

Status: implemented 2026-12-06 (`web/`), tests pass, not deployed. Supersedes `docs/auth-pangolin.md`, whose sections on enforcement in `EditLock` and admin-only Read now still describe the code.

## Topology

```mermaid
flowchart TB
    B["Browser"]
    L["Home LAN 192.168.0.0/24<br/>no Cloudflare, no header"]
    CF["Cloudflare Access<br/>login; adds Cf-Access-Jwt-Assertion"]
    subgraph PI["Pi"]
        T["cloudflared"]
        A["systa-web, 192.168.0.108:8095<br/>CloudflareAccessFilter"]
    end

    B -- HTTPS --> CF
    CF -- tunnel --> T
    T -- HTTP --> A
    L -- HTTP --> A
```

- Two Access apps on the same host:
  - viewer app on `/*` (AUD `70965e04…`)
  - admin app on `/elevate` (AUD `8db89e48…`): only the "Heating admins" group passes, 15 min session
- Every proxied request carries an RS256 JWT in `Cf-Access-Jwt-Assertion`. Keys: `https://kulkarni.cloudflareaccess.com/cdn-cgi/access/certs`, issuer `https://kulkarni.cloudflareaccess.com`.
- The app binds `192.168.0.108`. cloudflared on the Pi therefore connects from that address, which equals `request.getLocalAddr()`.

## Who is the caller (per request, fail closed)

`CloudflareAccessFilter` runs before Spring Security (servlet filter order -101) on every request, including Vaadin internals and static files:

| Request | Caller | Roles |
|---|---|---|
| Valid JWT: signature (JWKS), `iss`, `exp`/`nbf`, `aud` contains the viewer or the admin AUD | `email` claim | USER, plus ADMIN while the session holds a valid elevation for the same email |
| No header, remote address in `systa.lan-cidr`, not the Pi's own address, not loopback | `lan` | USER, never ADMIN |
| Header present, but not from this host (the Pi's own address or loopback, where cloudflared connects) | none | 403 on every path, never the LAN rule |
| Header from this host but invalid (or JWKS unreachable) | none | 401 |
| Anything else: other subnets (wavlink 192.168.10.x), the Pi's own address or loopback without a header, a valid JWT without `email` | none | 403 |

- A JWT caller's authentication carries `CloudflareAccessFilter.Login` as its details, with the login provider's name: the JWT's `custom.name` (an identity provider's OIDC claim, e.g. Apple through the bridge), control characters dropped, cut at 40 characters, or none. The page greets with the name in Workers KV (`Names`, through the names Worker with an Access service token; KV API tokens are account-wide, a Worker binding reaches one namespace), else that one, else the email's part before the @; only on that person's page, as text; nothing decides on it. Without either name it asks once and saves to KV for the server's own principal email only. The LAN and dev callers have no `Login`: no greeting, no dialog. See `cloudflare/names.md`.
- The identity goes into a request attribute (`RequestAttributeSecurityContextRepository`, also set as the chain's repository). Nothing is saved in the HTTP session except the elevation.
- Vaadin's `VaadinAwareSecurityContextHolderStrategy.getContext()` looks first for `SPRING_SECURITY_CONTEXT` in the HTTP session of the current `VaadinSession`, then in its thread-local (read in vaadin-spring 25.3.9 source). The session attribute is never set (the HTTP test asserts this), so:
  - during an XHR request, the thread-local holds what the filter decided
  - in a push websocket frame no filter runs, the context is empty, and `EditLock` refuses (fail closed)
- `@Push(transport = WEBSOCKET_XHR)` is pinned, so every click is an XHR that carries the JWT.
- Vaadin's default permit matchers don't matter: the filter refuses before Spring Security runs. The HTTP test covers `/?v-r=init`, `/VAADIN/…`, `sw.js`, the manifest and the icons from 10.0.0.1.

## `/elevate` flow

1. A viewer clicks Admin area (its tooltip says only admins can change settings) or Read now. `ScreenView` sees no ADMIN, stores the wish (`READ` or `ADMIN`, with the time) in the Vaadin session and sends the browser to the admin sign-in page `/admin`, whose links lead to `/elevate/*`. Back as admin within 5 min, the page starts the reading once, or opens the admin area. Opening the area takes no control (2026-12-31; the app is published and installed on the Pi).
2. Cloudflare's admin app checks the group and the login (15 min), then forwards the request with the admin app's JWT.
3. The filter handles `GET /elevate` itself, not through a Vaadin route:
   - it requires a valid JWT whose `aud` contains the admin AUD (otherwise 403, no flag)
   - it keeps the session id: a new id let a late request from the page being left get a fresh session whose cookie replaced the admin one (2026-12-13). The elevation is bound to the email, and every request needs that person's valid Access JWT
   - it stores `Elevation(email, min(JWT exp, now + 15 min))` in the session
   - it answers 302 to `/`
4. Later requests carry the viewer JWT. ADMIN counts only while the email matches and the elevation hasn't expired. Otherwise the filter drops it.

A login that isn't in the admins group goes back to the viewer page: the admin app (renamed "Heating: admin login (admins only / nur Admins)", the name shows on its login page) has the deny URL `https://wds3331.munich-tech.de/?admin=denied`, and `ScreenView` then shows "Not an admin yet: ask the admin to promote you". Its deny message (used only without the URL) allows at most 75 ASCII characters, none of `,.!:@?-`.

No `Sec-Fetch-Site` check on `/elevate`. Per the Fetch Metadata spec ("To set the Sec-Fetch-Site header"), the value turns `cross-site` as soon as any URL in the request's redirect chain is not same-site with the request's origin. The chain passes through `kulkarni.cloudflareaccess.com`, and a login there starts a new navigation from that origin. So the legitimate final request to `/elevate` is `cross-site`. The check would block the real flow and protects little: `/elevate` only marks the caller's own session, and only with an admin JWT.

## Enforcement

- `EditLock.acquire/renew(who)` return false unless `who == ControllerSession.TOUR` or the caller has ADMIN (`EditLock.callerIsAdmin()`). When the holder itself renews without ADMIN (elevation expired), the lock is released at once. `release` stays unchecked. `tap` goes through `renew`.
- `ControllerSession.readNow()` refuses non-admins.
- What each caller sees in `ScreenView` (`@PermitAll`, `AuthenticationContext`):
  - admin: as before
  - Cloudflare viewer: Admin area and Read now both lead to `/admin`; after a refused admin login (`?admin=denied`) both stay disabled for the Vaadin session, tooltip `lock.admins-only`
  - LAN: both buttons disabled with the `lock.lan` tooltip, plus the note `lock.lan` (tooltips on disabled buttons need the `accessibleDisabledButtons` feature flag in `vaadin-featureflags.properties`)
- The native screen still shows only for the lock holder.

## Admin area and user management (2026-12-31)

State on 2026-12-31: the app with the admin area is published and installed on the Pi. The names Worker is deployed with its API token and fixed admins, so user management is set up. Checks still open: `cloudflare/people.md`.

- Only a caller with ROLE_ADMIN may open the admin area. A Cloudflare viewer goes through the admin login first. The home LAN and a session with a refused admin login see the button disabled.
- Opening the area takes no control and connects to nothing. Take control is its own click under the display, and `EditLock` still enforces it. This reverses the automatic take-control of 2026-12-06 (owner, 2026-12-31). Selecting the Users tab releases control.
- The area closes when the admin login ends. After a `NOT_ADMIN` answer the page closes the area, says so, and the Admin area button leads to the admin sign-in.
- A demoted admin is refused in user management at once. Their control ends within 15 minutes.
- Every `People` call checks ADMIN and the Access JWT on the request that makes it. It forwards that JWT, and the names Worker verifies it and checks the admins group itself.
- People's names and emails reach only the elevated admin's own page.
- Design, residual risks and owner steps: `cloudflare/people.md`.

## Log out (2027-01-01)

The top card has a log-out icon for a person who came through Cloudflare. One click, in this order: releases control if this tab holds it, closes the admin area (with the people it showed), ends the admin login, and sends the browser to `/cdn-cgi/access/logout?returnTo=<the sign-in page>`. Cloudflare returns the browser to the sign-in page, and the app session ends there (`SignInPage`). There is no confirm question. The home LAN and the dev user have no login and no button.

- Cloudflare documents that this path (answered by its edge, never by the app) revokes the person's session across all Access applications of the team and that earlier tokens stop being accepted within 20 to 30 seconds. So the person's other devices are logged out too. The Apple or Google account stays signed in on the device, so the next login is quick.
- The browser builds the address from `location.origin`: the app does not know its public host name and must never trust forwarded headers.
- The session does not end in the click. In Flow 25.4.1 an answer marked `sessionExpired` makes the page call its session-expired handler 250 ms later (`MessageHandler.js`), and that handler reloads unless a `beforeunload` was seen (`SystemErrorHandler.js`). iOS Safari fires none, so on an iPhone the reload could cancel the way to Cloudflare and leave the person logged in.
- Other open tabs of the same browser share the HTTP session. Seen locally (2027-01-01, `LocalLook`, opening `/anmelden` by hand in place of Cloudflare's redirect): the other tab reloaded by itself within about 1 s and got a new session. Opening `/admin` instead left the other tab and the session alone for 15 s. Not verified with a real Cloudflare login, where the reload is answered by Cloudflare.
- An open page on another device keeps its push connection for a while. Expected, not verified: it still shows new values until its page is closed for missing heartbeats (up to about 2.5 minutes), it can do nothing in that time because Cloudflare refuses its requests, and a reload asks for a login. If that page held control, the lock is free when the page is closed, at the latest after the lock's 3 idle minutes.
- Anonymous check against the real site (2027-01-01): with the sign-in page as `returnTo` the answer is 302 to that address and deletes the cookies `CF_Authorization`, `CF_Binding`, `CF_Device` and `CF_Session`; a foreign `returnTo` gets 400; without `returnTo` it is 200 with Cloudflare's own page.
- Residual risk: a click on a page whose session has already timed out (2 minutes, for example a phone that slept) only reloads the page, so the person clicks again.
- Residual risk: the sign-in page ends the app session of any browser that reaches it. Through Cloudflare a browser with a login cookie is sent from there to `/` before the app sees the request (redirect rule, `cloudflare/login-page/redirect-rule.md`), so a link from another site cannot end a logged-in person's session this way. If that rule is ever removed, such a link ends a view session and an admin login, nothing more. On the home LAN it ends only that browser's own view session.
- With a real login (owner, 2027-01-01): after the click the sign-in page showed, the site asked for a login again, and the admin area asked for the admin login again. Still the owner's to check on the real site (`OWNER-TODO.md` item 9): a second device, an iPhone, a quick double tap.

## PWA files are public (2026-12-06)

Browsers fetch the manifest and its icons without cookies when installing the app, so these two paths skip login everywhere. Everything else stays behind Access.

- **Access:** app `systa-web PWA files (public)` for `/manifest.webmanifest` and `/icons/*`, with the reusable policy `systa-web PWA files (bypass)` (bypass, everyone).
- **Tunnel:** the first ingress rule, path `^/(manifest\.webmanifest|icons/[A-Za-z0-9-]+\.png)$`, has no `access` block. The next rule (the rest of the host) keeps `access.required`.
- **App:** `CloudflareAccessFilter.PWA_FILES`: with no JWT, these paths pass with no identity. Vaadin's security config permits them, and nothing else gets through this way.
- **Edge protection:** a transform rule drops the query string on these paths, so `?random` can't skip the cache. A cache rule keeps them at the edge for 1 day (4xx for 1 h). The zone's single rate-limit rule (Free plan) covers them together with the Apple bridge: 30 req per 10 s per IP, then 10 s blocked.
- The icon source is `web/src/icon/icon.svg`. `icons/icon.png` (512 px) is rendered from it with `rsvg-convert`, and Vaadin makes every size from that.

## Config (`application.properties`, env overrides, e.g. `SYSTA_ACCESS_AUD`)

| Property | Default |
|---|---|
| `systa.access.team-domain` | `kulkarni.cloudflareaccess.com` |
| `systa.access.aud` | viewer AUD (empty: no JWT accepted) |
| `systa.access.admin-aud` | admin AUDs, comma separated: `/elevate` and `/elevate/{apple,google,email}` (the admin sign-in page `/admin`); each elevates on any of these paths only (empty: nobody can elevate) |
| `systa.lan-cidr` | `192.168.0.0/24` |
| `systa.dev-roles` | `USER,ADMIN` (dev profile only) |
| `systa.names.url` | env `SYSTA_NAMES_URL`, the names Worker (`https://wds3331-names.munich-tech.de`; empty: names off) |
| `systa.names.client-id`, `systa.names.client-secret` | env `SYSTA_NAMES_CLIENT_ID` / `SYSTA_NAMES_CLIENT_SECRET`, the Access service token of the names Worker's Access app; the secret is never logged (empty: names off). On the Pi all three come from `/etc/systa-web/names.env` (600, `EnvironmentFile=`) |

- **Never set `server.forward-headers-strategy`.** The LAN rule trusts the TCP peer address; with forwarded headers a client could claim another address.
- JWKS is fetched on the first JWT, not at startup. The LAN works without internet.
- Dev: `--spring.profiles.active=dev` makes loopback requests without a JWT the user `dev` with `systa.dev-roles`. Startup fails if `server.address` is not a loopback address.
- Pi: `SERVER_ADDRESS=192.168.0.108` stays; for names add `EnvironmentFile=/etc/systa-web/names.env` (owner step in `cloudflare/names.md`).

## Tests (`./gradlew test`, 117)

- `CloudflareAccessFilterTest`: the filter with the production validator on a test RSA key. Covers:
  - valid viewer
  - another team app's AUD, wrong issuer, expired, foreign key, empty AUDs: all 401
  - LAN gets `lan`/USER; LAN with any JWT (forged, valid viewer, valid admin on `/elevate`) gets 403; a JWT counts from the Pi's address and loopback only
  - the Pi's own address, 10.0.0.1, 192.168.10.20 and loopback get 403
  - dev profile identity and its startup check
  - `/elevate`: admin AUD sets the flag, keeps the session id, redirects, and the next viewer JWT gets ADMIN; the flag ends with the admin JWT's `exp`
  - refused without a flag: viewer AUD on `/elevate`, LAN on `/elevate`
  - no ADMIN: a flag with another email, an expired flag, the LAN with a flag
- `SecurityHttpTest`: our filter + the real `springSecurityFilterChain` + a recording servlet, inside the Spring context. Covers:
  - the status codes per address and path
  - a session cookie without a header from outside the LAN is refused
  - no security context in the session after an admin request
- `ContainerAccessTest` (`RANDOM_PORT`, real Tomcat and filter order, loopback): no JWT gives 403, a test-key JWT gives 200.
- `EditLockTest`: USER can neither acquire nor renew; TOUR works without a caller; a holder downgraded to USER loses the lock on the next renew; a viewer renewing someone else's lock doesn't free it.
- `ControllerSessionTest`: `readNow()` refuses USER and no caller (never started, never connects).
- Browserless (`SpringBrowserlessApplicationContext.createSecured`): the existing stories run as admin. `WhoMayOperateTest` covers:
  - the viewer's Admin area click goes to `/admin`
  - the LAN sees the buttons disabled and the note (EN and DE)
  - a viewer never gets the lock or a tap
- No test talks to the controller (`ControllerSession` is a Mockito mock) or to Cloudflare (`CloudflareTokens` replaces the decoder in every Spring test).

## Residual risks

- JWTs count only from the Pi itself, so a leaked JWT can't be replayed from the LAN. Someone with a shell on the Pi could replay one until it expires (an admin JWT on `/elevate`: up to 15 min of admin). Same accepted SSH risk as before.
- LAN addresses can be faked only by someone already on the LAN, who gets view only.
- Refusals (401, 403 by address, refused elevations) are logged at INFO with the address and at most the email, never the token.
- `server.servlet.session.timeout=2m`: closing the tab for more than 2 min drops the elevation. Admin area leads to the admin sign-in again; with a live Cloudflare admin session that needs no new login.
- A holder whose elevation expires loses the lock on their next tap.
- **[unverified]**:
  - Cloudflare's JWT `typ` header (absent or `JWT` pass)
  - that cloudflared really connects from `192.168.0.108`
  - JWKS key rotation (Nimbus refetches on an unknown `kid`)
  - push behaviour live
  - PWA install through Access (the manifest fetch has no cookies)
