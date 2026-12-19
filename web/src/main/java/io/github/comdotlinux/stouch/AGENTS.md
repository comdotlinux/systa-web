<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# stouch

## Purpose
Everything about the Paradigma controller. `ControllerSession` owns the one S-Touch session (the controller accepts only one S-Touch client and rejects the rest with "device in use", which locks out the official app), so it connects only while someone holds the edit lock or a reading of the menu values is due, and disconnects right after. `MenuTour` reads the values by walking the menus with navigation taps only. `LiveValues` reads most numbers live from the service interface (UDP 7260) beside the session. `EditLock` allows one admin at a time. `HeatingValues` turns screens into numbers for the gauges and `readings.jsonl`; `Weather` feeds the Solar card.

## Key Files
| File | Description |
|------|-------------|
| `ControllerSession.java` | The session service. One platform worker thread (`stouch-session`) ticks every 250 ms and does all connection work. Shared signals for every viewer: `status`, `phase` (IDLE, CONNECTING, LOADING, READING), `screen` (PNG data URL), `texts`, `upload` (font upload %), `readsIn`, `retryPending`, `readingSince`, `stopped`, `lastTour`, `minutesSinceRead`, `values`, `live`, `meters`, `events` (last 100). Connection policy is `wanted()`: someone other than the tour holds the lock, a tour runs, or nobody holds it and a reading is due. Reconnects after 20 s of silence, retries a failed connect after 30 s, keeps the session 10 s after the last viewer left (a reload). Public: `addViewer()`, `readNow()` (admin only, refused while anyone holds the lock), `tap(who, x, y)` (lock holder only, renews the lock). Saves `values-file` (`Saved`: last complete read, screens, `whole`, `control`), `boiler-meter.json` (8 days) and `readings.jsonl` next to it. Registers the `systa.*` gauges (live value first, else the last complete reading) and `systa.reading.last` |
| `MenuTour.java` | Pure state machine, no I/O, for one walk. `next(buttons, screen, texts, now, lastPacket)` returns `Wait`, `Tap`, `Snapshot`, `Done` or `Abort`. `ROUTE` = `PRELUDE` (read home, to the main menu) + `SECTIONS` (Heating, Hot water, Hot water times 2, Circulation, Solar, Tank, Boiler, Faults), 61 steps, button ids recorded from the real menus. Only Faults is `always` (read by a short walk). A read checks the screen's first text (and the label for the fault pages). Constants: `SETTLE` 1 s, `RETAP` 3 s, `STEP_TIMEOUT` 15 s, `LOST_TAP_REPEATS` 2 |
| `LiveValues.java` | Service interface client on UDP 7260, a virtual thread `live-values`. Finds the controller through `DeviceTouchSearch`, sends only the three start frames every 50 s, merges the monitoring blocks, publishes at most once a minute (after 10 s of gathering) to `ControllerSession.live`. Discovery again after 2 min without data; after `STALE` (3 min) without data it publishes null. `fresh(live)` is the test the UI uses. Monitoring frames go to `live-frames.jsonl` next to the values file: every frame while a tour runs, else at most one per block a minute; lines older than 7 days are dropped once a day. Off with `stouch.live=false` |
| `ServiceFrames.java` | The frames of the service interface: `startFrames(password)` (commands `17`, `1c0c18`, `14`), `valid` (length and checksum), `monitoring` (type `fc`), `parse(reply, length)` into keyed values, blocks below. A missing sensor (-30.0) gives no value |
| `EditLock.java` | One holder at a time, 3 min idle expiry (`IDLE`, checked every second by `@Scheduled expire()`). `acquire`, `renew`, `release`, `holder()` signal. Only `ROLE_ADMIN` callers or the tour (`ControllerSession.TOUR`) may hold it; `renew` frees the lock when the holder's admin elevation ran out. Holders are per-tab UUID tokens; never bind `holder()` to a client |
| `HeatingValues.java` | `from(screens)` finds a reading's numbers on the screens by label position: `temperature.*`, `flow.*`, `energy.*`, `pressure.boiler`, `boiler.on`, `boiler.operating.hours`, `boiler.starts`, `fault.*` (1 fault, 0 none). Shared helpers for the dashboard: `beside`, `under`, `below`, `numbers`, `byPosition`, `find`, `number`, `count`, `fault`. `UNITS` maps a key group to its gauge unit. A value that cannot be found is left out |
| `Weather.java` | Open-Meteo weather and sun times for Munich city centre, first fetched 1 min after start, then hourly; a failed fetch keeps the last until it is older than 3 h (`STALE`). Fixed public coordinates only |

### Live value blocks (`ServiceFrames.parse`, offsets after `[dev] [blk]`)
| Block | Keys |
|-------|------|
| `0c 01` | `temperature.outside`, `.hot_water` (also `.buffer_top`), `.boiler_flow`, `.boiler_return`, `.room` (also `.room_circuit`), `.buffer_middle`, `.buffer_bottom` |
| `0c 02` | `temperature.room_target`, `.hot_water_target` (+2.0; NaN while hot water is locked), `.buffer_target`, `boiler.on` (bit 1), `boiler.operating.hours`, `boiler.starts`, `fault.boiler` (offset 22: 0xffff none, else 1) |
| `24 01` (little endian) | `temperature.collector`, `energy.solar_total` |
| `14 01` | `temperature.drinking_water` (S2), `temperature.tank_target`, `flow.drinking_water_max` |
| `0b 01` | `energy.solar_today` |

### Configuration (`@Value` defaults in the code; none is set in `application.properties`)
`stouch.tour-every` (1h), `stouch.read-delay` (2m), `stouch.live-stale-for` (5m), `stouch.live` (true), `stouch.values-file` (empty: nothing saved), `stouch.record-dir` (empty: no recording). Constants: `SECTION_ATTEMPTS` 3, `MENU_ATTEMPTS` 3, `WHOLE_EVERY` 72 h, retry after 1 min.

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `ui/` | The page: `ScreenView` and `Dashboard` (see `ui/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Every tap changes the real heating for the whole house. Ask before sending any. Read-only work (connect, screen, object tree, disconnect) is fine; the official app is locked out while connected, so disconnect when done.
- Never log or print the UDP password or `DeviceTouchDeviceInfo.password`: `LiveValues.Target.toString` leaves it out, the start frames hold it, do not log them. Never send other service commands than the three start frames: `16` (bus monitor) makes the S-Touch screen redraw so the tour never settles, and write commands are undocumented (an unknown code may change a setting).
- The tour taps only recorded button ids, only after the screen has settled and shows that button, and stops on anything unexpected. A short run reads Tank, Boiler and Faults (20 taps; owner, 2026-12-19); a whole run reads all 8 sections (40 taps). `startTour` makes a run whole on Read now, without fresh live values, when no whole run ever completed, 72 h after the start of the last complete whole run, or when someone had control since it started. That start (`whole`) and the last control time (`control`) are kept in the values file, so a restart alone causes no whole run; an older values file without them does. Moving a section into or out of the short run is the owner's decision.
- Never tap button 23 (edit times) or 3/4/43/44 (room target and mode); changes to `ROUTE` need new button ids recorded from the real menus (`STOUCH_RECORD_DIR`).
- A failed attempt stops and disconnects. The repeat after 1 min goes straight to the failed section, only when a page was open and nobody had control. A section that failed 3 times is skipped; 3 stops in a row before the main menu end the run. Only a run that read every section is complete (last read time, gauges, `readings.jsonl`).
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
- Run state (`runSection`, `runWhole`, `plannedStart`, ...) belongs to the worker thread; `readNow()` hands its flag to the worker with `worker.execute`.
- Time-based rules take `Instant now` as a parameter (`readingDue`, `planCountdown`, `phaseAt`) so tests need no clock.
- `shortcut:` comments mark known limits; keep them accurate.

## Dependencies
### Internal
- `de.freaklamarsch.systarest` (`FakeSTouch`, `STouchCanvas`, `ScreenTexts`, `DeviceTouchSearch`). `io.github.comdotlinux.BusyEndpoint` reads `ControllerSession` and `EditLock`.

### External
- Vaadin signals (`com.vaadin.flow.signals`), Spring (`@Service`, `@Scheduled`, `@Value`), Spring Security context (`EditLock.callerIsAdmin`), Micrometer, Jackson 3 (`tools.jackson`), JDK `java.net` UDP and `HttpClient`, Open-Meteo (public API).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
