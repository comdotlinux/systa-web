<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# comdotlinux

## Purpose
Tests of the app's package `io.github.comdotlinux`: who gets in (Cloudflare Access filter, Spring Security chain, admin elevation), the names client, the busy endpoint, the sign-in pages and the running servlet container. The controller session is always a mock or never started here.

## Key Files
| File | Description |
|------|-------------|
| `CloudflareTokens.java` | Test `@Configuration`: signs JWTs as Access does with a key made per run, and replaces the production decoder in every Spring test, so no test fetches Cloudflare's keys |
| `BrowserlessContextConfiguration.java` | The shared browserless application context, `@Bean @Lazy` on purpose: every Spring test context that creates one registers a JVM-wide signal environment and the newest gets every effect |
| `CloudflareAccessFilterTest.java` | Unit test of the filter: viewer JWT, wrong audience, issuer, key or expiry refused, provider name, home LAN is no login, JWT accepted only from this host or loopback |
| `SecurityHttpTest.java` | `@SpringBootTest`: filter then Spring Security chain then a recording stand-in for the Vaadin servlet; LAN view only, 403 from elsewhere, public PWA and sign-in paths, `/elevate` and admin sign-in apps |
| `ContainerAccessTest.java` | `@SpringBootTest` on a random port, real filter order on loopback: no actuator endpoint, push thread caps, sign-in pages, busy endpoint, JWT rules |
| `BusyEndpointTest.java` | `/internal/busy` answers `busy` or `idle` to loopback only, never says who has control, GET only |
| `NamesTest.java` | The names Worker client against a mocked HTTP client: off unless configured, lookup, cache, save, name validation |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `stouch/` | Controller session, menu tour, live values, lock, values (see `stouch/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- A change to who may see or operate anything needs a test here first: `CloudflareAccessFilterTest` for the rule, `SecurityHttpTest` or `ContainerAccessTest` for the wiring.
- Tokens come from `CloudflareTokens`. Never put a real token, team domain secret or key in a test.

### Testing Requirements
- No test calls Cloudflare or the names Worker. `NamesTest` mocks the HTTP client.
- Spring test contexts here must not take the views' effects: keep the browserless bean `@Lazy`. Run with JUnit's random class order when touching context setup (test order caused earlier cross-window failures).
- Done means the full build has 0 failures; never `@Disabled`.

### Common Patterns
- Test names are sentences with underscores (`an_expired_jwt_is_refused`).
- `@MockitoBean ControllerSession` in Spring tests so the worker never starts.

## Dependencies
### Internal
- `io.github.comdotlinux` main classes (`CloudflareAccessFilter`, `SecurityConfig`, `Names`, `BusyEndpoint`, `SignInPage`).

### External
- Spring Boot test, Mockito, JUnit 5, Vaadin browserless.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
