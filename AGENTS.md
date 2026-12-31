<!-- Hand-written project instructions (formerly CLAUDE.md). The directory guides below this level are generated. -->
<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->

# systa: shared web UI for the house's Paradigma heating

Standalone repo (fresh history since 2026-12-05, not a GitHub fork) built on [beep-projects/SystaPi](https://github.com/beep-projects/SystaPi), GPL-3.0. SystaPi's S-Touch core sits in `web/src/main/java/de/freaklamarsch/systarest/` (its tests in `web/src/test/java/de/freaklamarsch/systarest/tests/`) with small changes; SystaPi's REST server was left out (2026-12-06). Its README is `SYSTAPI.md`. Changes are not sent upstream.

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
| Service interface | UDP **7260** (SystaService): live values every ~10 s after a start; the app sends only `17`, `1c0c18`, `14`, never `16` (it breaks the tour) |
| Other ports | 80/tcp open but returns 404 everywhere; 7260/tcp open; 502 (Modbus), 443, 22460 filtered |

- **Network:** (WiFi names are placeholders; the real SSIDs stay out of this public repo, they are in the NetworkManager profiles on the Pi and the laptop.) The controller sits on the isolated `CONTROLLER-WIFI` WiFi (192.168.10.0/24, **no internet**), 2.4 GHz on channel 8 (`CONTROLLER-WIFI_24G`) and 5 GHz (`CONTROLLER-WIFI_5G`). The `rtw89_8851bu` USB dongle needs `usb_modeswitch` to leave its CD-ROM mode; its interface name follows the USB port (`wlp0s20f0u1i2` on the laptop, `wlan1` on the Pi), so NetworkManager profiles bound to the old name fail with "device not found" until `connection.interface-name` is updated. Weak links end in `CTRL-EVENT-BEACON-LOSS` mid-reading (seen 2026-12-05 on the laptop's 5G at signal ~35 and on the Pi's RTL8188EUS stick at ~25); afterwards a USB stick can stop seeing the AP at all until it is replugged or its driver reloaded. A reading that stops at that moment logs "the screen did not change after the tap" or "button N is not on the screen" (the abort lists the buttons that were there); "the screen did not settle" means the screen kept changing. Laptop internet stays on the built-in card (`wlp45s0`, "HOME-WIFI"); only the dongle joins the wavlink.
- **Broadcasts are dropped** on that network; unicast works. SystaPi's discovery is broadcast-only, so this fork adds env `STOUCH_TARGET_IP` (see `DeviceTouchSearch.java`).
- **Loading:** after connecting, the controller uploads its fonts and symbols ("Update: x%", 668 × 128 byte `FLASHRESOURCE` chunks, about 20 s) unless the app reports their checksum. `ControllerSession` keeps them and reports their checksum, but the controller still uploads again after some connects (seen 2026-12-06; 85,428 bytes, about 50 s on the Pi). Meanwhile the lock holder sees a progress bar from the bytes received instead of a white screen (before it a spinner), and the menu tour waits for the end of the upload, then starts over.
- **How S-Touch works:** the controller draws its UI on a 320×240 canvas in the app, and the app sends back taps (x/y). There are no semantic commands. `FakeSTouch` / `FakeSTouchDisplay` keep an object tree of texts, rectangles and buttons.
- **Rendering (decoded 2026-12-05):** `STouchCanvas` draws pixel-true from the uploaded resources (format in its javadoc). Font and symbol ids 0-2 are built into the app and not uploaded (only the update screen uses them). Symbol id = `(set + 3) << 8 | index`, drawn centered on x/y; gray symbols blend from background color (0) to foreground color. Text y is the bottom row; style bits `0x30` anchor x. Don't commit captured resources: they are Paradigma's bitmaps.

## Layout

- `web/`: the new **Vaadin 25.3 + Spring Boot 4.2 + Java 25** app, scaffolded from start.vaadin.com, built with **Gradle 9.9.3** (Kotlin DSL, version catalog `gradle/libs.versions.toml`). Package `io.github.comdotlinux`. The starter samples (`examplefeature`, `base/ui`, JPA/H2) and Maven files were left out of this repo.
- `helpers/`, `resources/`, `SystaPi_files/`, `install_systapi.sh`: upstream material. `resources/protocols.md` covers the reverse-engineering notes. `install_systapi.sh` writes an SD card with `dd`; this project does not use it.
- `docs/`: this project's design notes beside upstream's generated javadoc.

## Directory guides

Each directory's `AGENTS.md` describes its files and the rules for working there; they were generated on 2026-12-11. This root file and the topic files under Read when stay the source of truth.

| Directory | Purpose |
|-----------|---------|
| `web/` | The Vaadin + Spring Boot app, Gradle build, SystaPi core in `de/freaklamarsch/systarest/` (see `web/AGENTS.md`) |
| `cloudflare/` | Cloudflare Workers (Apple sign-in bridge, names Worker), login page, `manage-access.sh`, owner setup notes (see `cloudflare/AGENTS.md`) |
| `deploy/` | Raspberry Pi deploy files (see `deploy/AGENTS.md`) |
| `.github/` | CI workflow, Dependabot config, publish and test-summary scripts (see `.github/AGENTS.md`) |
| `scripts/` | Laptop-side scripts: `pi-deploy-image.sh` (see `scripts/AGENTS.md`) |
| `loadtest/` | k6 viewer load test and its recorded results (see `loadtest/AGENTS.md`) |
| `docs/` | This project's design notes (Markdown) beside upstream's generated javadoc (see `docs/AGENTS.md`) |
| `helpers/` | Upstream SystaPi helper material (Home Assistant, maintenance, dashboards, Lua dissector) (see `helpers/AGENTS.md`) |
| `resources/` | Upstream SystaPi notes and images; `protocols.md` holds the reverse-engineering notes (see `resources/AGENTS.md`) |
| `SystaPi_files/` | Upstream Raspberry Pi image setup files (`cmdline.txt`, `firstrun.sh`, `secondrun.sh`, `thirdrun.sh`) (see `SystaPi_files/AGENTS.md`) |

## Read when

The details live in topic files, so this file stays short. Read the one that fits the task before working on it; none of them is loaded by itself.

| File | Read it when |
|------|--------------|
| `docs/readings.md` | Changing or debugging the menu readings (`ControllerSession`, `MenuTour`): schedule, countdown, short and whole runs, retries, the values file, `boiler-meter.json`, `readings.jsonl`, the gauges and their OTLP export to Grafana Cloud, the weather (`Weather`) |
| `docs/raspberry-pi.md` | Anything on the Pi: `ssh rpi3h`, its network, the container and the systemd fallback, a deploy by hand, memory limits; also the old `rpi0h` |
| `docs/ci.md` | Changing `.github/`, the image publishing, the approval gate, or a repo setting |
| `docs/status.md` | The dated log of what was built, decided and verified, and what is still open. Read a feature's entries before changing it, and add an entry there (not here) when a change is done |

## Web app design (decided)

- **Embed, don't call over HTTP:** the Vaadin app contains SystaPi's core classes (`FakeSTouch`, `FakeSTouchDisplay`, `STouchProtocol`, `DeviceTouchSearch`, `RTree*`, `ColorNamer`) in the same JVM. SystaPi's REST endpoints aren't in this repo, so there is no unauthenticated `/touch` that bypasses the lock.
- **Singleton session service:** connects only while someone holds the edit lock, or while a value reading (menu tour) is due and someone is viewing. It disconnects as soon as neither applies, so the official app works the rest of the time. It reconnects when the controller goes silent.
- **Edit lock service:** one holder at a time, idle expiry, holder identity never sent to other clients.
- **UI:** a Vaadin view that renders the screen with correct alignment and turns clicks on it into taps for the lock holder. Vaadin components handle the lock controls and status. `@Push` sends updates to every viewer.
- **Auth:** Cloudflare Access in front (tunnel `systa-web-pi` from cloudflared on the Pi), people managed in Access groups `Heating viewers` / `Heating admins`. The app verifies the Access JWT itself (`CloudflareAccessFilter`) and gives ROLE_ADMIN only after `/elevate` (a second Access app, admins only). The page greets each logged-in person by name, only on their own page (the name in Workers KV `wds3331-heating-system-names`, set by the owner with `manage-access.sh` or by the person in a first-visit dialog, else `custom.name` from the IdP, else the email before @). The app reaches KV only through the names Worker `cloudflare/names-worker/` behind an Access app with a service token, because KV API tokens are account-wide (`cloudflare/names.md`). Design in `docs/auth-cloudflare.md`; the owner's steps in `OWNER-TODO.md`. Admins open the admin area (tabs Controller and Users) without taking control, and manage people through `People` and the names Worker's `/people` routes, which verify the acting admin's own Access JWT (`cloudflare/people.md`).

## Build and run

Vaadin app, from `web/`: `STOUCH_TARGET_IP=192.168.10.100 SERVER_PORT=8095 ./gradlew bootRun --args='--vaadin.launch-browser=false --stouch.values-file=dev-values.json'`. Tests: `./gradlew test`. Jar: `./gradlew build` (Vaadin production bundle, `build/libs/`). Ports 8080, 8081 and 8090 are taken on the dev laptop. Stop it with `kill -TERM <app pid>` so `@PreDestroy` disconnects. The readings (every hour, 20 or 40 navigation taps) are described in `docs/readings.md`.

Code map (`web/`): `CloudflareAccessFilter` + `SecurityConfig` (who is viewer or admin, see Auth), `stouch/LiveValues` (live values from UDP 7260 every minute, beside the S-Touch session) and `stouch/ServiceFrames` (its frames: the 3 start frames, the decoded blocks), `stouch/ControllerSession` (the one S-Touch session, worker thread, shared signals, connection policy in `wanted()`), `stouch/MenuTour` (pure state machine for the value-reading walk; button ids recorded in its `ROUTE`), `stouch/EditLock` (3 min idle expiry), `People` (user management through the names Worker, admins only), `stouch/ui/Users` (the admin area's Users tab), `stouch/Weather` (Open-Meteo every hour, a shared signal for the Solar card; mocked in tests), `stouch/ui/ScreenView` (route `""`, no layout, phone first; dashboard by default, live screen only for the lock holder), `stouch/ui/Dashboard` (cards and gauges parsed from the tour's screen texts by label position; needs the controller in English), `de/freaklamarsch/systarest/ScreenTexts` (screen texts in reading order; in SystaPi's package because the object tree is package-private), `de/freaklamarsch/systarest/STouchCanvas` (the pixels; also written for this project, not upstream). The upstream classes live in the same directory, `web/src/main/java/de/freaklamarsch/systarest/`.

## Rules

- **Never call `findsystacomfort`** on any SystaPi REST server (`/SystaREST/findsystacomfort` in `SYSTAPI.md`; this rule first named `/stouchrest/findsystacomfort`). It prints the S-Touch UDP password. Don't log or print `DeviceTouchDeviceInfo.password` anywhere.
- **Every tap changes the real heating for the whole house.** Ask before sending any touch. Read-only work (connect, screen, objecttree, disconnect) is fine.
- **While connected, the official app is locked out.** Disconnect when done testing.
- Opening the app's page can start a menu reading (real navigation taps, the official app locked out meanwhile): read `docs/readings.md` before opening it for a test.
- File deletion is off-limits on this machine; build output dirs are gitignored.
- Keep changes to SystaPi's files small. Each changed upstream file carries a dated "Modified … for systa-web" notice under its header (GPL-3.0 §5a): add or update it when changing one, and keep the README's list of modified files current. New files get `// SPDX-License-Identifier: GPL-3.0-or-later`.
- Never commit captured controller resources or menu recordings (`tour-record*/`): they are Paradigma's bitmaps.
- Commits carry no Claude session links or attribution lines.
- On the Pi (`docs/raspberry-pi.md`): reach it with `ssh rpi3h`, never a hand-built `rpi@<ip>`. Never run the container and the systemd unit `systa-web` together, and never the app on `rpi0h` and `rpi3h` both. Never copy to the Pi's `/tmp` (a tmpfs in RAM). Never read the GHCR login in `/etc/systa-web/ghcr` or the env files under `/etc/systa-web/`; the owner places them. Never remove images or containers on the Pi; pruning is the owner's.
- CI and publishing (`docs/ci.md`): an agent never approves, rejects or bypasses a pending deployment (no `pending_deployments` call) and never pushes to the package. CI must never create the package. Never `pull_request_target`, never a self-hosted runner. The environment `pi` must exist before a job names it.
