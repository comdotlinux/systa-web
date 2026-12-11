<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# java

## Purpose
Root of the app's test code: JUnit 5 with AssertJ, Spring Boot test, Mockito and Vaadin browserless. One folder per package root of `web/src/main/java`.

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `de/freaklamarsch/systarest/` | Tests of SystaPi's S-Touch core classes (see `de/freaklamarsch/systarest/AGENTS.md`) |
| `io/github/comdotlinux/` | Tests of the app: Access filter, security chain, servlet container, busy endpoint, names client; the controller side and the views below it (see `io/github/comdotlinux/AGENTS.md`) |

Fixtures in `web/src/test/resources/`, loaded from the classpath:
- `de/freaklamarsch/systarest/tests/s-touch-test-communication.h` and `s-touch-test-search-connect-disconnect.h`: upstream's recorded S-Touch packet dumps, for `FakeSTouchTest`.
- `io/github/comdotlinux/stouch/open-meteo.json`: a recorded Open-Meteo answer, for `WeatherTest` only.

All other recorded data (screen texts, service frames) is inlined in the test classes. Do not add fixture files without the owner asking.

## For AI Agents
### Working In This Directory
- Run from `web/` with the wrapper: `./gradlew test` for the suite, `./gradlew test --tests 'io.github.comdotlinux.stouch.MenuTourTest'` for one class. The full build is `./gradlew build`.
- Tests expect `web/` as the working directory: `CloudflareAccessFilterTest` lists `src/main/resources/META-INF/resources/icons`.
- Never `cd` into `web/src`: tools that follow the working directory write state there.

### Testing Requirements
- No test may reach the real controller, Open-Meteo, Cloudflare, the names Worker or Grafana. The tests use mocks (`@MockitoBean`, a mocked `HttpClient`), recording stand-ins, a session that is never started, or a fake controller on loopback.
- Done means the full build has 0 failures, every run. Never `@Disabled`, skip or weaken a test to get green.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
