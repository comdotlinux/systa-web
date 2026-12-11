<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# comdotlinux

## Purpose
The app's entry point and its access control. Cloudflare Access (tunnel on the Pi) logs people in; `CloudflareAccessFilter` verifies the Access JWT itself and decides on every request who the caller is (viewer, admin after elevation, home-LAN viewer, or refused). Spring Security and Vaadin only check that someone was let in. This package also greets people by name, serves the static sign-in page and answers the deploy timer's idle check.

## Key Files
| File | Description |
|------|-------------|
| `Application.java` | `@SpringBootApplication`, `@EnableScheduling`, `@Push(WEBSOCKET_XHR)` (clicks go as XHR so each carries the Cloudflare JWT), `@PWA`, viewport, Aura stylesheet and `styles.css`. Caps Atmosphere's push threads (10 + 10) through servlet init parameters, and applies the stored dark scheme before first paint in `configurePage` |
| `SecurityConfig.java` | `JwtDecoder` for the team's Access certs (keys fetched on the first JWT, so the home LAN works without internet), validator for issuer, exp/nbf and our AUDs (`systa.access.aud`, `systa.access.admin-aud`); registers the filter at order -101; the Spring Security chain (identity from the filter's request attribute, `/anmelden` and `/login` permitted, everything else authenticated through Vaadin's security setup). Profile `dev` gives loopback requests without a JWT the roles in `systa.dev-roles` and refuses to start unless `server.address` is loopback |
| `CloudflareAccessFilter.java` | Per-request identity, before Spring Security, fail closed. Valid JWT from cloudflared: USER, plus ADMIN while the HTTP session holds an elevation (15 min) set by a GET on `/elevate`, `/elevate/{apple,google,email}` with an admin app's JWT. No JWT from `systa.lan-cidr`: user `lan`, view only, never admin. PWA files and the sign-in page: no identity. Invalid JWT 401, a JWT not sent by cloudflared 403. Identity lives in a request attribute, never the HTTP session (push websocket frames carry none, so the edit lock refuses them). `Login` (details) is for display only |
| `Names.java` | Names for the greeting, read and written through the names Worker with an Access service token (3 s timeout, cache 10 min, retry after 1 min on failure; off unless URL, client id and secret are all set; a failure only logs a warning). Names are one short line (`MAX` 40), control and format characters rejected |
| `SignInPage.java` | Serves `anmelden.html` at `/anmelden` and `/login` (public) and, with admin links, at `/admin` |
| `BusyEndpoint.java` | `GET /internal/busy` answers `busy` or `idle` for `deploy/pi/systa-deploy.sh`. Local callers only (no `Cf-*`, `X-Forwarded-*`, `Forwarded` headers, loopback host), everyone else 404. Runs before the filter and Spring Security |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `stouch/` | Everything about the controller and its page (see `stouch/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Security is fail closed. A new public path needs three things together: a pass in `CloudflareAccessFilter`, a permit in `SecurityConfig`, and, outside the repo, an Access bypass destination plus the tunnel's ingress path (`cloudflare/login-page/redirect-rule.md`).
- Never set `server.forward-headers-strategy`: the LAN rule trusts the TCP peer address, and forwarded headers would let a client claim another one.
- Never add an HTTP path that reaches the controller or sends a tap without the edit lock (the lock requires ROLE_ADMIN).
- Never log or print the JWT, the names service secret, AUD values beyond what exists, or `DeviceTouchDeviceInfo.password`. Do not write people's names or emails into code or docs.
- `Names` must never break the page: Cloudflare failing gives a warning and no name.
- New files: `// SPDX-License-Identifier: GPL-3.0-or-later`.

### Testing Requirements
- Tests: `CloudflareAccessFilterTest`, `SecurityHttpTest`, `ContainerAccessTest`, `BusyEndpointTest`, `NamesTest`, helper `CloudflareTokens` (see `../../../../../test/java/io/github/comdotlinux/AGENTS.md`). A change to the filter needs a test for every branch of its rule list. Run `./gradlew test` from `web/`.

### Common Patterns
- Filter order: `BusyEndpoint` (-102), `CloudflareAccessFilter` (-101), Spring Security (-100).
- Properties are read with `@Value`; secrets come from environment variables, never from `application.properties`.

## Dependencies
### Internal
- `stouch.ControllerSession` and `stouch.EditLock` (`BusyEndpoint`), `Names` and `CloudflareAccessFilter` (used by `stouch.ui.ScreenView`).

### External
- Spring Boot 4.2 (web, security, `oauth2-jose`/Nimbus), Vaadin 25.3 (`@Push`, `@PWA`, Aura), Cloudflare Access and the names Worker (`cloudflare/names-worker/`).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
