<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# java

## Purpose
Root of the app's test code (JUnit 5, Spring Boot test, Mockito, Vaadin browserless). One folder per package root of `web/src/main/java`.

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `de/freaklamarsch/systarest/` | Tests of SystaPi's S-Touch core classes (see `de/freaklamarsch/systarest/AGENTS.md`) |
| `io/github/comdotlinux/` | Tests of the app: security, Access filter, names, sign-in page, container, export (see `io/github/comdotlinux/AGENTS.md`) |

Fixtures live in `web/src/test/resources/` (recorded packet dumps for the upstream tests, a recorded Open-Meteo answer). Do not add files there without the owner asking.

## For AI Agents
### Working In This Directory
- Run from `web/`: `./gradlew test`; the full build is `./gradlew build`.
- Never `cd` into `web/src`: tools that follow the working directory write state there.

### Testing Requirements
- No test may ever reach the real controller, Open-Meteo, Cloudflare or Grafana. Use a mock or a fake on localhost.
- Done means the full build has 0 failures. Never `@Disabled`, skip or weaken a test to get green.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
