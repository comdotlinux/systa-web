<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# stouch

## Purpose
Tests of the controller side of the app (`io.github.comdotlinux.stouch`): the one S-Touch session and its reading schedule, the menu-tour state machine, live values from UDP 7260 and their frames, the edit lock, the values parsed from screen texts, the saved values file, the weather and the OTLP export. No test reaches the real controller.

## Key Files
| File | Description |
|------|-------------|
| `ControllerSessionTest.java` | 55 tests. The session is constructed but `start()` is never called, so no worker tick connects; `load()` is called by hand. Countdown and page-open rules, retry and skipped sections, failures before the main menu, stops and the tap log line, short versus whole runs (also after a restart), values file, boiler meter history, `readings.jsonl`, Micrometer gauges on a `SimpleMeterRegistry` |
| `MenuTourTest.java` | `MenuTour` against an in-test `Controller` with recorded touch areas, on a simulated clock (250 ms ticks, redraw 500 ms after a tap): the full route (40 taps, 21 reads, 61 steps), the Faults row point, label checks, lost-tap repeats, clock redraws, unsettled and empty screens, a walk from a later section, the short walk (20 taps: Tank, Boiler, Faults) |
| `LiveValuesTest.java` | `LiveValues` against a `FakeController` on loopback that answers the start frame with the captured blocks: published values, only the 3 start frames sent, stale after silence (also when discovery finds nothing), the test password never logged, `live-frames.jsonl` during a tour with lines over a week old dropped, nothing sent when off |
| `ServiceFramesTest.java` | Whole UDP payloads captured 2026-12-09, as hex constants shared with `LiveValuesTest`: start frames, checksum, blocks `0c01`, `0c02`, `2401`, `1401`, `0b01`, the hot water target and boiler bit, a missing sensor |
| `EditLockTest.java` | With a test clock: only admins take or keep the lock, the tour takes it without a caller, a holder who lost admin loses it, one holder, only the holder releases, idle expiry. `callerHasRoles` is reused by `ControllerSessionTest` |
| `HeatingValuesTest.java` | A reading's texts (2026-12-06) become values by label position; fault pages; a missing screen; a tank with other layers gives none. `READING`, `SOLAR`, `FAULTS` are reused by other tests |
| `SavedValuesTest.java` | A saved values file loads back unchanged, also one written before screens had a read instant |
| `WeatherTest.java` | Parses `open-meteo.json` from the test resources; weather is dropped once older than 3 h |
| `OtlpExportTest.java` | Spring's `ApplicationContextRunner` with the metrics auto-configurations and a recording `OtlpMetricsSender`: no registry without the env vars; with them, the `systa.*` gauges and a few JVM series, sent with the Authorization header |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `ui/` | Browserless view tests, page object and fake controller (see `ui/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- A schedule change in `ControllerSession` (`wanted()`, countdown, retry, short or whole run) needs a test in `ControllerSessionTest`. Pass instants to `planCountdown`, `phaseAt`, `startTour` and `endTour` instead of waiting; only the two `readNow()` tests poll briefly for the worker thread.
- A new tour step or button id needs a `MenuTourTest` case, and the fake `Controller` there needs the recorded screen.

### Testing Requirements
- Never connect to the controller (UDP 3477, 7260, 8001). Never call `start()` on a `ControllerSession`. Use the fake controller on loopback for network code.
- Never log or print the S-Touch or service password. `LiveValuesTest` asserts a test password stays out of the logs and the frames file.
- Never commit captured resources or menu recordings (`tour-record*/`). Frames here are small value payloads, not bitmaps.
- Use `@TempDir` for any values, meter, readings or frames file. Never write into the repo or `web/dev-values.json`.
- Done means the full build has 0 failures; never `@Disabled`.

### Common Patterns
- Test names are sentences with underscores and state the rule (`a_section_that_failed_3_times_is_skipped_...`).
- Plain JUnit 5 and AssertJ, no Mockito and no Spring context, except `OtlpExportTest`'s context runner.

## Dependencies
### Internal
- `ControllerSession`, `MenuTour`, `LiveValues`, `ServiceFrames`, `EditLock`, `HeatingValues`, `Weather` in `web/src/main/java/io/github/comdotlinux/stouch/`; `ScreenTexts` from the upstream package.

### External
- JUnit 5, AssertJ, Micrometer (simple and OTLP registries), `opentelemetry-proto`, Logback (log capture), Jackson, Spring Boot test.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
