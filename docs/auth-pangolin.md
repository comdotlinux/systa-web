Superseded by docs/auth-cloudflare.md (2026-12-06)

# Auth: Pangolin in front, admins operate, everyone else views

Status: design only, nothing implemented. Updated the same day: the home LAN gets access without login (view only by default). Researched 2026-12-06 against Pangolin 1.27.2 (latest tag; 1.28.0-rc.0 exists), Badger `main`, Spring Security 7.1.3 sources and Vaadin 25.3.7 javadoc/docs.
Marks: **[verified]** = read in source or official docs, with the source linked at the end. **[unverified]** = inferred or from memory; check before relying on it.

## Recommendation: Option A (trust Pangolin's identity headers)

Pangolin already does the login (its own users, or authentik through OIDC) and adds the identity to every request it lets through. The app only has to read two headers and map one role. That is the smallest change. It also means one login for the residents, and Pangolin stays the only place where people are added or removed.

Option B (the app as its own OIDC client) is worse here:

- Pangolin itself is not an OIDC provider. Its docs only describe it as an OIDC *client* of other IdPs **[verified: no such page in docs.pangolin.net/llms.txt; the OIDC page is about adding an IdP]**. So the app would have to log in against authentik directly.
- Residents would log in twice: Pangolin SSO first (the resource is still behind Pangolin), then the app's OIDC redirect.
- People and roles would then live in authentik *and* Pangolin. That breaks goal 1 ("people are added/removed in Pangolin").
- It needs a client secret on the Pi, a callback URL through the tunnel, and token refresh. All of that only to learn something Pangolin already forwards.

Option B would only matter if the app were ever reachable without Pangolin. The topology below rules that out.

## What Pangolin does (facts)

- **Users:** internal users (invite link, username/password) or IdP users from a configured OAuth2/OIDC IdP. Pangolin names authentik as a supported IdP. Auto-provisioning can map IdP claims to Pangolin roles with JMESPath, e.g. `contains(groups, 'admin') && 'Admin' || 'Member'`, "evaluated against the token from the identity provider on each login" **[verified, docs]**.
- **Roles:** custom roles per org. **One role per user in the Community Edition.** Several roles per user need Pangolin Cloud or self-hosted Enterprise Edition (added in 1.17, 2026-04-03) **[verified, docs + release notes]**.
- **Resource access:** a public HTTP resource uses Pangolin (platform) SSO by default. Under "Users and Roles" you pick the roles and users that may open it. A user passes if one of their roles or the user itself is granted on the resource **[verified, `verifySession.ts` 1.27.2]**. Other methods (PIN, password, email OTP, share links) give no or partial identity, so don't enable them on this resource.
- **Forwarded headers:** Badger (Pangolin's Traefik middleware) adds these on every request it lets through **[verified, `badger/main.go`]**:

  | Header | Value |
  |---|---|
  | `Remote-User` | Pangolin username (for IdP users: the IdP identifier, often `sub` or the email) |
  | `Remote-Email` | email |
  | `Remote-Name` | display name |
  | `Remote-Role` | **all the user's org role names joined by `", "`**, e.g. `Heating Admin` or (EE) `Heating Admin, Member` **[verified, `verifySession.ts`: `userOrgRoles.map(r => r.roleName).join(", ")`]** |
  | `Remote-User-Id` | internal user id |

- **Spoofing:** Badger **deletes** client-supplied `Remote-User`, `Remote-Email`, `Remote-Name`, `Remote-Role`, `Remote-User-Id` before it adds its own **[verified, `badger/main.go` lines ~323-328]**. So, through Pangolin, a client cannot forge them. Only a request that reaches the app *without* Pangolin can.
- **Bypass rules:** a "Bypass Auth" rule lets matching requests in without login. Those requests carry **no** identity headers: Badger deletes them first and has no user to add **[verified for the header deletion order; that bypass returns "valid without user" is inferred]**. Avoid bypass rules except the PWA paths (see open questions).
- **Sessions:** the resource session lasts 30 days by default (`server.resource_session_length_hours`). It is tied to the dashboard session: logging out of the Pangolin dashboard ends the resource sessions. There is no per-resource logout URL **[verified, docs]**. Revoking a session doesn't remove access; you remove the user or role from the resource for that **[verified]**.
- **Newt:** a user-space WireGuard client plus TCP/UDP proxy. It connects *out* to Pangolin (HTTP + websocket + WireGuard to Gerbil) and relays tunnel traffic to the configured targets through "local low level TCP and UDP proxies" **[verified, newt README]**. It needs no inbound port **[inferred from the outbound-only design; the docs don't list ports]**. A target `127.0.0.1:8095` is therefore dialed from the Pi itself **[inferred from the README; verify live]**.

## Topology (the security boundary)

```mermaid
flowchart TB
    B["Browser"]
    P["Pangolin<br/>Traefik + Badger: SSO, strips + sets Remote-*"]
    subgraph PI["Pi"]
        N["newt (systemd)"]
        A["systa-web, 127.0.0.1:8095<br/>Spring Security reads Remote-*"]
    end

    B -- HTTPS --> P
    P -- "WireGuard between Gerbil and Newt,<br/>opened outbound by the Pi" --> N
    N -- TCP --> A
```

- **The rule: trust the `Remote-*` headers only on connections from 127.0.0.1**, which is Newt on the Pi itself. Never trust them from anywhere else. Otherwise anyone on the home WiFi can send `Remote-Role: Heating Admin` straight to port 8095 and operate the heating.
- Newt runs on the Pi, so Pangolin traffic always arrives from loopback. A shared-secret header is then not needed. Skipped; see open questions.
- Anyone with a shell on the Pi can still forge headers against localhost. That is acceptable for a house Pi you administer.

### LAN access without login (added on request)

The home LAN keeps working without any login: `http://192.168.0.108:8095` opens the page directly.

- **LAN visitors get view only (`ROLE_USER`) by default.** Their `Remote-*` headers are ignored, so nobody on the LAN can make themselves admin. Operating the heating needs a Pangolin admin login, even at home.
- If you also want LAN visitors to operate, set `systa.lan-roles=USER,ADMIN`. That brings back today's state: anyone on the home WiFi, guests included, can change the heating. See open questions.
- **Listening:**
  - the app must listen on the LAN IP *and* on loopback for Newt. Spring Boot binds one address, so set `SERVER_ADDRESS=0.0.0.0` in the unit (today `192.168.0.108`).
  - The address check then decides who is who: `127.0.0.1` gets the Pangolin headers, `systa.lan-cidr` (default `192.168.0.0/24`) gets the LAN roles, everyone else gets nothing (403).
  - That also covers the wavlink side (`wlan1`, 192.168.10.x), which then gets nothing.
- **Why the source address is trustworthy here:**
  - Linux drops packets with a 127.0.0.0/8 source that arrive on a non-loopback interface (`route_localnet=0`, the default) **[unverified on the Pi, standard kernel behaviour]**.
  - LAN addresses can be faked only by someone already on the LAN, who gets view-only anyway.
- **Never set `server.forward-headers-strategy`** (keep Boot's default, none). With `native`, Tomcat's `RemoteIpValve` would take the client address from `X-Forwarded-For`. Its default trusted proxies include 192.168.0.0/16 and 127.0.0.0/8 **[unverified, Tomcat default from memory]**. A LAN client could then claim to be 127.0.0.1, or Pangolin's `X-Forwarded-For` would turn Newt's loopback connection into a "LAN" or "nobody" address.
- **Session switch:** the same browser can come in by the LAN URL and by the Pangolin URL. These are different hosts with different cookies, so they get separate sessions. No mix-up.

## Pangolin settings, step by step

Labels are from the docs where they exist. Exact button names vary by version: **[unverified]** where marked.

1. **Site for the Pi.** In your org: Sites → add a site of type Newt (Pangolin Site). Copy the ID, secret and endpoint it shows.
2. **Newt on the Pi** (`ssh rpi0h`), as a systemd service as in the docs:
   - install: `curl -fsSL https://static.pangolin.net/get-newt.sh | bash` (or download the arm64 binary from the GitHub releases), confirm `/usr/local/bin/newt`
   - `/etc/newt/newt.env` with `NEWT_ID=…`, `NEWT_SECRET=…`, `PANGOLIN_ENDPOINT=https://<your pangolin>`; `chmod 600`
   - unit `/etc/systemd/system/newt.service` with `EnvironmentFile=/etc/newt/newt.env`, `ExecStart=/usr/local/bin/newt`; `systemctl enable --now newt`
   - Newt uses the Pi's default route (`wlan0`, home WiFi), not the wavlink dongle (`never-default yes`). Nothing to change there **[unverified, check `newt` connects]**.
3. **Roles** (Organization → Roles **[unverified menu path]**). Create:
   - `Heating Admin`: may operate the heating.
   - `Heating`: view only. (Or reuse the default member role; any role that is granted on the resource works for viewers.)
   - Community Edition: each person gets exactly **one** role. If someone also needs another role for other resources, that conflicts; see open questions.
   - Don't use Pangolin's own org-admin role as "heating admin" unless those people should also administer Pangolin. The app accepts a list of admin role names, so you can include it deliberately (`systa.admin-roles=Heating Admin,Admin`).
4. **Users.** Invite internal users, or add authentik users (username = the IdP identifier Pangolin uses, often `sub` or email, or "No policies matched" appears). With authentik auto-provisioning, map the authentik group to the role, e.g. raw expression `contains(groups, 'heating-admins') && 'Heating Admin' || 'Heating'`. To remove a person: remove them from the org (or take the role off the resource). Their next request is refused by Badger.
5. **Resource.** Resources → add a public HTTP resource, e.g. `heizung.<your domain>`, site = the Pi's site, target method `http`, host `127.0.0.1`, port `8095` **[field names unverified]**.
6. **Authentication of the resource:** keep Platform SSO on. Under Users and Roles, grant **both** `Heating Admin` and `Heating`. Leave PIN, password, email OTP, share links and header auth **off**: they give no `Remote-Role`, and the app would show them a 403.
7. **Rules:** none. Exception: see "PWA" in the open questions.
8. **Websocket:** nothing to set. Traefik proxies websocket upgrades, and Badger checks the upgrade request like any other **[unverified live; Vaadin's default push is WEBSOCKET_XHR, so clicks are XHR POSTs anyway]**.

## Spring Security config sketch

Dependency (`gradle/libs.versions.toml` + `build.gradle.kts`), version from the Spring Boot BOM:

```toml
spring-boot-starter-security = { module = "org.springframework.boot:spring-boot-starter-security" }
```
```kotlin
implementation(libs.spring.boot.starter.security)
```

`web/src/main/java/io/github/comdotlinux/SecurityConfig.java`:

```java
package io.github.comdotlinux;

import static com.vaadin.flow.spring.security.VaadinSecurityConfigurer.vaadin;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer.AuthorizedUrl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationProvider;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedGrantedAuthoritiesUserDetailsService;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedGrantedAuthoritiesWebAuthenticationDetails;
import org.springframework.security.web.authentication.preauth.RequestHeaderAuthenticationFilter;

/**
 * Pangolin logs people in and forwards who they are; the app only maps the role. The headers are trusted only on
 * connections from 127.0.0.1 (Newt on this Pi); the home LAN gets fixed roles without login, everyone else nothing.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    static final String USER = "Remote-User";
    static final String ROLES = "Remote-Role"; // Pangolin joins all role names with ", "
    static final String LAN_USER = "lan";

    @Value("${systa.admin-roles:Heating Admin}")
    Set<String> adminRoles;
    @Value("${systa.lan-roles:USER}")
    String[] lanRoles;
    @Value("${systa.lan-cidr:192.168.0.0/24}")
    String lanCidr;

    @Bean
    PreAuthenticatedAuthenticationProvider pangolinUsers() {
        var provider = new PreAuthenticatedAuthenticationProvider();
        provider.setPreAuthenticatedUserDetailsService(new PreAuthenticatedGrantedAuthoritiesUserDetailsService());
        return provider;
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, PreAuthenticatedAuthenticationProvider pangolinUsers)
            throws Exception {
        var lan = new IpAddressMatcher(lanCidr);
        var filter = new RequestHeaderAuthenticationFilter() {
            // Remote-* only from Newt on this Pi; a LAN client's own Remote-* headers are ignored
            @Override
            protected Object getPreAuthenticatedPrincipal(HttpServletRequest request) {
                return viaNewt(request) ? super.getPreAuthenticatedPrincipal(request)
                        : lan.matches(request) ? LAN_USER : null;
            }

            // a role changed in Pangolin applies on the next request, not only in the next HTTP session
            @Override
            protected boolean principalChanged(HttpServletRequest request, Authentication current) {
                return super.principalChanged(request, current)
                        || !AuthorityUtils.authorityListToSet(authorities(request))
                                .equals(AuthorityUtils.authorityListToSet(current.getAuthorities()));
            }
        };
        filter.setPrincipalRequestHeader(USER);
        filter.setExceptionIfHeaderMissing(false); // no principal: anonymous, then denied below
        filter.setCheckForPrincipalChanges(true);
        filter.setAuthenticationDetailsSource(
                request -> new PreAuthenticatedGrantedAuthoritiesWebAuthenticationDetails(request, authorities(request)));
        filter.setAuthenticationManager(new ProviderManager(pangolinUsers));

        http.addFilter(filter);
        return http.with(vaadin(), vaadin -> vaadin.anyRequest(AuthorizedUrl::authenticated)).build();
    }

    private List<GrantedAuthority> authorities(HttpServletRequest request) {
        return viaNewt(request) ? authorities(request.getHeader(ROLES), adminRoles)
                : AuthorityUtils.createAuthorityList(Arrays.stream(lanRoles).map(r -> "ROLE_" + r).toArray(String[]::new));
    }

    /** Newt runs on this Pi, so Pangolin's requests come from loopback; nothing else may send Remote-* headers. */
    static boolean viaNewt(HttpServletRequest request) {
        return "127.0.0.1".equals(request.getRemoteAddr()) || "0:0:0:0:0:0:0:1".equals(request.getRemoteAddr());
    }

    /** Everyone Pangolin lets in may view; ADMIN only with one of the configured Pangolin roles. */
    static List<GrantedAuthority> authorities(String roleHeader, Set<String> adminRoles) {
        boolean admin = roleHeader != null
                && Arrays.stream(roleHeader.split(",")).map(String::trim).anyMatch(adminRoles::contains);
        return AuthorityUtils.createAuthorityList(admin ? new String[] {"ROLE_USER", "ROLE_ADMIN"} : new String[] {"ROLE_USER"});
    }
}
```

(Add `import org.springframework.security.web.util.matcher.IpAddressMatcher;`. Its `IpAddressMatcher(String)` constructor and `matches(HttpServletRequest)` exist in 7.1.3 **[verified, source]**. `getPreAuthenticatedPrincipal` is the protected method `RequestHeaderAuthenticationFilter` implements with `request.getHeader` **[verified, source]**.)

LAN visitors become the authenticated principal `lan`. `@PermitAll`, `AuthenticationContext` and the `EditLock` check then work the same for them as for Pangolin users. The single difference is that their roles come from `systa.lan-roles`, not from a header.

What I checked in the sources:

- `RequestHeaderAuthenticationFilter`, `PreAuthenticatedAuthenticationProvider`, `PreAuthenticatedGrantedAuthoritiesUserDetailsService`, `PreAuthenticatedGrantedAuthoritiesWebAuthenticationDetails` exist in `org.springframework.security.web.authentication.preauth` in 7.1.3.
- `setPrincipalRequestHeader`, `setExceptionIfHeaderMissing` (default `true`), `setCheckForPrincipalChanges`, and the overridable `protected boolean principalChanged(HttpServletRequest, Authentication)` exist.
- `AbstractPreAuthenticatedProcessingFilter` saves the context with `new HttpSessionSecurityContextRepository()` by default. So the authentication also lives in the HTTP session, where Vaadin's `VaadinAwareSecurityContextHolderStrategy` finds it outside the request.
- `VaadinSecurityConfigurer.vaadin()` and `anyRequest(Consumer<AuthorizedUrl>)` exist in 25.3.7.
- Per the 25.3 docs, `AuthenticationContext` is shared by the configurer and offers `hasRole`, `getPrincipalName`, `logout`.

**[unverified]**:

- That `http.addFilter(filter)` places it correctly. Spring Security knows `AbstractPreAuthenticatedProcessingFilter`'s position, so it should.
- What exactly an unauthenticated request gets back with no login view configured. Expected 403 (`Http403ForbiddenEntryPoint` is Spring's default for pre-auth); the test plan covers it.
- That Boot's generated in-memory user backs off because an `AuthenticationProvider` bean exists. Otherwise it only logs a generated password; harmless.
- The `@Value` binding of a comma-separated string to `Set<String>`. Boot's conversion does this; check that "Heating Admin" keeps its space.

Vaadin pieces:

- `ScreenView`: add `@PermitAll` (`jakarta.annotation.security.PermitAll`). Unannotated views are `@DenyAll` once `VaadinSecurityConfigurer` is active **[verified, docs]**.
- Push: unchanged. Default transport is `WEBSOCKET_XHR`: server-to-client over websocket, client-to-server (every click) as an XHR POST **[verified, docs]**. Every click therefore passes Badger and the Spring filter chain with fresh headers. Revoking someone in Pangolin stops their clicks at once, even with the page open.
- PWA/service worker/static resources: `VaadinSecurityConfigurer` permits framework internals and static resources by default (`getDefaultHttpSecurityPermitMatcher`, `getDefaultWebSecurityIgnoreMatcher`) **[verified, the methods exist; the exact path list (manifest.webmanifest, sw.js, offline page, icons) is unverified]**. With `anyRequest(authenticated)`, our own `styles.css` and `icons/*.svg` are served to logged-in users anyway.

## Enforcement in our code

The rule: **one check, on the thread of the caller, in `EditLock`**. Nothing else needs a new signature.

- `EditLock.acquire(who)` and `EditLock.renew(who)` refuse unless `who` is `ControllerSession.TOUR` or the current `SecurityContext` has `ROLE_ADMIN`:
  - `ControllerSession.tap(who, …)` already goes through `lock.renew(who)`. So taps are refused for non-admins without touching `tap`, and also for an admin who was downgraded in Pangolin while holding the lock.
  - The tour runs on the `stouch-session` worker thread with no security context. It uses `TOUR` and stays exempt. `TOUR` is a server constant that no browser can choose, because `who` is `ScreenView`'s server-side UUID.
  - `release` stays unchecked: detach can run on a session-expiry thread, and releasing never gives anyone power.
- `ControllerSession.readNow()` refuses non-admins with the same helper.
- The helper reads `SecurityContextHolder`. On UI event threads (XHR requests) the filter has just set it. Elsewhere Vaadin's session-aware strategy is installed after the singletons are created **[verified, docs]**.

```java
// EditLock
/** True if the current request's user may operate the heating (Pangolin role mapped to ADMIN in SecurityConfig). */
public static boolean callerIsAdmin() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
}

private static boolean mayHold(String who) {
    return ControllerSession.TOUR.equals(who) || callerIsAdmin(); // the tour runs on the worker, without a user
}
// acquire: after expire(): if (!mayHold(who)) return false;
// renew:   same first line
```

Why not have `ScreenView` pass an `isAdmin` flag: the flag would only be as good as every caller, and a new caller could pass `true`. The `SecurityContext` check sits in the one place every edit goes through, and it needs no signature change, so no caller or test changes.

### Code changes per file

| File | Change |
|---|---|
| `gradle/libs.versions.toml`, `web/build.gradle.kts` | add `spring-boot-starter-security` |
| `web/src/main/java/io/github/comdotlinux/SecurityConfig.java` | new, sketch above |
| `web/src/main/java/io/github/comdotlinux/stouch/EditLock.java` | `callerIsAdmin()`, `mayHold(who)` check in `acquire` and `renew` |
| `web/src/main/java/io/github/comdotlinux/stouch/ControllerSession.java` | `readNow()`: `if (!EditLock.callerIsAdmin() \|\| lock.holder().peek() != null) return false;` |
| `web/src/main/java/io/github/comdotlinux/stouch/ui/ScreenView.java` | `@PermitAll`; constructor takes `AuthenticationContext auth`, field `admin = auth.hasRole("ADMIN")`; `toggle.setVisible(admin)`, `readNow.setVisible(admin)`; for non-admins `lockInfo` shows `lock.view-only` instead of `lock.free`. The native screen (`panes`) needs nothing: it only shows while this tab holds the lock, and only admins can get it. Optional: name from `VaadinRequest.getCurrent().getHeader("Remote-Name")` and a logout `Anchor` to `systa.logout-url` (the Pangolin dashboard, where logging out ends the resource session) |
| `web/src/main/resources/vaadin-i18n/translations*.properties` (3 files) | `lock.view-only` (DE: "Nur Ansicht. Bedienen dürfen nur Admins.", EN: "View only. Only admins can operate the heating.") |
| `web/src/main/resources/application.properties` | `systa.admin-roles=Heating Admin`, `systa.lan-roles=USER`, `systa.lan-cidr=192.168.0.0/24`; update the `server.address` comment: headers are trusted from 127.0.0.1 only, so `0.0.0.0` is safe; never set `server.forward-headers-strategy` |
| `web/src/main/java/io/github/comdotlinux/DevIdentity.java` | new, `@Profile("dev")`, see below |
| Pi: `systa-web.service` | `SERVER_ADDRESS=0.0.0.0` (was `192.168.0.108`; loopback is needed for Newt); add `newt.service` |
| `web/Dockerfile` notes / `AGENTS.md` | Docker: `--network host -e SERVER_ADDRESS=0.0.0.0` is fine now (bridge networking would hide the client address, so not that); update "Auth" in the design section, the bootRun line (`--spring.profiles.active=dev`) and the status list |

Upstream SystaPi files: untouched.

### Read now: admin-only (recommendation)

"Read now" connects to the controller, locks the official app out for about a minute, and sends about 30 navigation taps to the real controller. Viewers already get a reading automatically when they open the page and one is due (every 15 min). A non-admin who keeps clicking it would keep the official app locked out. Make it admin-only: hidden in the UI, refused in `readNow()`.

## Local development without Pangolin

A `dev`-profile filter that adds the headers before Spring Security runs. It is active only with `--spring.profiles.active=dev`; the Pi unit and the Docker image never set that profile.

```java
@Configuration
@Profile("dev") // never in production: this makes every request an authenticated user
class DevIdentity {

    @Bean
    FilterRegistrationBean<OncePerRequestFilter> devIdentityHeaders(@Value("${systa.dev-role:Heating Admin}") String role) {
        var filter = new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {
                chain.doFilter(new HttpServletRequestWrapper(request) {
                    @Override
                    public String getHeader(String name) {
                        return switch (name) {
                            case SecurityConfig.USER -> "dev";
                            case SecurityConfig.ROLES -> role;
                            default -> super.getHeader(name);
                        };
                    }
                }, response);
            }
        };
        var registration = new FilterRegistrationBean<OncePerRequestFilter>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE); // before springSecurityFilterChain (-100)
        return registration;
    }
}
```

Run as admin: `… bootRun --args='--spring.profiles.active=dev --vaadin.launch-browser=false --stouch.values-file=dev-values.json'`. Run as viewer: add `--systa.dev-role=Heating`. The app still binds to 127.0.0.1, so the dev headers count as "via Newt". `RequestHeaderAuthenticationFilter` reads the header with `request.getHeader` **[verified, 7.1.3 source]**, so the wrapper is enough.

## Memory on the Pi (415 MB)

- Spring Security (core, web, config, crypto): a few MB of jars and a few hundred classes. Expect a few MB more metaspace and almost no heap. Nothing runs in the background; the filter is per request **[estimate, measure: `ps -o rss -C java` before/after]**.
- Newt (Go, user-space WireGuard): a separate process, roughly 15-30 MB RSS **[estimate, measure]**. With the swap-full history, check `free -m` after both run.
- Option B would add `spring-security-oauth2-client`, `-oauth2-jose` and `nimbus-jose-jwt` (a few MB of jars) plus token handling, for no gain here.

## Test plan

Nothing in these tests talks to the real controller (`ControllerSession` stays a Mockito mock in the view tests).

1. **Browserless context with credentials.** `BrowserlessContextConfiguration` returns `SpringBrowserlessApplicationContext.createSecured(applicationContext, Application.class)`, typed `SecuredBrowserlessApplicationContext<Authentication>` **[verified, 25.3 javadoc/docs: `newUser(String username, String... roles)` adds `ROLE_`, `newUser()` is anonymous, the auth is installed on the test thread and swapped per window]**.
2. **`BrowserlessStoryTest`:** `resident()` becomes an admin (`app.newUser("alice", "ADMIN")`), so all existing stories keep passing unchanged. Add `viewer()` = `app.newUser("bob", "USER")`.
3. **New view stories** (`ScreenViewTest` or a new `AdminOnlyTest`):
   - a viewer sees no Take control and no Read now button, and sees the "view only" text
   - a viewer's `tapScreen(160, 120)` never reaches `session.tap` with a lock (the real `EditLock` refuses), and shows "take control"
   - when an admin holds the lock, the viewer still sees the values and not the native screen
   - an admin takes control, taps, releases (the existing stories, now as admin)
   - an anonymous user (`app.newUser()`) cannot open the page (navigation access control rejects it)
4. **`EditLockTest`:** `@BeforeEach` sets `SecurityContextHolder` to `new TestingAuthenticationToken("a", null, "ROLE_ADMIN")`, `@AfterEach` clears it, so the existing tests keep passing. New tests:
   - a `ROLE_USER`-only caller can neither `acquire` nor `renew`
   - with no authentication at all, `acquire(ControllerSession.TOUR)` still works (the worker thread)
   - an admin who holds the lock and is downgraded can no longer `renew` (a downgraded admin's taps stop)
5. **`ControllerSession`** (plain unit test with a real `EditLock`, no connect): `readNow()` returns `false` for a `ROLE_USER` caller.
6. **`SecurityConfig.authorities`** unit test:
   - `null`, `""`, `"Heating"` give USER only
   - `"Heating Admin"` and `"Member, Heating Admin"` give USER+ADMIN
   - `"Heating Administrator"` gives USER only (exact match)
7. **HTTP layer** (one `@SpringBootTest` with MockMvc; in Boot 4 `@AutoConfigureMockMvc` moved to a separate test module, check which one before adding **[unverified]**):
   - set the remote address with `.with(r -> { r.setRemoteAddr(...); return r; })`
   - from `127.0.0.1`: without `Remote-User` 403; with `Remote-User` and no role 200 as USER; with `Remote-Role: Heating Admin` ADMIN
   - from `192.168.0.50`: 200 as `lan` with USER only, also when it sends `Remote-User` and `Remote-Role: Heating Admin` (the headers must be ignored)
   - from `192.168.10.20` (wavlink) or `10.0.0.1`: 403
   - these tests are what prove the address rule
8. **Live, after deploy** (read-only first; ask before any tap):
   - `http://192.168.0.108:8095/` from the laptop on the home WiFi shows the values with no control buttons
   - a viewer test with forged `Remote-User: x` and `Remote-Role: Heating Admin` headers from the LAN still shows no control buttons (use a browser header extension; curl only gets the bootstrap page)
   - through Pangolin, a viewer account sees the values and no control buttons
   - an admin account sees Take control
   - push updates keep arriving; the log shows no websocket fallback

## Open questions for you

1. ~~Pangolin edition~~ Decided: Enterprise (personal use), so a person can hold `Heating Admin` next to other roles; `Remote-Role` then lists them all, which `authorities()` already handles.
2. **Where Pangolin runs** (VPS or homelab box), and the hostname for the resource?
3. ~~authentik~~ Decided: Pangolin internal users, no authentik.
4. **Should Pangolin's own org-admin role also count as heating admin?** (Add it to `systa.admin-roles`.)
5. **Read now admin-only?** (Recommended above.)
6. **PWA install:** browsers fetch the web manifest *without* cookies unless `crossorigin="use-credentials"` is set **[unverified, MDN from memory]**. Behind SSO the manifest fetch would then be redirected to the login, and "install app" may fail. If you want the home-screen app, add Pangolin "Bypass Auth" path rules for `/manifest.webmanifest`, `/sw.js` and the PWA icons, and check that Vaadin permits them unauthenticated. Otherwise leave the PWA as a plain bookmark.
7. **LAN without login: view only, or also operate?** The design gives the LAN view only (`systa.lan-roles=USER`). `USER,ADMIN` lets anyone on the home WiFi, guests included, change the heating without logging in. Is the home WiFi only for residents? Is `192.168.0.0/24` the right range?
8. **Shared-secret header as a second lock:** Pangolin may support per-resource custom request headers **[unverified]**. With the loopback-only header rule I'd skip it.

## Sources

- Pangolin forwarded headers: https://docs.pangolin.net/manage/access-control/forwarded-headers
- Pangolin users and roles: https://docs.pangolin.net/manage/access-control/create-user
- Pangolin public resource auth: https://docs.pangolin.net/manage/resources/public/authentication
- Pangolin rules: https://docs.pangolin.net/manage/access-control/rules
- Pangolin resource sessions: https://docs.pangolin.net/manage/resources/public/resource-sessions
- Pangolin OIDC IdP / auto-provisioning: https://docs.pangolin.net/manage/identity-providers/openid-connect , https://docs.pangolin.net/manage/identity-providers/auto-provisioning
- Pangolin 1.17 release (multiple roles): https://pangolin.net/news/1-17-release
- Newt install / sites: https://docs.pangolin.net/manage/sites/install-newt , https://docs.pangolin.net/manage/sites/understanding-sites , https://github.com/fosrl/newt (README)
- Badger header handling: https://github.com/fosrl/badger/blob/main/main.go
- Pangolin role header value: https://github.com/fosrl/pangolin/blob/1.27.2/server/routers/badger/verifySession.ts
- Spring Security pre-auth filter: https://github.com/spring-projects/spring-security/blob/7.1.3/web/src/main/java/org/springframework/security/web/authentication/preauth/AbstractPreAuthenticatedProcessingFilter.java , RequestHeaderAuthenticationFilter javadoc (docs.spring.io/spring-security/reference/7.0/api)
- Vaadin 25.3: `flow/security/vaadin-security-configurer`, `flow/security/enabling-security`, `flow/advanced/server-push`, `flow/testing/browserless/spring-security`, `building-apps/testing/browserless/test-view-access`; javadoc for `VaadinSecurityConfigurer`, `AuthenticationContext`, `VaadinAwareSecurityContextHolderStrategy`, `SecuredBrowserlessApplicationContext`

## Decisions (2026-12-06)

- Pangolin edition: Enterprise, free for personal use (several roles per user possible).
- People and their roles are managed as Pangolin users (no authentik).
- ~~The app becomes reachable through Pangolin only~~ Superseded the same day: the home LAN keeps `http://192.168.0.108:8095` without login, view only by default (see "LAN access without login"). Pangolin traffic arrives through Newt on 127.0.0.1, the only source whose `Remote-*` headers are trusted.
- Accepted risk (2026-12-06): anyone with SSH or a shell on the Pi can reach 127.0.0.1:8095 (e.g. `ssh -L 8095:127.0.0.1:8095`) and forge `Remote-*` headers to become admin. The owner treats SSH access to the Pi as physical access and accepts this. Keep SSH logins on the Pi limited to the owner (key-only). Not needed: firewall owner rule, shared-secret header, verifying Pangolin's session cookie.
- Rejected (2026-12-06): Vaadin form login (`add-login`) that checks the username against Pangolin's Integration API. The API can say whether a user exists and which roles they have, but has no endpoint to verify a password, so the app would have to store passwords (a second user list) or post them to Pangolin's undocumented internal login route (breaks on updates, no 2FA or security keys, no IdP users). It would also need an org API key on the Pi, and a forged header with a real username would still pass. Pangolin has already checked the login when the `Remote-*` headers arrive, so the header design stays. Vaadin's `add-logout` still applies: logout redirects to Pangolin's logout.
