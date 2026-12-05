# systa: shared web UI for the house's Paradigma heating

Standalone repo (fresh history since 2026-12-05, not a GitHub fork) built on [beep-projects/SystaPi](https://github.com/beep-projects/SystaPi), GPL-3.0. SystaPi's server code sits in `SystaRESTServer/` with small changes; its README is `SYSTAPI.md`. The old fork checkout at `/home/guru/other-repos/systa` (branch `web`, remote `upstream`) is only kept to send patches upstream.

## Goal

Build a web page that replaces the Paradigma **S-Touch** app:

- Everyone who has access can **view** the controller screen live.
- **One person at a time edits.** An edit lock expires after a few minutes idle, and only the lock holder's taps reach the controller.
- The server keeps the single S-Touch session open. The controller accepts only one S-Touch client and rejects the rest with "device in use". That rejection is the lockout residents hit today.

Home Assistant integration is deferred.

## The controller (verified 2026-12-05)

| Item | Value |
|---|---|
| Model | `SystaComfort-II.r2`, firmware **V2.16.1**, base V1.00 |
| IP / MAC | `192.168.10.101` / `2CBE97010C3A` (OUI: Ingenieurbüro Bickele und Bühler) |
| Discovery | UDP 8001 (`0 1 A` → info string) |
| S-Touch | UDP **3477** (reply to `<MAC> 6 A R DISP Port`) |
| Other ports | 80/tcp open but returns 404 everywhere; 7260/tcp open; 502 (Modbus), 443, 22460 filtered |

- **Network:** the controller sits on the isolated `CONTROLLER-WIFI` WiFi (192.168.10.0/24, **no internet**). The dev laptop joins it with a USB WiFi dongle (`rtw89_8851bu`). The dongle needs `usb_modeswitch` to leave its CD-ROM mode. It can roam to the home WiFi on its own (then discovery fails with `NO_COMPATIBLE_DEVICE_FOUND`); bring it back with `nmcli connection up "CONTROLLER-WIFI_5G" ifname wlp0s20f0u3i2` (retry once if activation fails). The 5G link is weak (signal ~34 vs ~54 on `CONTROLLER-WIFI_24G`); readings that stop with "the screen did not change or settle" are probably lost taps on that link.
- **Broadcasts are dropped** on that network; unicast works. SystaPi's discovery is broadcast-only, so this fork adds env `STOUCH_TARGET_IP` (see `DeviceTouchSearch.java`).
- **Loading:** after connecting, the controller uploads its fonts and symbols ("Update: x%", 668 × 128 byte `FLASHRESOURCE` chunks, about 20 s) unless the app reports their checksum. `ControllerSession` keeps them in memory, so only the first connect per app start uploads (not yet verified live).
- **How S-Touch works:** the controller draws its UI on a 320×240 canvas in the app, and the app sends back taps (x/y). There are no semantic commands. `FakeSTouch` / `FakeSTouchDisplay` keep an object tree of texts, rectangles and buttons.
- **Rendering (decoded 2026-12-05):** `STouchCanvas` draws pixel-true from the uploaded resources (format in its javadoc). Font and symbol ids 0-2 are built into the app and not uploaded (only the update screen uses them). Symbol id = `(set + 3) << 8 | index`, drawn centered on x/y; gray symbols blend from background color (0) to foreground color. Text y is the bottom row; style bits `0x30` anchor x. Don't commit captured resources: they are Paradigma's bitmaps.

## Layout

- `SystaRESTServer/`: upstream Java server (Jersey, JDK HTTP server). `STouchRESTAPI` = app emulation; `SystaRESTAPI` = fake SystaWeb portal data, which we don't use because the controller isn't redirected to us.
- `web/`: the new **Vaadin 25.3 + Spring Boot 4.1 + Java 25** app, scaffolded from start.vaadin.com, built with **Gradle 9.9.3** (Kotlin DSL, version catalog `gradle/libs.versions.toml`). Package `io.github.comdotlinux`. The starter samples (`examplefeature`, `base/ui`, JPA/H2) and Maven files were left out of this repo.
- `helpers/`, `resources/`, `docs/`: upstream material. `resources/protocols.md` covers the reverse-engineering notes.

## Web app design (decided)

- **Embed, don't call over HTTP:** the Vaadin app compiles SystaPi's core classes (`FakeSTouch`, `FakeSTouchDisplay`, `STouchProtocol`, `DeviceTouchSearch`, `RTree*`, `ColorNamer`) from `SystaRESTServer/src` into the same JVM. It never exposes SystaPi's REST endpoints, so there is no unauthenticated `/touch` that bypasses the lock.
- **Singleton session service:** connects only while someone holds the edit lock, or while a value reading (menu tour) is due and someone is viewing. It disconnects as soon as neither applies, so the official app works the rest of the time. It reconnects when the controller goes silent.
- **Edit lock service:** one holder at a time, idle expiry, holder identity never sent to other clients.
- **UI:** a Vaadin view that renders the screen with correct alignment and turns clicks on it into taps for the lock holder. Vaadin components handle the lock controls and status. `@Push` sends updates to every viewer.
- **Auth:** handled by a reverse proxy in front (Pangolin + authentik on the homelab), not inside the app. Until then, keep the app on localhost or a trusted LAN only.

## Build and run

SystaPi server (spike/reference), from `SystaRESTServer/`:

```
mkdir out-N && javac -encoding utf8 -d out-N -classpath 'lib/*' src/de/freaklamarsch/systarest/*.java
printf 'RESTAPI_INTERFACE=lo\nRESTAPI_PORT=1337\nPARADIGMA_INTERFACE=wlp0s20f0u3i2\n' > out-N/SystaREST.properties
STOUCH_TARGET_IP=192.168.10.101 java -cp 'out-N:lib/*' de.freaklamarsch.systarest.SystaRESTServer
```

Vaadin app, from `web/`: `STOUCH_TARGET_IP=192.168.10.101 SERVER_PORT=8095 ./gradlew bootRun --args='--vaadin.launch-browser=false --stouch.values-file=dev-values.json'`. Tests: `./gradlew test`. Jar: `./gradlew build` (Vaadin production bundle, `build/libs/`). Ports 8080, 8081 and 8090 are taken on the dev laptop. Opening the page triggers a reading (menu tour, about 30 navigation taps, about 1 min) when one is due, then disconnects; Take control connects for the lock holder. It also disconnects on shutdown. `--stouch.values-file` (dev only, `web/dev-values.json` is gitignored): the last complete reading is saved there and loaded on start, so a restart within `stouch.tour-every` shows the values without reading the menus again. Stop it with `kill -TERM <app pid>` so `@PreDestroy` disconnects.

Code map (`web/`): `stouch/ControllerSession` (the one S-Touch session, worker thread, shared signals, connection policy in `wanted()`), `stouch/MenuTour` (pure state machine for the value-reading walk; button ids recorded in its `ROUTE`), `stouch/EditLock` (3 min idle expiry), `stouch/ui/ScreenView` (route `""`, no layout, phone first; dashboard by default, live screen only for the lock holder), `stouch/ui/Dashboard` (cards and gauges parsed from the tour's screen texts by label position; needs the controller in English), `de/freaklamarsch/systarest/ScreenTexts` (screen texts in reading order; in SystaPi's package because the object tree is package-private), upstream `STouchCanvas` (the pixels). The `sourceSets` block in `build.gradle.kts` lists the upstream classes that get compiled from `../SystaRESTServer/src`.

## Rules

- **Never call `/stouchrest/findsystacomfort`.** It prints the S-Touch UDP password. Don't log or print `DeviceTouchDeviceInfo.password` anywhere.
- **Every tap changes the real heating for the whole house.** Ask before sending any touch. Read-only work (connect, screen, objecttree, disconnect) is fine.
- **While connected, the official app is locked out.** Disconnect when done testing.
- **Don't run upstream `build.sh`:** it does `rm -rf ./bin/*`. Compile into a fresh `out-N/` instead. File deletion is off-limits on this machine; build output dirs are gitignored.
- Keep changes to SystaPi's files small and focused, so they can go back upstream as PRs (the `STOUCH_TARGET_IP` patch is a candidate).
- Never commit captured controller resources or menu recordings (`tour-record*/`): they are Paradigma's bitmaps.
- Commits carry no Claude session links or attribution lines.

## Status (2026-12-05)

- [x] Read-only spike: connect, load, object tree with live room/outside temperature, disconnect, all via SystaPi from the laptop.
- [x] Vaadin starter scaffolded in `web/`.
- [x] Embed SystaPi core in `web/` (build-helper extra source root, compiler `<includes>` keep REST classes out, jakarta.json-api only).
- [x] Session service, lock service, screen view (shared signals + `@Push`), `@PWA`, mobile layout. Verified read-only against the controller.
- [x] Style→alignment: bits `0x30` of the style (upstream `FakeSTouchDisplay`, PR candidate).
- [x] Pixel-true 320x240 screen, verified live 2026-12-05 (PNG data URL + text list beside it). Decided 2026-12-05: make FakeSTouch report an outdated resource checksum (`SYSTEM_GETRESOURCEINFO`) so the controller uploads its fonts and symbols (`SYSTEM_ERASERESOURCE` / `FLASHRESOURCE` / `ACTIVATERESOURCE`), capture them, then render `DRAWSYMBOL` / `SETFONTTYPE` with the real bitmaps. Unknown whether V2.16.1 uploads; read-only, no taps.
- [x] Dashboard of all measurements, verified live 2026-12-05. The portal redirect (UDP 22460) was dropped: the wavlink has no DNS override, and its static WAN form rejects any IP ending in `.1`. Instead `stouch/MenuTour` walks the value screens with navigation taps only (every 15 min `stouch.tour-every`, only while connected and nobody holds the edit lock; the tour holds the lock as `ControllerSession.TOUR`). It starts only once the font upload is done, taps only recorded button ids, only once the screen has settled and shows that button, and stops on anything unexpected. A lost tap is repeated once, and only if the controller sent nothing at all for 3 s after it (so a repeat never lands on the next screen). A failed tour retries after 1 min. Layout: Hot water full height on the left, the other four cards 2x2 on the right; icon animations off under `prefers-reduced-motion`. `ui/Dashboard` turns the texts into cards with gauges. The live controller screen is shown only to the lock holder. The tour ends on the main menu.
- [x] Docker: `./gradlew -Pnative bootBuildImage` (Paketo, GraalVM) builds (2026-12-05; the Maven equivalent was verified live, the Gradle image not started yet); `-H:+AddAllCharsets` sits in `META-INF/native-image/io.github.comdotlinux/systa-web-charsets/` because Spring AOT overwrites `.../systa-web/native-image.properties`. JVM fallback: `docker build -f web/Dockerfile .` from the repo root. Run with `--network host -e STOUCH_TARGET_IP=192.168.10.101` (+ `-e SERVER_ADDRESS=0.0.0.0` only behind the auth proxy).
- [x] German (default) and English UI, verified live 2026-12-05: `vaadin-i18n/translations*.properties` (`translations.properties` = German), `ScreenView` rebuilds on `localeChange`; controller words (Comfort, On, Heating program N, ...) are mapped in `Dashboard.word`, day names are not yet. DE/EN and light/dark switches top right, kept in localStorage (`systa.lang`, `systa.theme`). A banner asks for English controller labels when expected labels are missing (`Dashboard.labelsMissing`). Gauges fill in with an overshoot on load (CSS `@property --k`).
- [x] Gradle 9.9.3 with version catalog replaces Maven; 29 tests passed under both before the switch.
- [x] Values file for development (`stouch.values-file`), idle status footnote (official app needs its own access and the controller's WiFi).
- [ ] Day names in timelines still English; the light/dark switch and gauge animation not yet checked in a browser.
- [ ] First real tap through the web UI (ask first).
- [ ] Hosting near the wavlink AP with auth in front; HA later.
