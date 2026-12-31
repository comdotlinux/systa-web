# systa-web

A shared web page for one house's Paradigma SystaComfort II heating controller. It replaces the vendor's S-Touch app for the people who live there. Everyone with access sees the heating values. One admin at a time can operate the controller's own screen. The app builds on [SystaPi](https://github.com/beep-projects/SystaPi) and embeds its S-Touch core in a Vaadin and Spring Boot app.

## What you see and can do

- **Viewers** see a dashboard: a top card with status, last reading and a log, and cards for Hot water, Heating, Tank, Boiler and Solar with gauges, rows and the controller's fault pages as badges. The Solar card also shows the weather and sun times from Open-Meteo.
- While live values arrive, a `*` marks each value that comes only from the menu readings.
- **Admins** sign in a second time for admin rights (15 min). They can press Read now, or open the admin area: its Controller tab has Take control to see the controller's screen and tap it.
- **People:** the admin area's Users tab lets admins approve, promote, demote and remove who may use the page ([`cloudflare/people.md`](cloudflare/people.md)).
- **Edit lock:** one holder at a time. The lock expires after 3 minutes idle. Only the holder's taps reach the controller, and only the holder is sent the live screen. Other viewers do not learn who holds it.
- The UI is in German (default) and English, with light and dark mode. Updates reach every open page by server push.

## How it works

```mermaid
flowchart TB
    B["Browser, anywhere"]
    L["Browser, home LAN"]
    CF["Cloudflare Access<br/>login, groups"]
    subgraph PI["Raspberry Pi"]
        T["cloudflared tunnel"]
        A["systa-web app<br/>checks the Access token"]
    end
    C["SystaComfort II controller<br/>on the Pi's cable"]

    B -- HTTPS --> CF
    CF -- tunnel --> T
    T -- "HTTP on loopback" --> A
    L -- "HTTP, view only" --> A
    A -- "UDP 3477: screen and taps" --> C
    A -- "UDP 7260: live values" --> C
```

| Part | What it does |
|---|---|
| S-Touch session (UDP 3477) | The controller draws its UI on a 320x240 canvas and the client sends back taps (x/y). There are no semantic commands. The app keeps one session open only while it needs one. |
| Live values (UDP 7260) | The controller's service interface streams values every ~10 s after a start. The app sends only the start frames and passes values on at most once a minute. |
| Menu readings | `MenuTour` walks the controller's menus with recorded navigation taps and parses the screen texts. |
| Edit lock | `EditLock`: one holder, 3 min idle expiry, admin only. |
| Auth | Cloudflare Access in front. `CloudflareAccessFilter` verifies the Access token itself. Without a token, the home LAN gets view only and every other caller gets 403. |

**Why taps are kept few.** Every tap goes to the real heating, and while the app is connected the vendor app is locked out. So the app reads as little from the menus as it can:

- A **short reading** every 2 hours: 9 taps, only the fault pages, which the live stream lacks. The tank pages' values that do not come live (heating water S1, hot water outlet, both flows) and the boiler pressure come from the whole reading.
- A **whole reading** of all 8 sections (about 40 taps): after someone had control, once a day, on Read now, whenever live values are missing, and when the app has never read everything. A restart alone does not cause one: the app keeps the time of the last whole reading and of the last control in its values file.
- With a page open, a reading starts after a 2-minute countdown, so an admin can take control first. A failed reading is retried after 1 minute from the section that failed, only while a page is open.
- The app disconnects as soon as nobody holds the lock and no reading is due.

## Requirements and limits

- Verified on a `SystaComfort-II.r2` with firmware V2.16.1. Other models and firmware are untested.
- The controller's language must be English. The dashboard finds values by their English labels and shows a banner when labels are missing.
- The controller accepts one S-Touch client at a time. While the app is connected, the vendor app gets "device in use".
- The controller's network drops broadcasts, so discovery is unicast to `STOUCH_TARGET_IP`.
- After a connect the controller can upload its fonts and symbols first (12 to 50 s seen).

## Build, test, run

From `web/` (Java 25, Gradle wrapper):

```sh
./gradlew test     # tests; no test reaches the controller
./gradlew build    # jar with the Vaadin production bundle in build/libs/
```

Run locally:

```sh
STOUCH_TARGET_IP=192.168.10.100 SERVER_PORT=8095 ./gradlew bootRun \
  --args='--vaadin.launch-browser=false --stouch.values-file=dev-values.json'
```

A running app talks to the real controller. It connects for menu readings on its own and locks the vendor app out meanwhile. Run only one instance, and stop it with `kill -TERM <pid>` so it disconnects. `stouch.live=false` turns the live values off.

## Deploy and CI

The app runs on a Raspberry Pi as a container (arm64 image from `web/Dockerfile.pi`, `deploy/pi/compose.yml`, host network). `deploy/pi/systa-deploy.sh` deploys an image: it waits until the app is idle, starts the new container, checks its health for 120 s and rolls back on failure. A systemd timer on the Pi runs it every 5 minutes to install each new `:main` image. Install, deploy and revert steps: [`deploy/pi/README-container.md`](deploy/pi/README-container.md).

CI (`.github/workflows/ci.yml`) runs on every pull request, every push to `main` and weekly:

- `web`: Gradle build with tests.
- `apple-bridge`, `names-worker`, `waiting-page`: the Cloudflare Worker tests.
- `manage-access`: the bats tests.
- `image`: builds the Pi image and scans it with Trivy. A fixable HIGH or CRITICAL finding fails the job.
- `changed`, `publish`: after a push to `main`, publish the image to a private GHCR package once the owner approves.

Dependabot opens weekly update pull requests.

## Repository layout

| Path | Contents |
|---|---|
| `web/` | The app: Vaadin 25.3, Spring Boot 4.2, Java 25, Gradle 9.9.3 |
| `web/.../io/github/comdotlinux/` | `Application`, `SecurityConfig`, `CloudflareAccessFilter`, `SignInPage`, `Names` |
| `web/.../io/github/comdotlinux/stouch/` | `ControllerSession`, `MenuTour`, `LiveValues`, `ServiceFrames`, `EditLock`, `HeatingValues`, `Weather` |
| `web/.../io/github/comdotlinux/stouch/ui/` | `ScreenView` (the page), `Dashboard` (cards and gauges) |
| `web/.../de/freaklamarsch/systarest/` | SystaPi's S-Touch core, plus `STouchCanvas` and `ScreenTexts` |
| `deploy/pi/` | Compose file, deploy script, systemd units, their bats tests |
| `cloudflare/` | Sign-in page, Apple OIDC bridge and names Workers, `manage-access.sh` |
| `loadtest/` | Viewer load test on the Pi and its results |
| `scripts/` | `pi-deploy-image.sh`: build and push an image from a laptop |
| `docs/` | Auth design (`auth-cloudflare.md`), Pi WiFi notes, SystaPi's javadoc |
| `helpers/`, `resources/`, `SystaPi_files/` | SystaPi's material; `resources/protocols.md` has its protocol notes |

`AGENTS.md` holds the design and the rules, and each directory has its own `AGENTS.md` guide. The details are in `docs/`: `readings.md` (the menu readings), `raspberry-pi.md` (the Pi), `ci.md` (CI and repo settings) and `status.md` (the dated log of what was built and verified).

For Claude Code, `.claude/settings.json` turns on three plugins for this project: `caveman` (short answers), `ponytail` (the smallest complete change) and `i-have-adhd` (answers shaped for action: the next step first, numbered steps). Claude Code uses the file only after you trust the folder, and it does not download the plugins. Install each one once per clone:

```
claude plugin install caveman@caveman --scope project
claude plugin install ponytail@ponytail --scope project
claude plugin install i-have-adhd@i-have-adhd --scope project
```

A plugin runs code on your machine, so each one is pinned to the commit of a release the owner has looked at: caveman v5.1.0, ponytail v5.3.3 and i-have-adhd v0.5.0 (the `ref` values in the file; a pin by commit needs Claude Code 2.1.324 or newer). Read the source first: `JuliusBrussee/caveman`, `DietrichGebert/ponytail` and `ayghri/i-have-adhd` on GitHub. To move to a newer release, change the `ref` to that release's commit. `OWNER-TODO.md` lists the owner's setup steps.

## Safety rules

- Every tap changes the real heating for the whole house. Ask before sending any tap that is not part of a menu reading.
- Never log or print the S-Touch UDP password (`DeviceTouchDeviceInfo.password`).
- Never commit captured controller resources or menu recordings (`tour-record*/`). They are Paradigma's bitmaps.

## Credits and license

- [SystaPi](https://github.com/beep-projects/SystaPi) by beep-projects reverse-engineered the S-Touch protocol. Its S-Touch core (`FakeSTouch`, `FakeSTouchDisplay`, `STouchProtocol`, `DeviceTouchSearch`, `RTree`, `RTreeNode`, `ColorNamer`) and their tests are included with small changes. SystaPi's REST server is not. Its README is kept as [`SYSTAPI.md`](SYSTAPI.md).
- The service interface (UDP 7260) follows the protocol notes of [mpetereit/Paradigma_SystaComfort_II](https://github.com/mpetereit/Paradigma_SystaComfort_II).
- Weather data by [Open-Meteo](https://open-meteo.com/), CC BY 4.0.
- The web UI uses only Vaadin's free components (`vaadin-core`, Apache-2.0).

Based on SystaPi commit `827b95b` (2026-04-03). Changes are not sent upstream. Files in SystaPi's package, as required by GPL-3.0 section 5a (each modified file carries a dated notice):

| File | Change |
|---|---|
| `DeviceTouchSearch.java` | Modified 2026-12-05: unicast discovery to `STOUCH_TARGET_IP` |
| `FakeSTouch.java` | Modified 2026-12-05: fonts and symbols on `STouchCanvas`, resource upload, no UDP password in the debug line. Modified 2026-12-07: a tap is held for 3 replies, no finger down on connect |
| `FakeSTouchDisplay.java` | Modified 2026-12-05: text anchor from style bits `0x30`, font type, symbols, canvas pixels |
| `STouchProtocol.java` | Modified 2026-12-05: texts keep their raw bytes for drawing |
| `tests/FakeSTouchTest.java` | Modified 2026-12-06: loads its dumps as classpath resources |
| `STouchCanvas.java`, `ScreenTexts.java`, `STouchCanvasTest.java` | New 2026-12-05 |
| `FakeSTouchPressTest.java` | New 2026-12-07 |

Licensed under the GNU General Public License v3.0 or later, as SystaPi is: see [`LICENSE`](LICENSE).
