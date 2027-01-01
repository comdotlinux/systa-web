<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# comdotlinux

## Purpose
Tests of the app's package `io.github.comdotlinux`: who gets in (Cloudflare Access filter, Spring Security chain, admin elevation, dev profile), the busy endpoint for the deploy script, the names Worker client, the sign-in pages and the running servlet container. Also the two test configurations every Spring test context picks up.

## Key Files
| File | Description |
|------|-------------|
| `CloudflareTokens.java` | Test `@Configuration`: signs JWTs as Access does with an RSA key made per run (`viewer`, `admin`, the three admin sign-in apps in `ADMIN_BY_PATH`, a forger key), and its `@Primary` decoder replaces the production one in every Spring test, so no test fetches Cloudflare's keys |
| `LocalLook.java` | Not a test: a `main` for `./gradlew bootTestRun` that starts the real app on the laptop with `CloudflareTokens`' keys and a filter that adds the JWT cloudflared would send (command in `web/AGENTS.md`). Loopback only. Its nested `Cloudflared` has no annotation on purpose: a component scan must never bring it into a test's context, where every request would be logged in |
| `BrowserlessContextConfiguration.java` | The shared browserless application context, `@Bean @Lazy`: each one registers a JVM-wide signal environment and the newest gets every effect, so an eager bean in the contexts of `SecurityHttpTest` and `ContainerAccessTest` took the views' effects |
| `CloudflareAccessFilterTest.java` | The filter alone, no Spring: viewer JWT; other app, issuer, key or expiry refused; provider name cleaned and cut; home LAN view only and any JWT from it 403; JWT only from this host or loopback; dev profile; `/elevate` and the admin sign-in paths; elevation per email and expiry; `/icons` holds only PWA icons |
| `SecurityHttpTest.java` | `@SpringBootTest`: the filter, then Spring Security's chain, then a recording stand-in for the Vaadin servlet. LAN view only, 403 from elsewhere, public PWA and sign-in paths, elevation through the chain, nothing but the flag in the HTTP session |
| `ContainerAccessTest.java` | `@SpringBootTest` on a random port, real HTTP on loopback: no actuator endpoint and no OTLP registry, Atmosphere push threads capped at 10, sign-in and admin sign-in pages, the sign-in page ending a held session while `/admin` keeps it, busy endpoint, loopback needs a JWT |
| `SignInPageTest.java` | Plain unit test: the sign-in page still answers 200 when another request of the same browser ended the session a moment before (two tabs) |
| `BusyEndpointTest.java` | `BusyEndpoint` with a mocked session: `idle` or `busy` (reading, countdown, retry, lock held), never who; 404 for other addresses, anything cloudflared adds, a public host name or POST |
| `PeopleTest.java` | The `/people` client: who may call, the forwarded JWT, the limits on a stalled answer (a loopback server), one change at a time, what is logged; the rest against a mocked `HttpClient` |
| `NamesTest.java` | The names Worker client against a mocked `HttpClient`: off unless URL, client id and secret are set, lower-case email, service token headers, cache, save, name validation |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `stouch/` | Controller session, menu tour, live values and frames, lock, values, weather, OTLP export; `ui/` below it (see `stouch/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- A change to who may see or operate anything needs a test here: `CloudflareAccessFilterTest` for the rule, `SecurityHttpTest` or `ContainerAccessTest` for the wiring.
- Tokens come from `CloudflareTokens`. Never put a real token, client secret or private key in a test.
- Use example addresses (`example.com`) for people in tests, never real ones.

### Testing Requirements
- No test calls Cloudflare or the names Worker: `NamesTest` mocks the HTTP client, the rest use `CloudflareTokens`.
- The Spring tests here replace `ControllerSession`, `Weather` and `LiveValues` with `@MockitoBean`, so no worker starts and nothing reaches the controller or Open-Meteo. Keep all three mocked in a new Spring test.
- Keep the browserless bean `@Lazy`. The cross-window failures it fixed showed only in some class orders; JUnit's random class order reproduced them.
- Done means the full build has 0 failures; never `@Disabled`.

### Common Patterns
- Test names are sentences with underscores (`an_expired_jwt_is_refused`).
- Plain unit tests build the class by hand with Spring's mock servlet objects (`MockHttpServletRequest`, `MockFilterChain`).

## Dependencies
### Internal
- `CloudflareAccessFilter`, `SecurityConfig`, `BusyEndpoint`, `Names`, `SignInPage`, `Application` in `web/src/main/java/io/github/comdotlinux/`.

### External
- JUnit 5, AssertJ, Spring Boot test, Spring Security, Nimbus JOSE, Mockito, Vaadin browserless.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
