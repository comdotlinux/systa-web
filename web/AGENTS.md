<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# web

## Purpose
The Gradle project of the app: a Vaadin 25.3 + Spring Boot 4.2 + Java 25 web page that replaces the Paradigma S-Touch app. Everyone with access views the controller's values live; one admin at a time holds the edit lock, and only that person's taps reach the controller. The app embeds SystaPi's S-Touch core in the same JVM and keeps the controller's single S-Touch session itself. Built with Gradle 9.9.3 (Kotlin DSL, version catalog).

## Key Files
| File | Description |
|------|-------------|
| `build.gradle.kts` | Plugins (Spring Boot, dependency management, Vaadin, optional GraalVM native via `-Pnative`), Java 25 toolchain, only free Vaadin components (`vaadin-core`, GPL-3.0 fit), `vaadin-dev` only on the bootRun and test classpaths, plain `jar` task disabled (executable jar only), `processResources` excludes `**/.omc/**`, `vaadinBuildFrontend` takes `src/main/resources/META-INF/resources` as input (stale `styles.css.br/.gz` otherwise) |
| `settings.gradle.kts` | Root project name `systa-web` |
| `gradle/libs.versions.toml` | Version catalog: Spring Boot, Vaadin BOM, plugins, test libraries; most library versions come from the Spring Boot and Vaadin BOMs |
| `gradle/wrapper/`, `gradlew`, `gradlew.bat` | Gradle wrapper (9.9.3, checksum-pinned) |
| `Dockerfile` | JVM fallback image; build from the repo root: `docker build -f web/Dockerfile .` (Gradle `bootJar` in the image, layered jar) |
| `Dockerfile.pi` | Runtime-only arm64 image for the Raspberry Pi: Temurin 25 JRE, one `COPY` per Spring Boot layer, uid 10001, same JVM flags as the systemd unit. Built by `scripts/pi-deploy-image.sh` and CI from extracted layers, not from this directory |
| `.dockerignore`, `Dockerfile.dockerignore` | Build context filters for the two Docker builds |
| `README.md` | Short stub (run, test, native image); the project's real docs are the root `AGENTS.md` and `../docs/` |
| `.gitignore` | Ignores build output, IDE files and Vaadin's generated frontend files (`dev-values.json` is ignored by the repo's own rules) |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `src/main/java/` | Application code (see `src/main/java/AGENTS.md`) |
| `src/test/java/` | Tests (see `src/test/java/AGENTS.md`) |
| `src/main/resources/` | Runtime resources, table below |
| `src/test/resources/` | Test fixtures, table below |
| `src/icon/` | `icon.svg`, the source of the PWA icon |
| `gradle/` | Version catalog and wrapper |

### `src/main/resources/`
Packaged into the jar. Never put scratch files, logs or recordings here.

| Path | Description |
|------|-------------|
| `application.properties` | Server bind (`SERVER_ADDRESS`, default loopback), Cloudflare Access settings (`systa.access.*`, `systa.lan-cidr`, `systa.dev-roles`), names Worker (`systa.names.*`, off unless all three env vars are set), Vaadin heartbeat 30 s and session timeout 2 m (a closed tab frees the controller), virtual threads, OTLP metrics export (off by default, only `systa.*` and a few JVM meters, no actuator endpoints). No secrets belong here |
| `vaadin-featureflags.properties` | Vaadin experimental flag: tooltips on disabled buttons |
| `vaadin-i18n/translations.properties` | German, the default language |
| `vaadin-i18n/translations_de.properties`, `translations_en.properties` | Explicit German and English; keep all three files at the same keys |
| `anmelden.html` | Static sign-in page served by `SignInPage` at `/anmelden`, `/login`, and in admin mode at `/admin`. No Vaadin. Keeps the `Vaadin-Refresh` comment token (the client reloads on it) |
| `META-INF/resources/styles.css` | The app's stylesheet and palette (loaded by `@StyleSheet` in `Application`) |
| `META-INF/resources/icons/icon.png`, `images/sun.svg`, `images/moon.svg` | PWA icon and theme switch icons |
| `META-INF/native-image/io.github.comdotlinux/systa-web-charsets/native-image.properties` | GraalVM `-H:+AddAllCharsets`, because `STouchProtocol` decodes controller text as windows-1252. Own directory: Spring AOT overwrites `.../systa-web/native-image.properties` |

### `src/test/resources/`
| Path | Description |
|------|-------------|
| `de/freaklamarsch/systarest/tests/s-touch-test-communication.h`, `s-touch-test-search-connect-disconnect.h` | Recorded S-Touch packet dumps, loaded from the classpath by the upstream `FakeSTouchTest` |
| `io/github/comdotlinux/stouch/open-meteo.json` | Weather response fixture for `WeatherTest` and the UI page object `HeatingPage` |

## For AI Agents
### Working In This Directory
- Read the root `AGENTS.md` first. It is the source of truth.
- Every tap changes the real heating for the whole house: ask before sending any. While connected, the official app is locked out: disconnect when done. Never run the app, Gradle or ssh unless the user asked for it.
- Never call `/stouchrest/findsystacomfort`; never log or print `DeviceTouchDeviceInfo.password` or the UDP password.
- Run agent tools from `web/` or the repo root, never `cd` into `src/`: tools write `.omc/` state into the working directory and it ended up in the jar once.
- Run the app with: `STOUCH_TARGET_IP=192.168.10.100 SERVER_PORT=8095 ./gradlew bootRun --args='--vaadin.launch-browser=false --stouch.values-file=dev-values.json'`. Ports 8080, 8081, 8090 are taken on the dev laptop. Stop it with `kill -TERM <pid>` so `@PreDestroy` disconnects. Never run two instances.
- Deploy goes through CI and the Pi (the root `AGENTS.md`, `../deploy/pi/`); the owner approves publishing.
- Do not delete files; build output (`build/`, `.gradle/`) is gitignored.

### Testing Requirements
- `./gradlew test` must pass with 0 failures, every run.
- Tests mock the controller (`@MockitoBean ControllerSession` or a fake controller on localhost); none may reach the real one.
- `./gradlew build` makes the production jar in `build/libs/` (Vaadin production bundle).

### Common Patterns
- Add a dependency through `gradle/libs.versions.toml`; leave versions to the BOMs when they manage them.
- A new UI string goes into all three translation files.
- New Java files start with `// SPDX-License-Identifier: GPL-3.0-or-later`.

## Dependencies
### Internal
- `../deploy/pi/` (Pi compose file and deploy script), `../scripts/pi-deploy-image.sh`, `../.github/workflows/ci.yml` (build, image scan, publish), `../cloudflare/` (names Worker, login page rules).

### External
- Vaadin 25.3 (`vaadin-core`, Spring Boot starter, Hilla starter, browserless test), Spring Boot 4.2 (security, `oauth2-jose` for the Access JWT, Micrometer metrics, OTLP registry), `jakarta.json-api` (needed by the embedded SystaPi core), JUnit Platform, `opentelemetry-proto` (test only, decodes the pushed metrics).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
