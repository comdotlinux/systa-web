<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# comdotlinux

## Purpose
The app's entry point and its access control. Cloudflare Access (tunnel on the Pi) logs people in; `CloudflareAccessFilter` verifies the Access JWT itself and decides on every request who the caller is (viewer, admin after elevation, home-LAN viewer, dev user, or refused). Spring Security and Vaadin only check that someone was let in. This package also greets people by name, serves the static sign-in page and answers the deploy timer's idle check.

## Key Files
| File | Description |
|------|-------------|
| `Application.java` | `@SpringBootApplication`, `@EnableScheduling`, `@Push(transport = WEBSOCKET_XHR)` (clicks go as XHR so each carries the Cloudflare JWT), `@PWA`, viewport, Aura stylesheet and `styles.css`. `atmosphereThreadLimits` caps Atmosphere's push threads (10 + 10) through the Vaadin servlet's init parameters. `configurePage` applies the stored dark scheme (`systa.theme`) before first paint and keeps Chromium's `beforeinstallprompt` event for the install hint |
| `SecurityConfig.java` | `JwtDecoder` for the team's Access certs (keys fetched on the first JWT, so the home LAN works without internet), validator for issuer, exp/nbf and our AUDs (`systa.access.aud`, `systa.access.admin-aud`; blank AUDs ignored). Registers the filter at order -101. The Spring Security chain: identity from the filter's request attribute (`CONTEXTS`), `/anmelden` and `/login` permitted, everything else authenticated through Vaadin's security setup. Profile `dev` gives loopback requests without a JWT the roles in `systa.dev-roles` and refuses to start unless `server.address` is loopback |
| `CloudflareAccessFilter.java` | Per-request identity, before Spring Security, fail closed. A JWT not sent from this host (cloudflared: loopback or the listen address) 403; an invalid JWT 401. Valid JWT with an email: USER, plus ADMIN while the HTTP session holds an `Elevation` for the same email. A request to `/elevate` or `/elevate/{apple,google,email}` with an admin app's JWT sets it (same session id, at most 15 min or the JWT's expiry) and redirects to `/`. No JWT: dev roles from loopback (dev profile only), else user `lan` (view only, never admin) from `systa.lan-cidr`; the PWA manifest, icons and the sign-in page pass with no identity. Anything else 403. Identity lives in a request attribute, never the HTTP session (push websocket frames carry none, so the edit lock refuses them). `Login` (provider name from the JWT's `custom.name`) is for display only. `ELEVATION` is public so the log-out click can end the admin login |
| `Names.java` | Names for the greeting, read and written through the names Worker with an Access service token (`systa.names.url`, `.client-id`, `.client-secret`; off unless all three are set). 3 s limit on the whole answer, body included (`send`, also used by `People`), cached 10 min per lower-case email, a failed read retried after 1 min; a failure only logs a warning. `valid` (typed names: 1 to `MAX` 40 characters, no control or format characters) and `cut` (provider names: cleaned and cut to 40) |
| `People.java` | The people of the house for the admin area's Users tab: `list`, `approve`, `set` (admin or viewer), `remove` and `adminUntil`, through the names Worker's `/people` routes with the same URL and service token as `Names`. Each call checks that it is configured and that the current request has ADMIN and an Access JWT, and forwards that JWT in `X-Systa-Actor-Jwt` (never logged, never stored): call it only on the request's thread. A change refuses a malformed email and the caller's own, and any call is refused once the admin login has ended. On only when the Worker's address is https (or http to a loopback IP literal, for `LocalLook`); follows no redirect. Waits 15 s for the list and 35 s for a change, each limit over the whole answer; changes are `synchronized`. No cache. One INFO line per change, a warning on failure. Design: `cloudflare/people.md` |
| `SignInPage.java` | Spring MVC controller, outside Vaadin: serves `anmelden.html` at `/anmelden` and `/login` (public; links to `/signin/*`) and in admin mode at `/admin` (links rewritten to `/elevate/*`, class `admin`). `/anmelden` and `/login` invalidate an existing HTTP session (only browsers without a login land there; a log-out ends its app session here), never create one; `/admin` keeps the session |
| `BusyEndpoint.java` | `GET /internal/busy` answers `busy` or `idle` for `deploy/pi/systa-deploy.sh`. Busy: a reading is wanted or runs (`phase` not IDLE), anyone holds the edit lock, a countdown runs (`readsIn` >= 0) or a retry is pending. Local callers only (loopback address and host, no `Cf-*`, `X-Forwarded-*` or `Forwarded` header); everyone else and any other method 404. A filter at order -102, before the access filter and Spring Security |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `stouch/` | Everything about the controller and its page (see `stouch/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Security is fail closed. A new public path needs three things together: a pass in `CloudflareAccessFilter`, a permit in `SecurityConfig`, and, outside the repo, an Access bypass destination plus the tunnel's ingress path (`cloudflare/login-page/redirect-rule.md`).
- Never set `server.forward-headers-strategy`: the LAN rule trusts the TCP peer address, and forwarded headers would let a client claim another one.
- Never add an HTTP path that reaches the controller or sends a tap without the edit lock (the lock requires ROLE_ADMIN).
- Never log or print the JWT, the names service secret or `DeviceTouchDeviceInfo.password`. Do not write people's names or emails into code or docs.
- `Names` must never break the page: Cloudflare failing gives a warning and no name.
- New files: `// SPDX-License-Identifier: GPL-3.0-or-later`.

### Testing Requirements
- Tests: `CloudflareAccessFilterTest`, `SecurityHttpTest`, `ContainerAccessTest`, `BusyEndpointTest`, `NamesTest`, `PeopleTest`, helpers `CloudflareTokens` and `BrowserlessContextConfiguration` (see `../../../../../test/java/io/github/comdotlinux/AGENTS.md`). A change to the filter needs a test for every branch of its rule list. Run `./gradlew test` from `web/`.

### Common Patterns
- Filter order: `BusyEndpoint` (-102), `CloudflareAccessFilter` (-101), Spring Security (-100).
- Properties are read with `@Value`; secrets come from environment variables, never from `application.properties`.

## Dependencies
### Internal
- `stouch.ControllerSession` and `stouch.EditLock` (`BusyEndpoint`); `Names` and `CloudflareAccessFilter` (`LAN_USER`, `Login`) are used by `stouch.ui.ScreenView`.

### External
- Spring Boot 4.2 (web, security, `oauth2-jose`/Nimbus), Vaadin 25.3 (`@Push`, `@PWA`, Aura, Vaadin security configurer), JDK `HttpClient`, Cloudflare Access and the names Worker (`cloudflare/names-worker/`).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
