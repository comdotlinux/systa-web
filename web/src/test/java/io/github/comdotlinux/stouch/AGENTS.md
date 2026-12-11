<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# stouch

## Purpose
Tests of the controller side of the app (`io.github.comdotlinux.stouch`): the one S-Touch session and its reading schedule, the menu-tour state machine, live values from UDP 7260 and their frames, the edit lock, the parsed heating values, saved values, weather, and the OTLP gauge export. No test reaches the real controller.

## Key Files
| File | Description |
|------|-------------|
| `ControllerSessionTest.java` | The session is built, never started, so it never connects. Schedule and countdown rules, page-open reading, retry and skipped sections, stopped readings, short versus whole runs, values file, meter history, `readings.jsonl`, Micrometer gauges. Largest file (about 55 tests) |
| `MenuTourTest.java` | `MenuTour` against an in-test `Controller` stub: walks every value screen with navigation taps only, the Faults row tap point, label checks, stops |
| `LiveValuesTest.java` | Live values against a fake controller on localhost that answers the start frames with captured frames: published values, only the 3 start frames sent, stale after silence, password never logged, `live-frames.jsonl` pruning |
| `ServiceFramesTest.java` | Frames from UDP 7260 as captured 2026-12-09: start frames, checksum, decoded blocks (0c01, 0c02, 0b01, 1401) |
| `EditLockTest.java` | Only admins take or keep the lock, the tour takes it without a caller, one holder at a time |
| `HeatingValuesTest.java` | A recorded reading's texts become values by label position; fault pages, missing screens, tank layers |
| `SavedValuesTest.java` | A saved values file loads back unchanged, also an older one without read instants |
| `WeatherTest.java` | Open-Meteo's recorded answer (`web/src/test/resources/io/github/comdotlinux/stouch/open-meteo.json`); dropped when older than 3 h |
| `OtlpExportTest.java` | The Grafana push as the Pi configures it, into a recording sender: nothing without the env vars, gauges plus JVM series with the token when set |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `ui/` | Browserless view tests, page object and fake controller (see `ui/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- A schedule change in `ControllerSession` (`wanted()`, countdown, retry, short or whole run) needs a test in `ControllerSessionTest` first; it uses fixed instants, not sleeps.
- A new tour step or button id needs a `MenuTourTest` case with the recorded route.

### Testing Requirements
- Never connect to the controller (UDP 3477, 7260, 8001). Use a stub, a mock or a fake controller on localhost.
- Never log or print the S-Touch or service password; tests assert it stays out of the logs.
- Never commit captured resources or menu recordings (`tour-record*/`). Frames in tests are small recorded payloads of values, not bitmaps.
- Use `@TempDir` for any values, meter or readings file. Never write into the repo or `web/dev-values.json`.
- Done means the full build has 0 failures; never `@Disabled`.

### Common Patterns
- Test names are sentences with underscores and state the rule (`a_section_that_failed_3_times_is_skipped_...`).
- Plain JUnit 5 and Mockito here; Spring only where a test needs it.

## Dependencies
### Internal
- `ControllerSession`, `MenuTour`, `LiveValues`, `ServiceFrames`, `EditLock`, `HeatingValues`, `Weather` in `web/src/main/java/io/github/comdotlinux/stouch/`.

### External
- JUnit 5, Mockito, Micrometer.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
