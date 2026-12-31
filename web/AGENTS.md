<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# web

## Purpose
The Gradle project of the app: a Vaadin 25.3 + Spring Boot 4.2 + Java 25 web page that replaces the Paradigma S-Touch app. Everyone with access views the controller's values live; one admin at a time holds the edit lock, and only that person's taps reach the controller. The app embeds SystaPi's S-Touch core in the same JVM and keeps the controller's single S-Touch session itself. Built with Gradle 9.9.3 (Kotlin DSL, version catalog).

## Key Files
| File | Description |
|------|-------------|
| `build.gradle.kts` | Plugins (Spring Boot, dependency management, Vaadin; GraalVM native applied only with `-Pnative`), Java 25 toolchain, Maven Central plus the Vaadin add-ons repository, the Vaadin BOM. Only the free Vaadin components (`vaadin-core`, fits GPL-3.0); `vaadin-dev` only on the bootRun and test classpaths. Plain `jar` task disabled (executable jar only). `processResources` excludes `**/.omc/**` and `**/AGENTS.md`. `vaadinBuildFrontend` takes `src/main/resources/META-INF/resources` as input (stale `styles.css.br/.gz` otherwise) |
| `settings.gradle.kts` | Root project name `systa-web` |
| `gradle/libs.versions.toml` | Version catalog: Spring Boot 4.2.0, Vaadin 25.3.7, dependency-management plugin 1.1.7, GraalVM native plugin 1.1.20. Library versions come from the BOMs; only `opentelemetry-proto` is pinned here |
| `gradle/wrapper/`, `gradlew`, `gradlew.bat` | Gradle wrapper 9.9.3, pinned by `distributionSha256Sum` |
| `Dockerfile` | JVM fallback image, built from the repo root: `docker build -f web/Dockerfile .`. Runs `./gradlew clean bootJar` on `eclipse-temurin:25-jdk`, extracts the layers, runs on `eclipse-temurin:25-jre-alpine` as user `app` with `-XX:MaxRAMPercentage=75` and profile `prod`. |
| `Dockerfile.pi` | Runtime-only arm64 image for the Raspberry Pi: Temurin 25 JRE on UBI 10 minimal pinned by digest, one `COPY` per Spring Boot layer, uid/gid 10001, the systemd unit's JVM flags (`-Xmx180m -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1`). Its build context is the extracted layers (`web/build/layers-<n>/` from `scripts/pi-deploy-image.sh`, or CI's layers artifact), not this directory |
| `.dockerignore` | Context filter for builds with `web/` as context |
| `Dockerfile.dockerignore` | Context filter for `docker build -f web/Dockerfile .` (repo root as context): only `web/`, without build output and `.omc` |
| `README.md` | Short stub (run, test, native image). The real docs are the root `AGENTS.md` |
| `.gitignore` | Build output, IDE files, Vaadin's generated frontend files. `dev-values.json` is ignored in the root `.gitignore` |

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
Packaged into the jar (except `.omc/` and `AGENTS.md`). Never put scratch files, logs or recordings here.

| Path | Description |
|------|-------------|
| `application.properties` | Port `${PORT:8080}` (`SERVER_PORT` overrides it), bind `${SERVER_ADDRESS:127.0.0.1}`, no forwarded headers. Cloudflare Access: team domain, viewer `systa.access.aud`, admin `systa.access.admin-aud` (a list; AUDs are not secrets), `systa.lan-cidr`, `systa.dev-roles` (only with profile `dev`). Names Worker `systa.names.*`, off unless all three env vars are set. Heartbeat 30 s and session timeout 2 min (a closed tab frees the controller), virtual threads, OTLP metrics export off by default (only `systa.*`, JVM memory and threads, process uptime and CPU; no actuator endpoints). No secrets belong here |
| `vaadin-featureflags.properties` | `accessibleDisabledButtons`: disabled Read now and Admin area show their tooltip |
| `vaadin-i18n/translations.properties` | German, the default language |
| `vaadin-i18n/translations_de.properties`, `translations_en.properties` | Explicit German and English. All three files have the same keys; keep it so |
| `anmelden.html` | Static sign-in page served by `SignInPage` at `/anmelden`, `/login`, and in admin mode at `/admin` (class `admin`, links to `/elevate/*`). No Vaadin, nothing from other hosts. Keep its `Vaadin-Refresh` comment: when Cloudflare answers an expired session's Vaadin request with this page, the client reloads on that token |
| `META-INF/resources/styles.css` | The app's stylesheet, with the sign-in page's palette (`@StyleSheet` in `Application`) |
| `META-INF/resources/icons/icon.png` | PWA icon, 512x512 (the `@PWA` default path) |
| `META-INF/resources/images/sun.svg`, `moon.svg` | Theme switch icons (`ScreenView`) |
| `META-INF/native-image/io.github.comdotlinux/systa-web-charsets/native-image.properties` | GraalVM `-H:+AddAllCharsets`, because `STouchProtocol` decodes controller text as windows-1252. Own directory: Spring AOT overwrites `.../systa-web/native-image.properties` |

### `src/test/resources/`
| Path | Description |
|------|-------------|
| `de/freaklamarsch/systarest/tests/s-touch-test-communication.h` (8.5 MB), `s-touch-test-search-connect-disconnect.h` (150 KB) | Recorded S-Touch packets as C byte arrays, loaded from the classpath by the upstream `FakeSTouchTest` |
| `io/github/comdotlinux/stouch/open-meteo.json` | Open-Meteo response fixture for `WeatherTest` |

## For AI Agents
### Working In This Directory
- Read the root `AGENTS.md` first. It is the source of truth.
- Every tap changes the real heating for the whole house: ask before sending any. While connected, the official app is locked out: disconnect when done. Never run the app, Gradle or ssh unless the user asked for it.
- Never call `/stouchrest/findsystacomfort`; never log or print `DeviceTouchDeviceInfo.password` or the UDP password.
- Run agent tools from `web/` or the repo root, never `cd` into `src/`: tools write `.omc/` state into the working directory and it ended up in the jar once.
- Run the app with: `STOUCH_TARGET_IP=192.168.10.100 SERVER_PORT=8095 ./gradlew bootRun --args='--vaadin.launch-browser=false --stouch.values-file=dev-values.json'`. Ports 8080, 8081, 8090 are taken on the dev laptop. Stop it with `kill -TERM <pid>` so `@PreDestroy` disconnects. Never run two instances.
- A look at the page on the laptop, logged in without Cloudflare (`LocalLook` in the test sources; loopback only, never on the Pi): `STOUCH_TARGET_IP=127.0.0.1 SERVER_PORT=8095 ./gradlew bootTestRun --args='--vaadin.launch-browser=false --stouch.live=false --stouch.values-file=<a new file>'`. Everyone who opens the port is `anna@example.com` (`--systa.look.email=`); `/admin` leads to the admin login, which succeeds at once.
  It refuses to start unless `STOUCH_TARGET_IP` and `server.address` are loopback IPs, so no reading or tap reaches the heating.
  For the Users tab add a stand-in Worker on loopback: `SYSTA_NAMES_URL=http://127.0.0.1:<port>` with any `SYSTA_NAMES_CLIENT_ID` and `SYSTA_NAMES_CLIENT_SECRET`. Never point it at the real Worker.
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
- Vaadin 25.3 (`vaadin-core`, Spring Boot starter, Hilla starter, `vaadin-dev`, browserless test). Spring Boot 4.2 (security, `oauth2-jose` for the Access JWT, Micrometer metrics, OTLP registry, `spring-boot-opentelemetry` without the OpenTelemetry SDK). `jakarta.json-api` (the embedded SystaPi core). Test only: Spring Boot test starter, JUnit Platform launcher, `opentelemetry-proto` 1.10.0-alpha (decodes the pushed metrics).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
