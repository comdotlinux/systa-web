# systa: shared web UI for the house's Paradigma heating

Standalone repo (fresh history since 2026-12-05, not a GitHub fork) built on [beep-projects/SystaPi](https://github.com/beep-projects/SystaPi), GPL-3.0. SystaPi's server code sits in `SystaRESTServer/` with small changes; its README is `SYSTAPI.md`. Changes are not sent upstream.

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
| IP / MAC | `192.168.10.100` (DHCP; was `.101` until the router restart on 2026-12-05, reserve it in the wavlink) / `2CBE97010C3A` (OUI: Ingenieurbüro Bickele und Bühler) |
| Discovery | UDP 8001 (`0 1 A` → info string) |
| S-Touch | UDP **3477** (reply to `<MAC> 6 A R DISP Port`) |
| Other ports | 80/tcp open but returns 404 everywhere; 7260/tcp open; 502 (Modbus), 443, 22460 filtered |

- **Network:** (WiFi names are placeholders; the real SSIDs stay out of this public repo, they are in the NetworkManager profiles on the Pi and the laptop.) The controller sits on the isolated `CONTROLLER-WIFI` WiFi (192.168.10.0/24, **no internet**), 2.4 GHz on channel 8 (`CONTROLLER-WIFI_24G`) and 5 GHz (`CONTROLLER-WIFI_5G`). The `rtw89_8851bu` USB dongle needs `usb_modeswitch` to leave its CD-ROM mode; its interface name follows the USB port (`wlp0s20f0u1i2` on the laptop, `wlan1` on the Pi), so NetworkManager profiles bound to the old name fail with "device not found" until `connection.interface-name` is updated. Weak links end in `CTRL-EVENT-BEACON-LOSS` mid-reading (seen 2026-12-05 on the laptop's 5G at signal ~35 and on the Pi's RTL8188EUS stick at ~25); afterwards a USB stick can stop seeing the AP at all until it is replugged or its driver reloaded. A reading that stops at that moment logs "the screen did not change after the tap" or "button N is not on the screen" (the abort lists the buttons that were there); "the screen did not settle" means the screen kept changing. Laptop internet stays on the built-in card (`wlp45s0`, "HOME-WIFI"); only the dongle joins the wavlink.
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
- **Auth:** Cloudflare Access in front (tunnel `systa-web-pi` from cloudflared on the Pi), people managed in Access groups `Heating viewers` / `Heating admins`. The app verifies the Access JWT itself (`CloudflareAccessFilter`) and gives ROLE_ADMIN only after `/elevate` (a second Access app, admins only). Design in `docs/auth-cloudflare.md`; the owner's steps in `OWNER-TODO.md`.

## Build and run

SystaPi server (spike/reference), from `SystaRESTServer/`:

```
mkdir out-N && javac -encoding utf8 -d out-N -classpath 'lib/*' src/de/freaklamarsch/systarest/*.java
printf 'RESTAPI_INTERFACE=lo\nRESTAPI_PORT=1337\nPARADIGMA_INTERFACE=wlp0s20f0u1i2\n' > out-N/SystaREST.properties
STOUCH_TARGET_IP=192.168.10.100 java -cp 'out-N:lib/*' de.freaklamarsch.systarest.SystaRESTServer
```

Vaadin app, from `web/`: `STOUCH_TARGET_IP=192.168.10.100 SERVER_PORT=8095 ./gradlew bootRun --args='--vaadin.launch-browser=false --stouch.values-file=dev-values.json'`. Tests: `./gradlew test`. Jar: `./gradlew build` (Vaadin production bundle, `build/libs/`). Ports 8080, 8081 and 8090 are taken on the dev laptop. Opening the page triggers a reading (menu tour, about 30 navigation taps, about 1 min) when one is due, then disconnects; Take control connects for the lock holder. It also disconnects on shutdown. `--stouch.values-file` (dev only, `web/dev-values.json` is gitignored): the last complete reading is saved there and loaded on start, so a restart within `stouch.tour-every` shows the values without reading the menus again. Stop it with `kill -TERM <app pid>` so `@PreDestroy` disconnects.

Raspberry Pi (`ssh rpi0h`, Pi Zero 2W, Debian 13, 415 MB RAM): `wlan0` on the home WiFi (192.168.0.108, default route), `wlan1` = the rtw89 dongle on `CONTROLLER-WIFI_5G` (profile `wavlink-5g`, priority 10; `wavlink-24g` kept as fallback; both `ipv4.never-default yes`). Temurin JRE 25 in `/opt/jre25` (trixie ships only 21). The app runs as systemd unit `systa-web` (`DynamicUser`, `-Xmx180m -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1`, `SERVER_ADDRESS=192.168.0.108`, `SERVER_PORT=8095`, `STOUCH_VALUES_FILE=/var/lib/systa-web/values.json` with `StateDirectory=systa-web`, SIGTERM on stop) from the extracted jar in `/opt/systa-web/app/`: our code in `systa-web-1.0-SNAPSHOT.jar` (~3 MB), dependencies in `lib/`. Starts in ~22 s. Deploy from `web/`: `./gradlew build`, then `java -Djarmode=tools -jar build/libs/systa-web-1.0-SNAPSHOT.jar extract --destination build/extracted-N`, `rsync -a build/extracted-N/ rpi0h:/opt/systa-web/app/` (usually only the app jar is sent, under a second), `ssh rpi0h sudo systemctl restart systa-web`. Never copy to the Pi's `/tmp`: it is a 208 MB tmpfs in RAM, and filling it starved the app (swap full). Opening `http://192.168.0.108:8095` from the home LAN starts a reading when one is due.

Code map (`web/`): `CloudflareAccessFilter` + `SecurityConfig` (who is viewer or admin, see Auth), `stouch/ControllerSession` (the one S-Touch session, worker thread, shared signals, connection policy in `wanted()`), `stouch/MenuTour` (pure state machine for the value-reading walk; button ids recorded in its `ROUTE`), `stouch/EditLock` (3 min idle expiry), `stouch/ui/ScreenView` (route `""`, no layout, phone first; dashboard by default, live screen only for the lock holder), `stouch/ui/Dashboard` (cards and gauges parsed from the tour's screen texts by label position; needs the controller in English), `de/freaklamarsch/systarest/ScreenTexts` (screen texts in reading order; in SystaPi's package because the object tree is package-private), upstream `STouchCanvas` (the pixels). The `sourceSets` block in `build.gradle.kts` lists the upstream classes that get compiled from `../SystaRESTServer/src`.

## Rules

- **Never call `/stouchrest/findsystacomfort`.** It prints the S-Touch UDP password. Don't log or print `DeviceTouchDeviceInfo.password` anywhere.
- **Every tap changes the real heating for the whole house.** Ask before sending any touch. Read-only work (connect, screen, objecttree, disconnect) is fine.
- **While connected, the official app is locked out.** Disconnect when done testing.
- **Don't run upstream `build.sh`:** it does `rm -rf ./bin/*`. Compile into a fresh `out-N/` instead. File deletion is off-limits on this machine; build output dirs are gitignored.
- Keep changes to SystaPi's files small. Each changed upstream file carries a dated "Modified … for systa-web" notice under its header (GPL-3.0 §5a): add or update it when changing one, and keep the README's list of modified files current. New files get `// SPDX-License-Identifier: GPL-3.0-or-later`.
- Never commit captured controller resources or menu recordings (`tour-record*/`): they are Paradigma's bitmaps.
- Commits carry no Claude session links or attribution lines.

## Status (2026-12-05)

- [x] Read-only spike: connect, load, object tree with live room/outside temperature, disconnect, all via SystaPi from the laptop.
- [x] Vaadin starter scaffolded in `web/`.
- [x] Embed SystaPi core in `web/` (build-helper extra source root, compiler `<includes>` keep REST classes out, jakarta.json-api only).
- [x] Session service, lock service, screen view (shared signals + `@Push`), `@PWA`, mobile layout. Verified read-only against the controller.
- [x] Style→alignment: bits `0x30` of the style (upstream `FakeSTouchDisplay`).
- [x] Pixel-true 320x240 screen, verified live 2026-12-05 (PNG data URL + text list beside it). Decided 2026-12-05: make FakeSTouch report an outdated resource checksum (`SYSTEM_GETRESOURCEINFO`) so the controller uploads its fonts and symbols (`SYSTEM_ERASERESOURCE` / `FLASHRESOURCE` / `ACTIVATERESOURCE`), capture them, then render `DRAWSYMBOL` / `SETFONTTYPE` with the real bitmaps. Unknown whether V2.16.1 uploads; read-only, no taps.
- [x] Dashboard of all measurements, verified live 2026-12-05. The portal redirect (UDP 22460) was dropped: the wavlink has no DNS override, and its static WAN form rejects any IP ending in `.1`. Instead `stouch/MenuTour` walks the value screens with navigation taps only (every 15 min `stouch.tour-every`, only while connected and nobody holds the edit lock; the tour holds the lock as `ControllerSession.TOUR`). It starts only once the font upload is done, taps only recorded button ids, only once the screen has settled and shows that button, and stops on anything unexpected. A lost tap is repeated once, and only if the controller sent nothing at all for 3 s after it (so a repeat never lands on the next screen). A failed tour retries after 1 min. Layout: Hot water full height on the left, the other four cards 2x2 on the right; icon animations off under `prefers-reduced-motion`. `ui/Dashboard` turns the texts into cards with gauges. The live controller screen is shown only to the lock holder. The tour ends on the main menu.
- [x] Docker: `./gradlew -Pnative bootBuildImage` (Paketo, GraalVM) builds (2026-12-05; the Maven equivalent was verified live, the Gradle image not started yet); `-H:+AddAllCharsets` sits in `META-INF/native-image/io.github.comdotlinux/systa-web-charsets/` because Spring AOT overwrites `.../systa-web/native-image.properties`. JVM fallback: `docker build -f web/Dockerfile .` from the repo root. Run with `--network host -e STOUCH_TARGET_IP=192.168.10.100` (+ `-e SERVER_ADDRESS=0.0.0.0` only behind the auth proxy).
- [x] German (default) and English UI, verified live 2026-12-05: `vaadin-i18n/translations*.properties` (`translations.properties` = German), `ScreenView` rebuilds on `localeChange`; controller words (Comfort, On, Heating program N, ...) are mapped in `Dashboard.word`, day names are not yet. DE/EN and light/dark switches top right, kept in localStorage (`systa.lang`, `systa.theme`). A banner asks for English controller labels when expected labels are missing (`Dashboard.labelsMissing`). Gauges fill in with an overshoot on load (CSS `@property --k`).
- [x] Gradle 9.9.3 with version catalog replaces Maven; 29 tests passed under both before the switch.
- [x] Values file for development (`stouch.values-file`), idle status footnote (official app needs its own access and the controller's WiFi).
- [x] Day names in timelines translated (`controller.day.*`, Mo Di Mi Do Fr Sa So), verified live 2026-12-05. Light and dark mode seen in the browser; the gauge fill-in animation not checked.
- [x] While the tour reads, Take control is disabled (the tour holds the lock), the values get an overlay ("Werte werden aktualisiert…") and the cards a shimmer (off under `prefers-reduced-motion`); verified live 2026-12-05. Upstream `FakeSTouch` no longer prints the UDP password in its debug line.
- [x] Running on the Pi (`rpi0h`) as an extracted jar with systemd; full reading verified there 2026-12-05 (79 s).
- [ ] First real tap through the web UI (ask first).
- [x] Auth proxy in front of the Pi: Cloudflare Access + tunnel at `https://wds3331.munich-tech.de` (2026-12-06). HA later.
- [x] A tap hidden by a clock redraw is repeated (at most 2x) when the screen still has exactly the buttons it had at the tap; the steps after it run again. A reading replaces the dashboard values only when complete (last good reading stays).
- [x] Take control hides the cards and shows the native screen under a moving hazard-stripe banner ("Here be dragons" / "Betreten auf eigene Gefahr!"); tooltips on the header switches; full width.
- [x] 2026-12-06: one top card (status with dot, last read with "(x minutes ago)" from `ControllerSession.minutesSinceRead`, Read now button via `ControllerSession.readNow()`, control text only when someone else holds the lock, Take control pill, log/language/theme switches); log dialog of the last 100 session events (`ControllerSession.events()`); stored dark scheme applied by an inline head script in `Application.configurePage` (no light flash); a page reload keeps the session for 10 s (`VIEWER_GRACE`) instead of disconnecting mid font upload. Verified on the Pi in desktop and phone layout, light and dark.
- [x] Browserless UI tests (Vaadin 25.3 contexts API) in `web/src/test/java/.../stouch/ui/`: `ScreenViewTest`, `DashboardCardsTest`, page object `HeatingPage`, `FakeController` (signals behind a `@MockitoBean ControllerSession`, so no test ever reaches the controller). 75 tests.
- [x] Auth, live on the Pi 2026-12-06: Cloudflare Access with Google, Apple (through the OIDC bridge Worker in `cloudflare/apple-bridge/`, host `wds3331-login.munich-tech.de`) and email PIN; unknown emails get the deny page. `CloudflareAccessFilter` (before Spring Security) accepts the `Cf-Access-Jwt-Assertion` only from the Pi's own address or loopback (cloudflared), checks iss/aud/exp against the team JWKS; viewers get ROLE_USER, `/elevate` with the admin AUD stores an admin elevation in the HTTP session for 15 min; home LAN (`systa.lan-cidr`) without a token is view only; anything else 403. `EditLock.acquire/renew` and `readNow()` require ROLE_ADMIN (TOUR exempt). Open: LAN operate, PWA behind Access. Verified live: Google and Apple login, unknown email blocked, LAN view only.
- [ ] Since 2026-12-05 23:10 readings stop in the hot water program screens (steps 8-18, "the screen did not change after the tap") on both bands, with and without the repeat, no beacon loss. Complete readings again at 23:50, 00:08 and later (5G moved off DFS channel 116 to 36); keep watching. Next: log every tour tap and look at what the program screen does.
