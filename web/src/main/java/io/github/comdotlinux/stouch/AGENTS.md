<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# stouch

## Purpose
Everything about the Paradigma controller. `ControllerSession` owns the one S-Touch session (the controller accepts only one S-Touch client and rejects the rest with "device in use", which locks out the official app), so it connects only while someone holds the edit lock or a reading of the menu values is due, and disconnects right after. `MenuTour` reads the values by walking the menus with navigation taps only. `LiveValues` reads most numbers live from the service interface (UDP 7260) beside the session. `EditLock` allows one admin at a time. `HeatingValues` and `Weather` feed the dashboard and the metrics.

## Key Files
| File | Description |
|------|-------------|
| `ControllerSession.java` | The session service. One worker thread (`stouch-session`) does all connection work. Shared signals for every viewer: `status`, `phase` (IDLE, CONNECTING, LOADING, READING), `screen`, `texts`, `upload`, `readsIn`, `retryPending`, `readingSince`, `stopped`, `values`, `live`, `meters`, `events`. Connection policy is `wanted()`. Decides short or whole runs, retries, section skipping, and saves values. Public: `addViewer()`, `readNow()`, `tap(who, x, y)`. Config: `stouch.tour-every` (2h), `stouch.read-delay` (2m), `stouch.live-stale-for` (5m), `stouch.live` (true), `stouch.values-file`, `stouch.record-dir`. Constants: `SECTION_ATTEMPTS` 3, `MENU_ATTEMPTS` 3, `WHOLE_EVERY` 24 h. Also registers the `systa.*` Micrometer gauges |
| `MenuTour.java` | Pure state machine, no I/O, for one walk of the value screens. `next(buttons, screen, texts, now, lastPacket)` returns `Wait`, `Tap`, `Snapshot`, `Done` or `Abort`. `ROUTE` = prelude (home, main menu) + `SECTIONS` (Heating, Hot water, Hot water times 2, Circulation, Solar, Tank, Boiler, Faults), button ids recorded from the real menus. Constants: `SETTLE` 1 s, `RETAP` 3 s, `STEP_TIMEOUT` 15 s, `LOST_TAP_REPEATS` 2 |
| `LiveValues.java` | Service interface client on UDP 7260. Sends only the three start frames every 50 s, merges the monitoring blocks the controller streams, publishes at most once a minute to `ControllerSession`. `STALE` is 3 min; `fresh(live)` is the test the UI uses. While a tour runs, every monitoring frame goes to `live-frames.jsonl` next to the values file (kept 7 days) for offline decoding. Off with `stouch.live=false` |
| `ServiceFrames.java` | The frames of the service interface: `startFrames(password)` (commands `17`, `1c0c18`, `14`), checksum check, `parse(reply, length)` into keyed values (temperatures in tenths of a degree, counters, solar, hot water target, boiler status bit) |
| `EditLock.java` | One holder at a time, 3 min idle expiry (`IDLE`). `acquire`, `renew`, `release`, `expire`, `holder()` signal. Admin only (`ROLE_ADMIN`), the tour (`ControllerSession.TOUR`) is exempt. Holders are per-tab tokens; the holder is never sent to other clients |
| `HeatingValues.java` | `from(screens)` finds the reading's numbers on the screens by label position (keys like `temperature.room`, `flow.*`, `energy.*`, `pressure.boiler`, `fault.*`); shared helpers (`beside`, `under`, `COUNT`). A value that cannot be found is left out. Feeds the gauges and `readings.jsonl` |
| `Weather.java` | Open-Meteo weather and sun times for Munich city centre, fetched hourly on its own schedule, hidden once older than 3 h (`STALE`). Fixed public coordinates only |
| `ui/` | Vaadin view and dashboard (see `ui/AGENTS.md`) |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `ui/` | The page: `ScreenView` and `Dashboard` (see `ui/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Every tap changes the real heating for the whole house. Ask before sending any. Read-only work (connect, screen, object tree, disconnect) is fine; the official app is locked out while connected, so disconnect when done.
- Never log or print the UDP password or `DeviceTouchDeviceInfo.password`: `LiveValues.Target.toString` leaves it out, the start frames hold it, do not log them. Never send other service commands than the three start frames: `16` (bus monitor) makes the S-Touch screen redraw so the tour never settles, and write commands are undocumented (an unknown code may change a setting).
- The tour taps only recorded button ids, only after the screen has settled and shows that button, and stops on anything unexpected. Keep the taps few: every connect and every tap risks a lockout of the official app and a lost-tap failure, so a short run reads only what the live values lack (sections marked `always`: Tank, Faults; 16 taps), a whole run reads all eight (40 taps). A whole run is due after a start, after someone had control, once a day, on Read now, and without fresh live values. Moving a section into or out of the short run is the owner's decision.
- Never tap button 23 (edit times) or 3/4/43/44 (room target and mode); changes to `ROUTE` need new button ids recorded from the real menus (`STOUCH_RECORD_DIR`).
- A failed attempt stops and disconnects. The repeat after 1 min goes straight to the failed section, only when a page was open and nobody had control. A section that failed 3 times is skipped. Only a run that read every section is complete (last read time, gauges, `readings.jsonl`).
- `ControllerSession.wanted()` is the one place that decides whether to be connected; change connection behavior there.
- Gauges `systa.*` are registered once per key; OTLP export is off unless env vars are set.
- The dashboard needs the controller's language set to English: labels are matched by text.
- Never commit captured controller resources or recordings (`tour-record*/`, `dev-values.json`, `live-frames.jsonl`).
- Only one app instance may run; never run two against the controller.
- New files: `// SPDX-License-Identifier: GPL-3.0-or-later`.

### Testing Requirements
- Tests: `ControllerSessionTest`, `MenuTourTest`, `LiveValuesTest`, `ServiceFramesTest`, `EditLockTest`, `HeatingValuesTest`, `SavedValuesTest`, `WeatherTest`, `OtlpExportTest` (see `../../../../../../test/java/io/github/comdotlinux/stouch/AGENTS.md`). `MenuTour` is pure, so test every new step with fake buttons and times. Tests mock `LiveValues` or use a fake controller on localhost; none reach the real controller. Run `./gradlew test` from `web/`, 0 failures.

### Common Patterns
- State is shared through Vaadin signals (`SharedValueSignal`, `SharedListSignal`); the UI binds to read-only `Signal`s and `@Push` sends updates to every viewer.
- Time-based rules take `Instant now` as a parameter (static methods such as `readingDue`) so tests need no clock.
- `shortcut:` comments mark known limits; keep them accurate.

## Dependencies
### Internal
- `de.freaklamarsch.systarest` (`FakeSTouch`, `STouchCanvas`, `ScreenTexts`, `DeviceTouchSearch`), `io.github.comdotlinux.Names` and `CloudflareAccessFilter` (via the UI), `BusyEndpoint` reads `ControllerSession` and `EditLock`.

### External
- Vaadin signals (`com.vaadin.flow.signals`), Spring (`@Service`, `@Scheduled`, `@Value`), Micrometer, Jackson 3 (`tools.jackson`), JDK `java.net` UDP and `HttpClient`, Open-Meteo (public API).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
