# Status log (since 2026-12-05)

Moved here from the root `AGENTS.md` on 2026-12-11, restructured on 2026-12-11, facts unchanged. Paths are from the repository root.

A new entry goes at the end, with its date and what was and was not verified.

## Index

Dates in parentheses: the entry has no date in its text; it is filed under the log's start date.

| Date | Entry | State |
|---|---|---|
| (2026-12-05) | [Read-only spike](#read-only-spike) | done |
| (2026-12-05) | [Vaadin starter](#vaadin-starter) | done |
| (2026-12-05) | [SystaPi core embedded](#systapi-core-embedded) | done |
| (2026-12-05) | [Session, lock and screen view](#session-lock-and-screen-view) | done, verified read-only against the controller |
| (2026-12-05) | [Style to alignment](#style-to-alignment) | done |
| 2026-12-05 | [Pixel-true screen](#pixel-true-screen) | done, verified live 2026-12-05 |
| 2026-12-05 | [Dashboard and menu tour](#dashboard-and-menu-tour) | done, verified live 2026-12-05 |
| 2026-12-05 | [Docker images](#docker-images) | done, the Gradle image not started yet |
| 2026-12-05 | [German and English UI](#german-and-english-ui) | done, verified live 2026-12-05 |
| (2026-12-05) | [Gradle replaces Maven](#gradle-replaces-maven) | done |
| (2026-12-05) | [Values file and idle footnote](#values-file-and-idle-footnote) | done |
| 2026-12-05 | [Day names translated](#day-names-translated) | done, verified live 2026-12-05 |
| 2026-12-05 | [Reading indicators](#reading-indicators) | done, verified live 2026-12-05 |
| 2026-12-05 | [Running on rpi0h](#running-on-rpi0h) | done, verified there 2026-12-05 |
| (2026-12-05) | [First real tap through the web UI](#first-real-tap-through-the-web-ui) | open |
| (2026-12-05) | [Take control banner](#take-control-banner) | done |
| (2026-12-05) | [Browserless UI tests](#browserless-ui-tests) | done |
| 2026-12-05 | [Readings stop in the hot water program screens](#readings-stop-in-the-hot-water-program-screens) | open, keep watching |
| 2026-12-06 | [Tank pages 2 to 4](#tank-pages-2-to-4) | done |
| 2026-12-06 | [Auth proxy in front of the Pi](#auth-proxy-in-front-of-the-pi) | done |
| 2026-12-06 | [One top card and log dialog](#one-top-card-and-log-dialog) | done, verified on the Pi |
| 2026-12-06 | [Auth live on the Pi](#auth-live-on-the-pi) | done, live on the Pi 2026-12-06 |
| 2026-12-06 | [Reading progress for every viewer](#reading-progress-for-every-viewer) | done, not yet verified on the Pi |
| 2026-12-07 | [Tap held like a finger](#tap-held-like-a-finger) | done, not yet verified on the Pi |
| 2026-12-07 | [Repeat a tap hidden by a clock redraw](#repeat-a-tap-hidden-by-a-clock-redraw) | done |
| 2026-12-07 | [Own sign-in page](#own-sign-in-page) | done |
| 2026-12-08 | [Greeting by name](#greeting-by-name) | done, not yet on the Pi, not deployed |
| 2026-12-09 | [Live values from UDP 7260](#live-values-from-udp-7260) | done, not yet on the Pi, not deployed |
| 2026-12-09 | [Fault pages in the tour](#fault-pages-in-the-tour) | done, on rpi3h since 01:26 |
| 2026-12-09 | [Fault badges and reading schedule](#fault-badges-and-reading-schedule) | done, not yet on the Pi, not deployed |
| 2026-12-09 | [Asterisk on menu values](#asterisk-on-menu-values) | done, not yet on the Pi, not deployed |
| 2026-12-09 | [Asterisk moves to the key](#asterisk-moves-to-the-key) | done, not yet on the Pi, not deployed |
| 2026-12-09 | [Status word and bar colour](#status-word-and-bar-colour) | done, deployed the same day |
| 2026-12-11 | [Pi follows the main image](#pi-follows-the-main-image) | done, installed on rpi3h 2026-12-11, timer enabled |
| 2026-12-11 | [S2 and tank target live](#s2-and-tank-target-live) | done, on rpi3h since 17:14 |
| 2026-12-11 | [Solar today, hot water target and boiler status live](#solar-today-hot-water-target-and-boiler-status-live) | done, on rpi3h since 18:53 |
| 2026-12-11 | [Restart keeps the whole-run times](#restart-keeps-the-whole-run-times) | done, on rpi3h since 21:01 |
| 2026-12-11 | [Short reading reads only Faults](#short-reading-reads-only-faults) | done, not yet on the Pi |
| 2026-12-11 | [Metrics through Alloy on the Pi](#metrics-through-alloy-on-the-pi) | done on rpi3h 2026-12-11 |
| 2026-12-11 | [Container names in Grafana](#container-names-in-grafana) | done on rpi3h 2026-12-11 |
| 2026-12-12 | [Redrawn texts no longer stop a reading](#redrawn-texts-no-longer-stop-a-reading) | done, not yet on the Pi, not seen on the controller |
| 2026-12-12 | [Out of memory ends the process](#out-of-memory-ends-the-process) | done, not yet on the Pi |
| 2026-12-12 | [Pages without a browser no longer fill the heap](#pages-without-a-browser-no-longer-fill-the-heap) | done, not yet on the Pi |
| 2026-12-12 | [Log lines for the stored wish and the cause of control](#log-lines-for-the-stored-wish-and-the-cause-of-control) | done, not yet on the Pi |
| 2026-12-12 | [Restart when the app hangs](#restart-when-the-app-hangs) | done, not yet on the Pi |
| 2026-12-12 | [Waiting page while the app restarts](#waiting-page-while-the-app-restarts) | done, not deployed |
| 2026-12-19 | [Boiler fault live, hourly short readings](#boiler-fault-live-hourly-short-readings) | done, not yet on the Pi |
| 2026-12-20 | [Commit in the image and in Grafana](#commit-in-the-image-and-in-grafana) | done, not deployed |
| 2026-12-21 | [Heating schematic above the cards](#heating-schematic-above-the-cards) | done, not deployed |
| 2026-12-31 | [Admin area with user management](#admin-area-with-user-management) | deployed, checks A and B not complete |
| 2027-01-01 | [App log file on the Pi](#app-log-file-on-the-pi) | on rpi3h since 2027-01-01 |
| 2027-01-02 | [Worker addresses beside the own domain](#worker-addresses-beside-the-own-domain) | written into the configs, nothing changes live |

## Open

- [ ] [First real tap through the web UI](#first-real-tap-through-the-web-ui): ask first.
- [ ] [Readings stop in the hot water program screens](#readings-stop-in-the-hot-water-program-screens): keep watching.

## 2026-12-05

Entries with no date in their text are filed here, under the log's start date.

### Read-only spike

Done. Run from the laptop.

- Connect, load, object tree with live room/outside temperature, disconnect.
- All via SystaPi from the laptop.

### Vaadin starter

Done.

- Vaadin starter scaffolded in `web/`.

### SystaPi core embedded

Done.

- Embed SystaPi core in `web/`.
- build-helper extra source root.
- Compiler `<includes>` keep REST classes out.
- jakarta.json-api only.

### Session, lock and screen view

Done. Verified read-only against the controller.

- Session service.
- Lock service.
- Screen view (shared signals + `@Push`).
- `@PWA`, mobile layout.

### Style to alignment

Done.

- Style→alignment: bits `0x30` of the style (upstream `FakeSTouchDisplay`).

### Pixel-true screen

Done. Verified live 2026-12-05.

- Pixel-true 320x240 screen (PNG data URL + text list beside it).
- Decided 2026-12-05: make FakeSTouch report an outdated resource checksum (`SYSTEM_GETRESOURCEINFO`), so the controller uploads its fonts and symbols (`SYSTEM_ERASERESOURCE` / `FLASHRESOURCE` / `ACTIVATERESOURCE`), capture them, then render `DRAWSYMBOL` / `SETFONTTYPE` with the real bitmaps.
- Unknown whether V2.16.1 uploads.
- Read-only, no taps.

### Dashboard and menu tour

Done. Dashboard of all measurements, verified live 2026-12-05.

**Dropped**

- The portal redirect (UDP 22460) was dropped.
- The wavlink has no DNS override.
- Its static WAN form rejects any IP ending in `.1`.

**How the tour works**

- Instead `stouch/MenuTour` walks the value screens with navigation taps only.
- Since 2026-12-06, now every 2 h, see `docs/readings.md`.
- Only while connected and nobody holds the edit lock.
- The tour holds the lock as `ControllerSession.TOUR`.
- It starts only once the font upload is done.
- It taps only recorded button ids, only once the screen has settled and shows that button.
- It stops on anything unexpected.
- A lost tap is repeated once when the screen has not changed at all 3 s after it, whether or not packets keep arriving.
- A tap normally answers in 270-800 ms.
- Any change counts as the answer, so a repeat never lands on the next screen, also not on a paging screen with the same title and buttons.
- A failed tour goes on after 1 min in the section that failed (see `docs/readings.md`).
- Each read checks the screen's first text exactly ("Heating circuit", not the main menu's "Heating"; titles seen 2026-12-07) and stops on another.
- An empty screen (no buttons, a new session before the controller draws) never counts as settled ("nothing drawn at step N").
- The tour ends on the main menu.

**Dashboard**

- Layout: Hot water full height on the left, the other four cards 2x2 on the right.
- Icon animations off under `prefers-reduced-motion`.
- `ui/Dashboard` turns the texts into cards with gauges.
- The live controller screen is shown only to the lock holder.

### Docker images

Done. Builds (2026-12-05). The Maven equivalent was verified live; the Gradle image not started yet.

- `./gradlew -Pnative bootBuildImage` (Paketo, GraalVM) builds.
- `-H:+AddAllCharsets` sits in `META-INF/native-image/io.github.comdotlinux/systa-web-charsets/`, because Spring AOT overwrites `.../systa-web/native-image.properties`.
- JVM fallback: `docker build -f web/Dockerfile .` from the repo root.
- Run with `--network host -e STOUCH_TARGET_IP=192.168.10.100`.
- Add `-e SERVER_ADDRESS=0.0.0.0` only behind the auth proxy.

### German and English UI

Done. Verified live 2026-12-05.

- German (default) and English UI.
- `vaadin-i18n/translations*.properties` (`translations.properties` = German).
- `ScreenView` rebuilds on `localeChange`.
- Controller words (Comfort, On, Heating program N, ...) are mapped in `Dashboard.word`.
- Day names are not yet.
- DE/EN and light/dark switches top right, kept in localStorage (`systa.lang`, `systa.theme`).
- A banner asks for English controller labels when expected labels are missing (`Dashboard.labelsMissing`).
- Gauges fill in with an overshoot on load (CSS `@property --k`).

### Gradle replaces Maven

Done.

- Gradle 9.9.3 with version catalog replaces Maven.
- 29 tests passed under both before the switch.

### Values file and idle footnote

Done.

- Values file for development (`stouch.values-file`).
- Idle status footnote: the official app needs its own access and the controller's WiFi.

### Day names translated

Done. Verified live 2026-12-05.

- Day names in timelines translated (`controller.day.*`, Mo Di Mi Do Fr Sa So).
- Light and dark mode seen in the browser.
- The gauge fill-in animation not checked.

### Reading indicators

Done. Verified live 2026-12-05.

- While the tour reads, Take control is disabled (the tour holds the lock).
- A small arrow circles each card icon (since 2026-12-06, replacing a dimming overlay and a card shimmer; static under `prefers-reduced-motion`).
- Screen readers hear "Werte werden aktualisiert…".
- Upstream `FakeSTouch` no longer prints the UDP password in its debug line.

### Running on rpi0h

Done. Full reading verified there 2026-12-05 (79 s).

- Running on the Pi (`rpi0h`) as an extracted jar with systemd.

### First real tap through the web UI

Open.

- First real tap through the web UI.
- Ask first.

### Take control banner

Done.

- Take control hides the cards and shows the native screen under a moving hazard-stripe banner ("Here be dragons" / "Betreten auf eigene Gefahr!").
- Tooltips on the header switches.
- Full width.

### Browserless UI tests

Done.

- Browserless UI tests (Vaadin 25.3 contexts API) in `web/src/test/java/.../stouch/ui/`.
- `ScreenViewTest`, `DashboardCardsTest`, page object `HeatingPage`.
- `FakeController`: signals behind a `@MockitoBean ControllerSession`, so no test ever reaches the controller.
- 75 tests.

### Readings stop in the hot water program screens

Open. Keep watching.

- Since 2026-12-05 23:10 readings stop in the hot water program screens (steps 8-18, "the screen did not change after the tap").
- On both bands, with and without the repeat, no beacon loss.
- Complete readings again at 23:50, 00:08 and later (5G moved off DFS channel 116 to 36).
- Keep watching.
- Next: log every tour tap and look at what the program screen does.

## 2026-12-06

### Tank pages 2 to 4

Done. Recorded with `STOUCH_RECORD_DIR` on the Pi.

- The tour also reads Tank pages 2-4 (next page = button 5).
- Values: heating water S1 and drinking water S2 (temperature and flow), hot water outlet TWW, maximum drinking water flow.
- They show on the Tank and Hot water cards.
- Two-line labels are paired with `Dashboard.under`.

### Auth proxy in front of the Pi

Done (2026-12-06).

- Cloudflare Access + tunnel at `https://wds3331.munich-tech.de`.
- HA later.

### One top card and log dialog

Done. Verified on the Pi in desktop and phone layout, light and dark.

**Top card**

- Status with dot.
- Last read with "(x minutes ago)" from `ControllerSession.minutesSinceRead`.
- Read now button via `ControllerSession.readNow()`.
- Control text only when someone else holds the lock.
- Take control pill.
- Log/language/theme switches.

**Other**

- Log dialog of the last 100 session events (`ControllerSession.events()`).
- Stored dark scheme applied by an inline head script in `Application.configurePage` (no light flash).
- A page reload keeps the session for 10 s (`VIEWER_GRACE`) instead of disconnecting mid font upload.

### Auth live on the Pi

Done. Live on the Pi 2026-12-06.

**Login**

- Cloudflare Access with Google, Apple and email PIN.
- Apple goes through the OIDC bridge Worker in `cloudflare/apple-bridge/`, host `wds3331-login.munich-tech.de`.
- Unknown emails get the deny page.

**In the app**

- `CloudflareAccessFilter` runs before Spring Security.
- It accepts the `Cf-Access-Jwt-Assertion` only from the Pi's own address or loopback (cloudflared).
- It checks iss/aud/exp against the team JWKS.
- `EditLock.acquire/renew` and `readNow()` require ROLE_ADMIN (TOUR exempt).

| Who | Gets |
|---|---|
| Viewers | ROLE_USER |
| `/elevate` with the admin AUD | an admin elevation stored in the HTTP session for 15 min |
| Home LAN (`systa.lan-cidr`) without a token | view only |
| Anything else | 403 |

**Open**: LAN operate, PWA behind Access.

**Verified live**: Google and Apple login, unknown email blocked, LAN view only.

### Reading progress for every viewer

Done. Not yet verified on the Pi.

**What viewers see**

- Every viewer sees a wanted reading from Read now (or a due reading) to its end.
- `ControllerSession.phase()` (`IDLE / CONNECTING / LOADING / READING`, set by the worker each tick) drives:
  - the card arrows;
  - the status line ("Verbinde mit der Steuerung…", "Steuerung lädt Schriften … 45 %", "Werte werden gelesen…");
  - a disabled ⟳ ("Wird gerade gelesen").
- A stopped reading (`ControllerSession.stopped()`) shows a warning notification once on every open page ("Lesen abgebrochen (Schritt 15). Die Werte von 16:26 bleiben stehen.").

**Tap log**

- Logger `io.github.comdotlinux.stouch.MenuTour.taps` writes one INFO line per tour tap.
- The INFO line holds: step, button, the button the display found at the tap's x/y as `(display: N)`, screen before, ms since the last packet, whether and when the screen changed, the screen after.
- On a stop it writes one WARN line with all screen texts and buttons.
- Silence it with `logging.level.io.github.comdotlinux.stouch.MenuTour.taps=error`.

**Log dialog**

- It shows the progress: one line per screen read (`Read "Heating circuit" (step 5 of 48)`).
- Font upload at 25/50/75 %.
- On a stop: its step, screen title and last tapped button.
- A "did not settle" stop lists the texts that changed between the last two screens.

## 2026-12-07

### Tap held like a finger

Done. Not yet verified on the Pi.

**What changed**

- A tap is held like a finger, for 3 replies (`FakeSTouch.PRESS_REPLIES`).
- Then it is released (-1, -1, -1) inside the reply that carries the last press, under the display's lock.
- `connect()` starts with no finger down.

**Why**

- The S-Touch app in the recorded `s-touch-test-communication.h` holds a tap for 2-6 replies, mostly 3.
- The controller polls every ~50 ms meanwhile.
- Upstream sent the press in one reply and reset the state after sending any reply.
- That could also erase a tap set between building and sending a reply, before any reply carried it.

**Pi link that night**

- wlan1 at -84 dBm.
- Beacon loss counter 10630 in 34 h.
- Power save was on (now off, `docs/pi-wifi-tuning.md`).

### Repeat a tap hidden by a clock redraw

Done. (Filed under 2026-12-07, the only date in its text.)

- A tap hidden by a clock redraw is repeated (at most 2x) when the screen still has exactly the buttons it had at the tap.
- The steps after it run again.
- Since 2026-12-07 each screen replaces its dashboard values as soon as it is read (`ControllerSession.keepScreen`; the boiler meter history when that screen is read).
- A stopped reading keeps what it read.
- Only complete readings set the last read time and `readings.jsonl`.

### Own sign-in page

Done.

**Sign-in page**

- Own sign-in page instead of Cloudflare's Access login.
- `SignInPage` serves `anmelden.html` (static, outside Vaadin) at `/anmelden` and `/login` without a token.
- A Cloudflare redirect rule (runs before Access) sends everyone without a `CF_Authorization` cookie there.
- Its buttons go to `/signin/{apple,google,email}`: three Access apps with one login method each and instant auth (same viewer policy).
- A new public path needs an Access bypass destination AND the tunnel's public ingress path regex (the tunnel checks Access itself).

**Admin mode**

- "Log in as admin" opens the same page at `/admin` (admin mode, served by `SignInPage`).
- Since 2026-12-09 it says "Admin-Anmeldung" under an "Nur für Admins" badge and has a warm frame.
- It has the same button labels as the normal login.
- It shows two cards, Take control and Read now, instead of the five value cards.
- `viewer-only` / `admin-only` classes switch the texts.
- The script keeps the method last clicked on either page in localStorage `systa.login`.
- On `/admin` it only shows that button (marked "Zuletzt benutzt"), with the other two folded into a "Andere Anmeldeart" `<details>`.
- The remembered method is a hint per browser that decides nothing.
- The normal login always shows all three.
- Take control and Read now send a viewer straight here, no dialog first, so the page also says "Not an admin yet? Ask the admin to promote you."
- Its buttons go to `/elevate/{apple,google,email}`: three admin Access apps with one login method each, instant auth and deny URL `/?admin=denied`.
- Their AUDs elevate only on those paths (`systa.access.admin-aud` is a list, with the old `/elevate` AUD).

**Details and look**

- Every id, rule and the revert: `cloudflare/login-page/redirect-rule.md`.
- The app's look follows the page (warm colour field, serif headings, glass cards, line icons).

## 2026-12-08

### Greeting by name

Done. Not yet on the Pi, not deployed.

**Greeting**

- "Hallo Anna" / "Hello Anna" at the start of the top card's status line, only on that person's page.

**Name order**

1. `Names`: Workers KV namespace `wds3331-heating-system-names`, key = lower-case email.
2. Else the provider name `CloudflareAccessFilter.Login.providerName` (the JWT's `custom.name`; the Apple bridge now passes Apple's first-sign-in `user` name as `name`).
3. Else the email before @.

**How `Names` reaches KV**

- Read and written only through the names Worker `cloudflare/names-worker/` (`GET`/`PUT /names/<email>`).
- The Worker sits behind an Access app with Service Auth and checks the Access JWT itself.
- The app sends the service token headers `CF-Access-Client-Id`/`-Secret`.
- 3 s timeout, cached 10 min.
- Off unless `SYSTA_NAMES_URL`, `SYSTA_NAMES_CLIENT_ID` and `SYSTA_NAMES_CLIENT_SECRET` are set.
- A failure only logs a warning.

**Name dialog**

- Without a KV or provider name a logged-in person gets a dialog once ("Wie dürfen wir dich nennen?").
- Save writes KV for their own email.
- "Später" sets localStorage `systa.name-asked`.

**Owner tools**

- `manage-access.sh view|admin <email> [name]`, `name <email> <name>`, `unname <email>`, `list` with names, also of people in no group (direct on KV with the owner's `cf` login).
- Owner steps (namespace, Access app + service token, Worker deploy, `/etc/systa-web/names.env`, Google/Apple claim, reverts): `cloudflare/names.md`.

## 2026-12-09

### Live values from UDP 7260

Done. Not yet on the Pi, not deployed.

**Source**

- Live values from the controller's service interface, UDP 7260 (`LiveValues`, `ServiceFrames`).
- Protocol from github.com/mpetereit/Paradigma_SystaComfort_II.

**What the app sends**

- Only the start frames `17`, `1c0c18`, `14`, every 50 s.
- Each is `<UDP password>\n` + length, command, checksum.
- Never `16`, the bus monitor: it makes the S-Touch screen redraw, so the tour never settles.
- The controller then streams a round of blocks every ~10 s.

**Read from the blocks** (offsets checked against the tour on 2026-12-09)

- Outside, room, room target.
- Hot water (also the dashboard's "buffer top").
- Buffer middle and bottom, buffer target.
- Boiler flow and return.
- Operating hours, starts.
- Collector, solar total.
- Maximum drinking water flow.

**Still from the tour**: everything else (hot water target, programs, faults, pressure, flows, solar today).

**How the app uses them**

- The values go out at most once a minute (`ControllerSession.live()`).
- The dashboard uses a live value where it is newer than its screen.
- The heating card (all live) shows the live time, the top card "Live-Werte HH:mm:ss".
- After 3 min without data they are stale, and the dashboard shows the tour's values again.
- Discovery runs again after 2 min without data.
- The gauges read live values first and register once.
- The boiler meter history gets the live counters once an hour.
- While a tour runs, every monitoring frame goes to `live-frames.jsonl` next to the values file (kept 7 days), to decode more blocks later.

**Other**

- Off with `stouch.live=false`.
- Tests mock `LiveValues` or use a fake controller on localhost.
- The tour schedule is unchanged.
- The password is never logged.

### Fault pages in the tour

Done. On rpi3h since 01:26. The first reading with it completed at 06:24 with one tap on the Faults row, all 5 pages dashes.

**Route**

- The tour also reads the fault pages, as the last section "Faults" (8 taps, 13 steps; the route is 61 steps).
- Steps: main menu System (button 35), the Faults row of the System list, OK (22), then 5 pages with next (5), back with 8.
- Recorded with `STOUCH_RECORD_DIR` on the Pi.
- The list is one button 21 whose middle is the Monitoring row.
- So that step taps the owner's recorded point (74, 146) inside it (`MenuTour.Press` with x/y).
- The tour stops instead when the point lies outside the button.

**Checks**

- All 5 pages have the title "System".
- A read also checks the second text, the label ("Sensor fault", "Boiler fault", "Solar fault", "Fault hot water", "Message hot water").
- It stops on another (`expected "Boiler fault" under "System", ...`).

**Badges**

- Each card shows its fault pages as badges in its title row (`Dashboard.faultBadge`; first a line at the card's end, moved the same day).
- "Keine Störung" / "No fault" while the value is only dashes ("--", "----").
- Else "Störung" / "Fault" and the value as sent (not localized), red as a warning (`fault-badge warning`).
- Message hot water shows "Meldung" / "Message" and the text; no badge for dashes.
- On Hot water, a second badge (Message hot water) wraps under the title on a 3-column card.

| Fault page | Card |
|---|---|
| Sensor fault | Heating and Tank |
| Boiler fault | Boiler |
| Solar fault | Solar |
| Fault hot water | Hot water |
| Message hot water | Hot water, only when it shows a message |

**Notes**

- Only empty pages were seen, a real fault's format is unknown: every text after the label counts (`HeatingValues.fault`).
- The fault pages count for the card's read time and arrow, so every card's arrow stops only after the last section.
- A Faults section skipped after 3 failed attempts leaves the run incomplete like any other section.

### Fault badges and reading schedule

Done. Not yet on the Pi, not deployed.

- The fault status moved from a row in each card's body to small badges in its title row (`Dashboard.faultBadge`, `.card-head`).
- They wrap under the title on a narrow card; the read time keeps its place.
- Readings every 2 h instead of 6 h (`stouch.tour-every`); the sign-in page says the same.
- Later that day: opening the page no longer starts a reading (`stouch.fresh-for` and the page visibility tracking are gone).
- The 2 min countdown now comes before the scheduled reading while a page is open.
- Then: opening a page reads the menus again, but only when the live values have stopped for 5 min and the menus were not read in that time (`stouch.live-stale-for`).

### Asterisk on menu values

Done. Not yet on the Pi, not deployed.

**The mark**

- While live values are fresh, every dashboard value that still comes only from the menus carries a small "*" (`Dashboard.menu` / `shown`, class `menu-mark`, title and aria-label "read from the menus, not live").
- Marked: gauges, rows, targets, chips, timeline labels, tank layers, the controller facts; per start when hours or starts are from the menus.
- Not marked: the fault badges or the starts per day/week.
- No asterisks while live is stale or off.

**Card times**

- A card with any live value shows the live time, the menus' time in its tooltip ("Menus read 09:26").

**Top card**

- It says "* read from the controller's menus every 2 hours" (`menu.note`) and starts with "Temperatures and counters come live from the controller every minute." (`live.every`) only while live values are fresh (`LiveValues.fresh`, the same test as the asterisks).

**Code**

- The markers (`MENU`, `LIVE`) are UI-only suffixes inside `Dashboard`.
- `shown` strips them and sets the card's live time only for a live value it actually shows.

**Test order fix**

- The cross-window UI test failures came from the test order, not timing.
- Every Spring test context created a browserless application context.
- Each registers a JVM-wide signal environment, and the newest gets every effect.
- So SecurityHttpTest's or ContainerAccessTest's context took the story windows' effects.
- The bean is `@Lazy` since 2026-12-09 (`BrowserlessContextConfiguration`).
- Reproduced and fixed with JUnit's random class order.
- `looksAgainUntil(condition)` (up to 2 s) stays at a few steps.

### Asterisk moves to the key

Done. Not yet on the Pi, not deployed.

**The mark**

- The "*" moved from the value to its key: row label, gauge caption, chip, timeline label, beside a fact's icon.
- A tank layer has no key and keeps it.
- As large as the label in the muted colour (`Dashboard.withMark`, `.menu-mark`).
- The same items are marked.
- The note "* not live, from the menus; so are fault badges and starts per day and week." (`menu.note`) is a line of its own.

**Wording** (shortened later on 2026-12-09 for the phone)

| Text | Key | Shown |
|---|---|---|
| "Most values are live, updated every minute." | `live.every` | only while live values are fresh |
| "Menus are read every 2 hours." | `tour.every` | always |

- The countdown, the 5-minute rule and the retry are only in the hover text of that line (`tour.details`, class `every`).
- A failed reading is retried after a minute only while a page is open.

### Status word and bar colour

Done. Deployed the same day.

**Status word**

- The top card's status word is Busy (anybody has control, this tab too, or a reading runs), Idle, or Error (controller busy or unreachable).
- "Live" is not a status word any more; it only means the live values.

**Bar colour**: the bar's colour (dot and corner glow) says whose control it is.

| Colour | Whose control | Class |
|---|---|---|
| blue | idle | |
| green | this tab | `bar.mine` |
| red | someone else (a reading by the app itself is not a person) | `bar.other` |
| amber | trouble | `bar.warn` |

**Notes and tooltips**

- The idle note beside the status says "Admins can open the official app's screen with Take control."
- The reason: the official app cannot reach the controller while the Pi is on its cable.
- No tooltip on Take control and Read now while someone else has control: the button is off, the status text says why.
- The admin tooltip only on an active button.

## 2026-12-11

### Pi follows the main image

Done. Installed on rpi3h 2026-12-11, timer enabled.

**What**

- The Pi follows `ghcr.io/comdotlinux/systa-web:main`.
- `systa-deploy follow` runs as unit `systa-deploy.service`, from `systa-deploy.timer` every 5 min.
- It pulls `:main` with a read-only token in `/etc/systa-web/ghcr` (`DOCKER_CONFIG`; the owner places it, agents never read it).
- It deploys `ghcr.io/...@sha256:<digest>` when the digest differs from `/var/lib/systa-deploy/main-seen`.

**Health check and rollback**

- The health check needs the container on the new image and `/internal/busy` answering exactly `busy` or `idle` (`curl -f`).
- A failed deploy is rolled back to the container's previous image.
- When that already is the new one (power lost mid-check), it is rolled back to the last other `ok` image in `deploys.log`.
- A digest counts as seen after its second failed attempt (`attempts`), so a broken image is not retried every 5 min.
- Still busy after 15 min leaves it unmarked.

**Guards**

- While the unit `systa-web` is active, `follow` does nothing (exit 0; the owner disables the timer before the systemd fallback).
- It never starts a missing container (logs, exit 1).
- `systa-deploy <image-ref>` deploys any ref that has the form of an image reference: only the characters are checked, there is no list of allowed images.
- `systa-deploy <image-ref>` is for the laptop and a manual rollback; it refuses while the unit is active and never touches `main-seen`.
- It uses `/etc/systa-web/ghcr` when `DOCKER_CONFIG` is unset (sudo drops it).
- `flock /run/systa-deploy.lock` keeps the timer and the laptop apart.
- `deploys.log` there lists every attempt (rollback targets).
- It warns below 5 GB free and never removes images; pruning is the owner's (`deploy/pi/README-container.md`).

**Tests**

- `bats deploy/pi/test/` (fake docker, curl, systemctl, sleep, df), in the bats CI job.

**Deterministic layers**

- The `web` job tars the jar's layers deterministically (`--sort=name`, fixed `--mtime` 2026-01-01, owner 0).
- So the four COPY layers keep their diff IDs between builds (measured on the laptop 2026-12-11).
- The `RUN useradd` and `WORKDIR` layers still differ.
- No build cache is used.

**Not yet seen**

- Whether GHCR then reports "Layer already exists" for them, so later pulls are small.
- The image installed on 2026-12-11 was built before this change, so the next publish sends the layers once more.

**Known limit**

- A laptop tag pushed again rolls back to the last other good image.

**Token**

- On the Pi the token (classic, `read:packages`, placed by the owner) expires about 2027-12-11.
- Then the timer fails to pull and the Pi keeps its image.

**First switch, 2026-12-11 01:09-01:16**

| Step | Time |
|---|---|
| Pull of about 100 MB | 2 min |
| Kiri created the container | about 4.5 min |
| App start | 37.6 s |
| Down | about 5.5 min |

- `compose up -d` blocks while Kiri creates the container; the 120 s health wait starts after it.
- It runs `ghcr.io/comdotlinux/systa-web@sha256:0476337120e5...` (`tree-adf738a2f9ba`).

**Verified there**

- `DOCKER_CONFIG` works in the unit.
- The digest is there after a pull.
- A pass with nothing new takes under 2 s and leaves the container alone.
- `compose up -d` with an unchanged image reference does not restart it.

**Journal**

- A pass with nothing new writes nothing to the journal (`docker pull --quiet`).

### S2 and tank target live

Done. On rpi3h since 17:14 that day. `RES_OPTIONS` seen in the container. The S2 row not yet compared with a menu reading there.

**New live values** from UDP 7260, both big-endian tenths of °C:

| Value | Block and offset | Match |
|---|---|---|
| drinking water S2 | `14 01` @8 | within 0.1 in all 12 |
| tank target | `14 01` @22 | exact in all 12 |

- Matched offline against 12 complete readings (2026-12-09 to 2026-12-11) from `live-frames.jsonl` and `readings.jsonl`.
- The Hot water card's S2 row takes the live value while it is newer than the screen.
- The tank target has no row on the dashboard, so it is live only on its gauge `systa.temperature{sensor=tank_target}`.

**Still only from the menus**: hot water target, heating water S1, hot water outlet TWW, pressure, both flows, solar today, boiler status, operating mode, programs, faults.

**DNS fix**

- `deploy/pi/compose.yml` sets `RES_OPTIONS=single-request` for the app.
- On the Pi the first lookup of a name with IPv6 records waited 5 s: glibc asks A and AAAA at once, and one answer gets lost.
- That is longer than the names lookup's 3 s limit.
- Kiri does not pass `options` from the host's resolv.conf into the container, so glibc gets it from the environment.
- The Pi's own resolver got the same option on 2026-12-11 (NetworkManager, `ipv4.dns-options` on the WiFi profile).

### Solar today, hot water target and boiler status live

Done. On rpi3h since 18:53 that day. The first short reading there not yet seen.

- Three more values come live, and the 2-hourly reading got short.

**How they were found**

- Compared offline against 15 complete readings and the Pi's passive capture of the stream (`portal-capture`, 78,429 frames, 2026-12-09 to 2026-12-11).
- Nothing was sent to the controller.

| Value | Block and offset | Match with the menus |
|---|---|---|
| solar today | `0b 01` @22 BE16, whole kWh | 15 of 15 |
| hot water target | `0c 02` @8 + 2.0 | 12 of 12 |
| boiler status | `0c 02` @12 bit 1 | 15 of 15 |

- Solar today: values 0, 1, 12, 13; back to 0 at the controller's midnight, up in step with the total; the block comes every ~80 s.
- Hot water target: the stream has the set point of the program's phase, 55.0 or 52.0; the menus showed 57.0 or 54.0 in 12 of 12.
- Hot water target: it switches at the program's times.
- Hot water target: 0 while the program locks hot water; then the app has no target: NaN in the live values, no target on the gauge.
- Boiler status: set at each of the 52 times the start counter went up, 20 to 40 s before it.

**In no block**

- Heating water S1 and hot water outlet TWW: 15 distinct values each, no match in any encoding.
- The boiler pressure.

Both flows were 0 in 14 of 15 readings, so they cannot be told.

**Short reading**

- With that, Heating, Hot water, both times sections, Circulation and Solar hold nothing a short run needs (see `docs/readings.md`).
- Later that day the owner moved the boiler pressure to the daily whole run as well.
- Result: 16 taps every 2 h (to the menu 1, Tank 7, Faults 8) and 40 once a day, instead of 40 every 2 h.

**Known limit**

- When the live values stop between two runs, the screens a short run left out show values up to a day old until the next run, which is whole.

**Files**

- Scripts and logs: `.omc/research/live-probe-20261211/` (local).

### Restart keeps the whole-run times

Done. On rpi3h since 21:01 that day. A restart with the new values file not yet seen there.

- A restart alone no longer makes the next run whole.
- The values file also keeps the start of the last complete whole run and when someone last had control (`Saved.whole`, `Saved.control`).
- The control time is saved when control starts, when it ends and on shutdown, not on every tick.
- A values file from an older version has neither time (it kept the control time only in memory).
- So the first start of this version reads once whole, as without a values file.
- The gauges are loaded from the saved screens, so the boiler pressure stays after a restart and a short run.

### Short reading reads only Faults

Done. Not yet on the Pi. 2026-12-11, late evening, the owner's decision.

- The 2-hourly short reading reads only the fault pages: 9 taps (to the menu 1, Faults 8) instead of 16.
- Tank moved to the whole run (once a day, after someone had control, on Read now, without live values, when never read). Its values that do not come live (heating water S1, hot water outlet TWW, both flows) are read once a day, like the boiler pressure.
- The change is one flag: `MenuTour.SECTIONS`, Tank is no longer `always`.
- Nothing else in the code needed a change. A short run already keeps the screens it left out with their own read instant, so:
  - the Tank card's time is the live one with "Menus read" at the whole run's time in its tooltip (or the whole run's time without live values);
  - the tank pages' values keep the "*" while live values are fresh; live values carry none;
  - the gauges keep the tank pages' values from the whole run, as they keep the pressure;
  - a short run's line in `readings.jsonl` has the fault pages only.
- The note "* not live, from the menus; so are fault badges and starts per day and week." (`menu.note`) stays: it names no interval.
- The line "Menus are read every 2 hours." (`tour.every`) was no longer true and now says "Fault pages are read every 2 hours, the other menus at least once a day." (German: "Die Störungsseiten werden alle 2 Stunden gelesen, die übrigen Menüs mindestens einmal am Tag."). Its tooltip `tour.details` is unchanged.
- Tests: `MenuTourTest` asserts the short walk's 9 taps and that it reads Faults and no Tank page; `ControllerSessionTest` covers a short run that skips Faults and the gauges keeping the tank values; `DashboardCardsTest` covers the "*" and the Tank card's time after a short run.

### Metrics through Alloy on the Pi

Done on rpi3h, 2026-12-11, late evening (set up on the Pi by hand; this entry records it, not verified again from the repo).

- The app's `systa.*` metrics reach Grafana Cloud without a token of their own.
- Alloy on the Pi has an `otelcol.receiver.otlp` on `127.0.0.1:4318`; its metrics go through `otelcol.exporter.prometheus` to the existing `prometheus.remote_write`.
- `/etc/systa-web/grafana.env` holds `MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED=true` and `MANAGEMENT_OTLP_METRICS_EXPORT_URL=http://127.0.0.1:4318/v1/metrics`: no secret, no `MANAGEMENT_OTLP_METRICS_EXPORT_HEADERS_AUTHORIZATION`.
- The series arrive with `job="systa-web"`.
- Cost: the metrics depend on Alloy running. The direct route with the Authorization header still works (`docs/readings.md`, `OWNER-TODO.md`).
- Alloy also has `prometheus.exporter.cadvisor` (job `integrations/docker`, instance `rpi-3`). Containers appear by cgroup id only (`id="/system.slice/kiri.service/kiri/<container id>"`), no names: Kiri 0.3.2 ignores `cgroup_parent`, and cAdvisor does not recognise Kiri's cgroup layout. Socket access for Alloy (group `kiri`) was tried and taken back: it gave no names.
- A Grafana dashboard "WDS-Heating" (uid `wds-heating`) exists in the owner's stack.
- Backups on the Pi: `/etc/alloy/config.alloy.before-cadvisor-2026-12-11`, `/etc/alloy/config.alloy.before-otlp-2026-12-11`.
- Docs: `docs/readings.md` (Metrics and OTLP export), `docs/raspberry-pi.md` (Alloy), `OWNER-TODO.md` (Heating history in Grafana Cloud).

### Container names in Grafana

Done on rpi3h, 2026-12-11, 23:50. Checked in Grafana: both containers arrive with `name` and `image`.

- Grafana's Docker overview dashboard showed nothing for the Pi: its queries select on the label `name`, and cAdvisor in Alloy sees Kiri's containers by cgroup id only.
- Tried first, without result: Alloy in the group `kiri` (cAdvisor reaches the socket but does not recognise the cgroup layout; the access was taken back) and `--cgroup-parent` on a test container (Kiri 0.3.2 ignores it).
- Now `deploy/pi/systa-container-names.sh` (installed as `/usr/local/bin/systa-container-names`, started by `systa-container-names.timer` every minute, root) writes the Alloy module `/etc/alloy/container-names.alloy`: per running container one rule for `name` and one for `image`, matched on the cgroup id.
- `/etc/alloy/config.alloy` imports the module (`import.file "names"`) and sends the container metrics through it. Alloy needs no access to Kiri's socket.
- The file is rewritten only when the containers change; Alloy reloads it by itself. A container whose name or image holds a character outside letters, digits and `_.:/@-` gets no rule.
- The first version wrote a backslash in the rule's pattern, which `dash` on the Pi printed differently from `bash` on the laptop; Alloy refused the module for about a minute (host metrics and logs went on). The pattern now uses `[.]`.
- Backup of the config before the change: `/etc/alloy/config.alloy.before-names-2026-12-11`. Install and revert: `deploy/pi/README-container.md`.

## 2026-12-12

### Redrawn texts no longer stop a reading

Done, not yet on the Pi. Not seen on the real controller yet.

- Since 2026-12-11 21:16 every reading stopped with "the screen did not settle", about 2 changes a second and an empty `last change:`. The same happened from 2026-12-09 21:15 for about 25 hours and ended by itself.
- Cause in the app: the settle check compared `ScreenTexts.describe`, which lists the texts in the display's tree order. A text the controller draws again unchanged is removed and added again, so it moves in that order. The lines were the same, the string was not.
- `MenuTour.next` now sorts the lines of the description before it compares them. Test: `the_same_texts_drawn_again_in_another_order_do_not_keep_the_screen_from_settling`.
- Open: why the controller draws again. Either it sends its packets again on a weak link, or something on the screen changes only its colour. The S-Touch traffic on UDP 3477 is not captured, so this was not decided. If packets get lost, a reading can still stop with "the screen did not change after the tap".
- Ruled out: the font upload (the tour waits for its end), the deploys of that day, the live stream on UDP 7260 (no duplicate frames), the boiler state.

### Elevation log names the browser's session

Done, not yet on the Pi.

- On 2026-12-12 an admin had to press Take control and sign in twice: the log showed two elevations 5 s apart and control only after the second.
- Best fit, not proven: the elevation and the wish to take control both live in the HTTP session, and the browser came back from the first sign-in without that session (or the session had expired after `server.servlet.session.timeout=2m`).
- The line "Admin elevation for ... until ..." now ends with what the browser came with: its session, no session, or an expired or unknown session. The next repeated sign-in names the cause. No behaviour changed.

### Out of memory ends the process

Done, not yet on the Pi. The flags were tried on the laptop with a small program (JDK 25): dump written, process ended.

- 2026-12-12, about 07:59 to 09:03: the page was offline. The app ran out of heap (`-Xmx180m`), the web server's acceptor thread died, the process and the container stayed up, so compose's restart policy never acted. Ended by a `docker restart` by hand.
- The heap after garbage collection (Grafana, `jvm_memory_used_after_last_gc_bytes`) was flat at 30 MB from 23:45 to about 04:30, jumped to 101 MB before 05:00 and then rose by about 20 MB an hour. No log line at the jump, thread count flat at 27. The cause is open. The metric export ran the whole time, so it is unlikely.
- `web/Dockerfile.pi` now starts the JVM with `-XX:+ExitOnOutOfMemoryError`, `-XX:+HeapDumpOnOutOfMemoryError` and `-XX:HeapDumpPath=/var/lib/systa-web/heapdumps`: the next time the process exits, compose starts it again, and the dump shows what filled the heap.
- `HeapDumps.tidy()` runs at each start: it creates the directory, renames a new `java_pid2.hprof` to `heap-<time>.hprof` and deletes the oldest dumps until at most 3 GB are left.
- A heap dump holds everything the app had in memory, also its secrets and people's names. The dumps stay on the Pi in the app's state directory; never copy one into the repo or attach one to an issue.

### Pages without a browser no longer fill the heap

Done, not yet on the Pi. Verified with browserless tests only.

- Measured on the Pi on 2026-12-12 with class histograms: after the owner's tab had left the page and was later closed, the server still held 1 HTTP session, 1 Vaadin session, 1 push connection, 2 pages (`UI`, `ScreenView`, `Dashboard`). Between 15:31 and 15:36 `StateNode` grew from 18,855 to 20,575, `ListAddChange` from 23,170 to 25,380, `Span` from 7,533 to 8,223, the live heap from 51.5 MB to 54.1 MB: about 370 nodes a minute that were never sent and never freed. That is the night's out of memory (see the entry above).
- Why they grew: every live round has a new time, and the cards' cache key held the whole round, so all five cards and the controller facts were built again every minute on every page, also on pages no browser received.
- Why the pages stayed: Vaadin closes a page with missed heartbeats only at the end of a request of its session, and nothing came from the closed tab. Read in Vaadin 25.3.9 (`VaadinService.cleanupSession`, called from `requestEnd` only). Why the 2 minute HTTP session did not expire was not checked; most likely the open push connection kept it.
- `Dashboard` now keys a card on the live values it shows (fresh or not, the values, and which of its screens the round is newer than), not on the round's time. The card's time and its tooltip are updated in place, the cards and the English labels notice are only placed again when the list changes, and the facts only when the home screen or its live values change. Test: `live_rounds_with_the_same_values_add_no_nodes_to_the_page_and_only_its_times_move_on` (66 new nodes in 20 rounds before, 0 now).
- `ScreenView` checks its page every minute (Spring's task scheduler) and closes it when Vaadin's own rule (`VaadinService.isUIActive`, three heartbeat intervals of 30 s) says it is inactive. Closing detaches the page, so its effects stop, its viewer count goes and its edit lock is released as for a closed tab. Tests: `a_page_without_heartbeats_for_over_three_intervals_is_closed_and_frees_the_lock`, `a_page_whose_heartbeats_arrive_stays_open_and_keeps_the_lock`.
- An orphaned page also counted as a viewer, so readings ran for nobody; closing it ends that too.
- Open: confirm on the Pi with a histogram after a closed tab. A phone or a background tab that stops its heartbeats for about 1.5 minutes loses its page and reloads on return (Vaadin's session expired notice).

### Log lines for the stored wish and the cause of control

Done, not yet on the Pi. Logging only, no behaviour changed.

- Two bugs need evidence. (a) An admin signs in twice before Take control works. (b) About 2 s after Release control, control is taken again without a click (release 14:25:57, take 14:25:59 on 2026-12-12). Suspected for both: the stored wish `AFTER_LOGIN` (kept in the Vaadin session for 5 min) is acted on by a second page or a second navigation.
- `ScreenView.beforeEnter` logs one INFO line each time it runs: `beforeEnter: wish=<none|READ|CONTROL> age=<s>s admin=<bool> adminNow=<bool> decided=<what it did>, session=<hash> ui=<id>`.
- Taking and releasing control now log their cause beside `EditLock`'s own lines: `Control take by the button: ...`, `Control release by the button`, `Control release by the page closing`, `Closing an inactive page`, `Sent to the admin sign-in for <wish>`, and `decided=` above for a wish. `EditLock` already names its expiry cases.
- `session=` is the hex of `String.hashCode()` of the HTTP session id, never the id. The line "Admin elevation for ..." now ends with `new session <hash>` of the session after `changeSessionId()`, so it can be matched with the page's lines. No email or name was added to any line.

### Restart when the app hangs

Done, not yet on the Pi. Tested with bats against fakes only.

- The out of memory in the morning left the container "Up" without a listener for an hour. The JVM now exits on out of memory (entry above), but a hang for another reason would still go unnoticed: compose restarts only a process that ended, and Docker does not restart an "unhealthy" container.
- `deploy/pi/systa-health.sh`, installed as `/usr/local/bin/systa-health` and started by `systa-health.timer` every 30 s as root, asks `http://127.0.0.1:8095/` from the host. Any HTTP answer is alive (403 is normal without a Cloudflare identity). After 4 checks in a row without an answer within 10 s, about 2 minutes, it runs `docker restart -t 30 systa-systa-web-1` and logs the time in `/var/lib/systa-deploy/restarts.log`.
- No compose `healthcheck`: it would need a tool in the image and a second piece to act on it, and it changes nothing on its own.
- It skips while a deploy runs (it takes the deploy's lock, so a deploy never meets a restart), in the first 90 s after the container started (the app needs about 30 s on the Pi), while the container is stopped (it never starts one) and while the systemd unit `systa-web` is active.
- Read on the Pi (read-only): Kiri's `docker inspect` gives `.State.Running` and `.State.StartedAt`, `docker restart` takes `-t`, and the app answers 403 on `/`.
- Test: `deploy/pi/test/systa-health.bats`. Install steps and revert: `deploy/pi/README-container.md`, "Restart when the app hangs".
- A Grafana alert "Heating app is not reporting" is being set up outside this repo.

### Waiting page while the app restarts

Deployed 2026-12-12 (`cf deploy`, the owner's go): the public answers are as before (`/` redirects to `/anmelden`, `/anmelden` and `/login` answer 200). Not checked yet: signed-in use through the Worker and the waiting page itself. Tested with `node --test` against a stub origin only.

- While the app restarts (a deploy, a restart by `systa-health`, the out of memory exit), a page load got Cloudflare's 502 page, or error 1033 when cloudflared was down.
- Custom error pages (Custom Errors) are not on the Free plan (Pro and up; error pages for origin errors Enterprise only, Cloudflare's docs read 2026-12-12). A Worker on a route needs neither; the account is on Workers Paid, so no daily request limit applies.
- New Worker `cloudflare/waiting-page/` (`systa-waiting-page`, route `wds3331.munich-tech.de/*`): it passes every request on unchanged. Only a page load answered with 502, 503, 504, 520-527 or 530, or one that cannot reach the origin, gets a 503 with `Retry-After: 10` and a small English page ("Back in a minute") that reloads itself every 10 s. Vaadin's UIDL, heartbeat, push and WebSocket upgrades are never changed.
- Access runs before the Worker, so the page only reaches people who passed Access or asked for a public path. That the forwarded request keeps Access's JWT header follows Cloudflare's docs and is checked by the owner's deploy step 4.
- CI job `waiting-page` runs its tests; Dependabot covers its npm packages with the other Workers.
- Open: the owner's deploy (`cloudflare/waiting-page/README.md`) and a look at the page during the next restart.

## 2026-12-13

### Admin sign-in keeps the session id

Done, not yet on the Pi.

- In the Pi's log at 02:06 an admin signed in through `/elevate/google`. The filter accepted it, stored the elevation and redirected to `/`. 1.1 s later the page loaded with a third, fresh HTTP session without the elevation or the stored wish, so the person was a viewer again and had to sign in a second time.
- Likely cause, not proven: `changeSessionId()` on the elevation made the old id invalid. A late request from the page being left (its closing beacon or a heartbeat) still carried the old id, got a fresh session, and that session's cookie replaced the admin one in the browser. It fits that this happens after a fast sign-in (Google, 1.7 s) and not after a slow one (Apple, 15 s).
- Fix: the filter no longer calls `changeSessionId()` on an elevation, so the id stays the same. This is safe because the elevation is bound to the email and every request needs that person's valid Access JWT; an elevation for one email never makes another email admin in the same session. The log line now ends with `session <hash>` instead of `new session <hash>`.
- Tests: `elevate_with_the_admin_jwt_sets_the_flag_in_the_same_session_and_the_next_viewer_request_is_admin` (same id, elevation in that session), `an_admin_sign_in_keeps_the_session_id_the_browser_came_with` (real container: no new session cookie), and the existing `the_flag_does_not_count_for_another_email_and_is_dropped`.
- Open: watch the log for a double sign-in after the deploy.

## 2026-12-19

### Pi image switched to UBI 10 minimal

Done in the PR that introduced this entry; not yet on the Pi.

- All Dependabot PRs failed CI job `image (arm64 build + Trivy scan)`: `eclipse-temurin:25-jre` (Ubuntu resolute, digest `dfc3c9a`) contains `/usr/bin/pebble`, a Go binary built with Go 1.27.3, with 6 HIGH stdlib CVEs (`CVE-2026-97044`, `-97047`, `-97048`, `-97049`, `-97050`, `-97053`, fixed in Go 1.27.5). The new digest Dependabot proposed (`daac588`) still has the same binary. `eclipse-temurin:25-jre-noble` has no pebble but 2 HIGH shadow-utils findings (`CVE-2026-150246`).
- `web/Dockerfile.pi` now uses `eclipse-temurin:25-jre-ubi10-minimal@sha256:0fcee846...` (RHEL UBI 10.3, glibc 2.39, Java 25.0.5.1, multi-arch incl. arm64, updated 2026-12-18). Local Trivy 0.77.0 scan with current DB: 0 HIGH/CRITICAL findings. It has `/usr/sbin/useradd` and `groupadd`, so the fixed uid/gid 10001 step is unchanged.
- `.trivyignore` is empty again: `CVE-2026-136270` was for the Ubuntu base's glibc and does not apply to UBI.
- Trivy 0.77.0 notice stays: the binary version comes from `aquasecurity/trivy-action@v0.36.0`'s default, the latest action release; Dependabot only moves the action SHA.

### Dependabot auto-merge workflow

Done in the PR that introduced this entry; repo setting `Allow auto-merge` still off as of this entry.

- `.github/workflows/dependabot-auto-merge.yml` runs on `pull_request`, with a job restricted to `dependabot[bot]` in `comdotlinux/systa-web`, and calls `gh pr merge --auto --merge`.
- No checkout, no third-party action, no stored secret; job-level `contents: write` and `pull-requests: write`. Public-repo safety: fork PRs get a read-only token and fail the actor check.
- Waits on the 5 required checks already set on `main`; merges with a merge commit, matching history.
- Open: enable `allow_auto_merge` on the repo, else `gh pr merge --auto` fails in the job.

### HeatingPage uses browserless's external navigation URL

Test-only fix for Vaadin 25.4.0; not deployed (no app change).

- Vaadin 25.4.0 browserless forbids `UIInternals.dumpPendingJavaScriptInvocations()` outside browserless (IllegalStateException, 4 tests failing through `HeatingPage.requestedLocation()`).
- `HeatingPage.requestedLocation()` now returns `window.getExternalNavigationURL()` (present in browserless 25.3 and 25.4).
- The race test (`tells_a_resident_who_lost_the_race_that_someone_else_took_control_first`) fires the click on the server side (`ComponentUtil.fireEvent`): 25.4 browserless flushes the other window's signal before `.click()` and disables the button, so the stale-page race cannot be clicked through the locator.
- Verified: full `./gradlew test` passes on Vaadin 25.4.0 and affected tests pass on 25.3.8.

### Manual workflow dispatch can publish

Done in the PR that introduced this entry; not yet deployed.

- The `dependabot-auto-merge.yml` merge uses `GITHUB_TOKEN`, so GitHub does not start `push` workflows for its merge commits (PRs #51, #52, #53, #57): no `changed`/`publish` run, so no deployment. #58's manual merge started a push run, but #52 merged by auto-merge before it finished; `publish-image.sh` refused (`main is at 9676189, this run built a5aba96`).
- `ci.yml`'s `changed` and `publish` jobs now also run on `workflow_dispatch` of `main`, guarded by `github.repository == 'comdotlinux/systa-web'` and `github.ref == 'refs/heads/main'`. Fork copies never match the repository, the `pi` environment still allows only `main` and needs the owner's approval.
- Manual trigger: `gh workflow run ci.yml --ref main`, then approve `publish` in environment `pi`. A normal push still works as before.

### Boiler fault live, hourly short readings

Done, not yet on the Pi. Plan: `.omc/plans/more-live-fewer-taps.md` (Phase 1) and `.omc/plans/all-values-without-taps.md` (Step 1). The owner chose the schedule on 2026-12-19: every hour, the short run reads Faults, Tank and Boiler.

- Boiler fault live: block `0c 02`, offset 22, is the boiler's fault code, 0xffff for none (documented by github.com/mpetereit/Paradigma_SystaComfort_II). It was 0xffff in 197 of 197 frames from 2026-12-12 to 2026-12-19, while the menus showed no boiler fault. `ServiceFrames.parse` now gives `fault.boiler` (0 none, 1 fault).
- While the live values are fresh and newer than the "Boiler fault" page, the boiler card's badge and `systa.fault{area=boiler}` follow the live value. The live code tells only whether there is a fault: the badge keeps the page's text. The fault pages stay in the tour: the other faults are not live.
- Hourly: `stouch.tour-every` default 2h to 1h. Nothing in `deploy/` overrides it.
- The short run reads Tank, Boiler and Faults (`MenuTour` sections marked `always`): 20 taps (1 to the menu, Tank 7, Boiler 4, Faults 8). Heating water S1, the hot water outlet TWW, both flows and the boiler pressure are now at most about 1 h old.
- Whole run every 72 h: `ControllerSession.WHOLE_EVERY` 24 h to 72 h. It adds only the settings sections now. It starts only in a tour slot, so it can come up to 1 h late. With stale live values every slot is whole, as before.
- Taps a day: about 487 (24 x 20, one run in 72 whole at 40). Before: about 139 (11 short runs of 9, 1 whole run of 40). The owner accepted more taps for fresher values.
- The page says "Faults, tank and boiler are read every hour, the other menus at least every 3 days." German: "Störungen, Speicher und Kessel werden jede Stunde gelesen, ...". New keys `every.hours` and `every.minutes` give "every hour" / "jede Stunde" and "every 2 hours" / "alle 2 Stunden"; the tooltip uses them too.
- Frame log for decoding: `live-frames.jsonl` now also gets frames outside a tour, at most one per block a minute (about 5 lines a minute). While a tour runs it still gets every frame. Lines older than 7 days are dropped at each day's first frame instead of each tour's. Still only with a values file; request frames hold the password and are never logged.
- Tests: `ServiceFramesTest` (0xffff gives 0, another code gives 1), `MenuTourTest` (the short walk: 20 taps, the tank, boiler and fault pages), `ControllerSessionTest` (a short run starts at Tank and a retry goes on there; short at 25 h and 71 h, whole at 72 h; Read now within 72 h is whole; short after a restart at 48 h), `LiveValuesTest` (one frame per block a minute outside a tour, every frame in one, prune once a day), `DashboardCardsTest` (a fresh live boiler fault wins over the page, stale values fall back to it), `ScreenViewTest` (every hour / jede Stunde, every 2 hours / alle 2 Stunden).
- Open: deploy, then check on rpi3h over 24 h that `readings.jsonl` gets 24 short runs and no whole run, and that `live-frames.jsonl` grows about 5 lines a minute.

### Commit in the image and in Grafana

2026-12-20. Done, not deployed.

- The image's `org.opencontainers.image.revision` label was `7a6622f...`, inherited from the Red Hat UBI base, not our commit. cAdvisor drops container labels, so Grafana could not show which build runs.
- `web/Dockerfile.pi`: `ARG GIT_COMMIT=unknown`, `ENV GIT_COMMIT`, labels `org.opencontainers.image.revision` and `org.opencontainers.image.source`, after the COPY layers so a new commit does not rebuild them.
- `ci.yml` (both `image` and `publish`) passes `--build-arg GIT_COMMIT="$GITHUB_SHA"`; `scripts/pi-deploy-image.sh` passes `git rev-parse HEAD` (`-dirty` with uncommitted tracked changes).
- `application.properties`: `management.opentelemetry.resource-attributes.service.version=${GIT_COMMIT:unknown}`. Spring Boot's docs: Micrometer's OTLP registry takes `management.opentelemetry.resource-attributes`.
- When `web/` is unchanged no image is published, so the commit then names the run that last published.
- Tests: `OtlpExportTest` sets `GIT_COMMIT` and checks `service.version` in the pushed request.
- Open: after the next deploy, check `target_info{job="systa-web"}` in Grafana has `service_version` with the commit.

### Heating schematic above the cards

2026-12-21. Done, not deployed. The owner saw screenshots of the first version (light, phone and desktop); this entry describes the second.

- The owner asked for the Grafana "WDS heating" picture as a live view in the app, above the cards.
- `web/src/main/java/io/github/comdotlinux/stouch/ui/Schematic.java`: a card spanning the grid with two SVGs in one `Html`, a portrait one for phones (viewBox 340 x 468, at most 34rem wide; the layout the owner approved) and a landscape one for wide screens (viewBox `0 40 1000 410`, starting where the roof and collector begin, so no empty band at the top; solar left, buffer tank and boiler in the middle, house and fresh water station right). `styles.css` shows one of them at the dashboard's breakpoint, `min-width: 60rem`. Each part is drawn once in the phone's coordinates and moved by a per-layout offset; the pipes and their labels have per-layout paths (`Layout` record).
- Contents: solar collector with today's energy, buffer tank with top, middle and bottom coloured on a 0 to 70 °C scale (blue #2563eb, yellow, red #dc2626) and its target, boiler flow and return pipes, boiler with flame, status and pressure, heating water to the house (S1 temperature and flow), room and its target, outside, the fresh water station, and a footer with faults, boiler starts and hours, solar total and the colour scale.
- No hot water tank: there is none. The live `temperature.hot_water` is the sensor TWO, the buffer's top (`ServiceFrames`, 2026-12-09), and the menus' "Hot water temp." is the same sensor read only in whole runs, about every 3 days: on 2026-12-21 the hot water card showed 58.9 °C from Sunday 00:01 (38 h old) while the hourly readings had the buffer top at 59.1 (04:07), 62.8 (05:08) and 41.1 (13:19). S1, S2, the outlet TWW and the draw flow point to a fresh water station. So the picture draws a heat exchanger box fed from the buffer's top (a branch of the heating pipe), with a pipe on to the tap, and beside it the hot water target, outlet (TWW), drinking water (S2) and the draw. `temperature.hot_water` is not shown; the Top zone shows that sensor.
- Values: `HeatingValues.from(screens)`, then while `LiveValues.fresh` the live round's values over them, for every key (unlike the cards there is no check that the round is newer than each screen). A missing key or NaN shows "–".
- Live while fresh: buffer top, middle, bottom and target, boiler flow, return, status, starts and hours, room, room target, outside, collector, solar today and total, hot water target, drinking water S2, boiler fault. Menus only: boiler pressure, heating water S1 and its flow, hot water outlet TWW, drinking water flow, the sensor, solar and hot water faults.
- The texts in the buffer zones have no outline: each is dark (#1a1a1a) or white by its fill's relative luminance (`Schematic.ink`, threshold 0.179 where both contrasts are equal). The colour is an inline `style="fill:…"`: as a `fill` attribute it lost to the style sheet's `text { fill: var(--ink) }`, which drew it white on yellow in dark mode (screenshot of 5634ce4). The fills are the same in light and dark mode, so the choice holds in both.
- Dark mode: the card uses `.card` (`--panel`, `--line`), texts and outlines use `--ink` and `--muted`, the empty zone `--track`; these are `light-dark()` colours on `html`, which follow the `color-scheme` that `Application.configurePage` (stored `systa.theme`) and ScreenView's theme switch set. Only the pipes, flame, fault dots and fills have fixed colours, mid tones readable on both.
- The boiler pipes animate (dashes) only while the boiler is on, never under `prefers-reduced-motion`; off dims the flame.
- No DOM churn: the `Html` content is replaced only when the SVG text changes, so live rounds with the same values add no nodes.
- Strings: `schematic.*` in all three translation files; the targets reuse `gauge.target`.
- Tests: `SchematicTest` (menu values and dashes; live over menu and back when stale, NaN as a dash; boiler off and on; the station's four values and no `temperature.hot_water`; dark or white zone text; both layouts sent), helpers `HeatingPage.schematic(key)` and `schematicHas(selector)`.
- Not checked in a browser by me: dark mode and the wide layout need a look.

### Admin area with user management

2026-12-31. Built on branch `feat/admin-page`, merged and deployed (see "Deployed state" and "Token set" below). Design, risks and the owner's steps: `cloudflare/people.md`; the access rules: `docs/auth-cloudflare.md`.

- The top card's button is Admin area. It opens two tabs: Controller (the screen, with Take control / Release control under it) and Users.
- Owner, 2026-12-31: opening the area takes no control, control is one more click. This reverses the automatic take-control of 2026-12-06. Selecting Users releases control.
- Users lists fixed admins, admins, viewers and pending people. An admin can approve or reject a pending person, let a person in by email, make a viewer admin, make an admin viewer, and remove a person.
- App: `People` and `stouch/ui/Users`. Worker: `/people` routes in `cloudflare/names-worker`, with the acting admin proven by their own Access JWT, request logging off, and a cron trigger for denied logins.
- Owner decisions: the Cloudflare API token is a Worker secret, not on the Pi. Only the Pi calls the Worker. A denied login stays pending for 7 days.
- The KV namespace `wds3331-heating-system-pending` was created with `cf` on the owner's word.
- Verified, each run by the main session on 2026-12-31: Worker suite 69 tests (Node 26 and Node 24), app suite 414 tests (three runs), bats 31, all with 0 failures; `./gradlew build` succeeds. The Worker also builds with the locked `cf` 1.4.0 (local build only).
- Reviews by agents that did not write the code: two security reviews of the Worker (the second found 0 critical, 0 high, 1 medium; fixed), one security review of the app side (0 critical, 0 high, 2 medium: a stalled answer from the Worker never returned, and the area could stay open 15 minutes too long; both fixed with tests) and one code review of the app side (0 critical, 0 high, 1 medium, the same stalled answer; 8 of 9 low findings fixed). An automated review of the pushed commit then found that the last sign-out step of a removal could fail silently: it now answers 502 with the failed step, and it reads the Access users again first, so that a first login made during the removal is signed out too. A sign-out that was not confirmed is never reported as done.
- Looked at in a browser on the laptop with `LocalLook` (`web/AGENTS.md`), a stand-in Worker with example people and no controller in reach: the default view, the admin sign-in, both tabs, take and release control, the Users tab releasing control, every kind of question, an invalid address, light and dark, 360 px and 1280 px, German and English.
- Follow-up on 2026-12-31, a second pull request: `Names` had the same stalled-answer gap as `People` (older than this work). Both now share one limit over the whole answer (`Names.send`, 3 s for a name). The reading schedule in `README.md` and on the sign-in page was stale (every 2 hours, 9 taps) and now says what `docs/readings.md` says.
- Known and left: a change waits behind another admin's change without a limit of its own; that change ends after 35 s.
- Not exercised yet: a group write, the cron run, the real time limits.
- Deployed state, 2026-12-31. The agent did the Cloudflare part on the owner's word, who could not do it himself that evening:
  - `manage-access.sh list` is saved privately (mode 600, never shown).
  - The names Worker is deployed from `main` at `f99c2f1` with placeholder secrets (`SYSTA_NOT_SET`). `/people` answers 503, `/names` works as before, request logging is off, the cron trigger `0 */3 * * *` is installed and does nothing, a request without a login gets 401.
  - The app with the admin area is published (pull requests 67 and 68, image of `f99c2f1`, approved by the owner). The Pi installs it.
- Learned: `cf deploy` refuses to deploy while a declared secret is unset. A later deploy needs no `--secrets-file` once the secrets are set. `--secrets-file /dev/stdin` works.
- Token set, 2026-12-31 about 23:15. Owner steps 3 to 5 are done: the owner sent the command and the agent ran the prepared script on his word. The token's value was never shown and never written to disk. It expires 2027-12-31. `FIXED_ADMINS` holds the three admins of that moment. The Worker runs version `50fc8bf1` with both secrets, so user management is set up.
  - Confirmed with the real API: the token is active, both groups can be read, the users list and the login log answer 200, `revoke_user` accepts "Access: Organizations Revoke".
  - Pi at 23:13, read only: the app of `f99c2f1` runs since 22:28:37, 0 errors, 0 restarts, a menu reading completed at 23:06:07, the admin login used 3 times by one person, 0 refused.
- Open: check A points 1, 3 and 4, check B, the owner's check that the Users tab lists the people, and the owner's word on the look (`cloudflare/people.md`).
- Users tab alignment, 2027-01-01. Owner: "the actions are not properly aligned with the column header same with other column values", and the tab must work well in responsive mode.
  - The Role and Actions columns take the width of their content and the Person column takes the rest, so every header starts where its cells' content starts. The buttons start at the column's left edge; before, they were pushed to its right end.
  - A row's first button changes the role and has an outline on every row. Only Remove and Reject are text buttons.
  - The card is at most 64rem wide and centered, so a very wide window does not pull the columns apart.
  - Phones keep the stacked rows. The buttons cell lost its forced width: the grid measures that cell for the column's width, and the forced width made the list 1 px too wide, so it could slide sideways.
  - Measured in a browser with `LocalLook` and example people at 360, 768, 1280 and 2560 px, light and dark: header text and first button share one left edge on every row, the same for Role and Person, and nothing scrolls sideways. The same after a resize without a reload (360 to 900 to 1280 and back to 360).
  - App suite 415 tests, 0 failures; `./gradlew build` succeeds (main session, 2027-01-01).
- Owner, night of 2026-12-31: the Users tab lists the people on the Pi. Open: the owner's word on the look after the alignment change, check A points 1, 3 and 4, check B.
- Log-out button, 2027-01-01. Owner's decision: an icon in the top card's icon group, no confirm question.
  - A person who came through Cloudflare gets the icon. One click releases control, closes the admin area, ends the admin login, and sends the browser to Cloudflare's logout address with the sign-in page as the return address. The app session ends when the sign-in page is opened, not in the click, whose "session expired" answer could cancel the redirect on an iPhone. The home LAN and the dev user have no such icon.
  - The icon group now holds up to five icons. Below 480 px it has its own line above the status.
  - Seen locally with `LocalLook` at 320, 360, 768 and 1280 px, light and dark, and at 479, 480, 500, 600, 767, 959, 960 and 1024 px in light: nothing scrolls sideways and the icon group overlaps neither the status nor the greeting. In a real browser the click's answer carried no "session expired", and after the sign-in page was opened a second tab reloaded by itself within about 1 s.
  - Design: `docs/auth-cloudflare.md`, "Log out (2027-01-01)".
  - Not verified: the logout with a real Cloudflare login, and what other open tabs do then (locally they reload once the sign-in page is opened). Both need the real site (`OWNER-TODO.md` item 9).
  - Reviewed twice by an agent that did not write it. The first pass found that ending the session in the click could cancel the redirect on an iPhone; that is why the session now ends at the sign-in page. The second pass approved with three small notes, all taken: the sign-in page still answers when two tabs arrive at once, the click closes the admin area, and a test proves that the session itself ends.
  - App suite 422 tests, 0 failures; `./gradlew build` succeeds (main session, 2027-01-01). Eight times one piece of the behaviour was taken out or changed back, and each time a test failed.
- Deployed, 2027-01-01. The owner approved run 53130698491, so the image of `37c3320` (pull requests 71 and 72: the Users tab alignment and the log-out icon) was published at 12:58 local, and the Pi installed it by its timer.
  - Pi, read only: the container runs that image since 12:58:29, the app started at 12:59:08. At 13:22: 0 restarts, 0 ERROR, 0 Exception and 0 WARN lines, and `/internal/busy` answers idle.
  - The first reading on the new image ran from 13:16:52 to 13:17:25, a short run, with no retry.
  - Nobody had used the log-out icon or the admin login on the new image by then.
  - Open: the owner's log-out check on the real site (`OWNER-TODO.md` item 9, also on an iPhone and with a double tap), his word on the look of the Users tab, check A points 1, 3 and 4, check B, and which events should send notifications.
- Owner, 2027-01-01: the look of the Users tab after the alignment change is accepted.
- Owner's log-out check on the real site, 2027-01-01 (`OWNER-TODO.md` item 9): after the click the house's sign-in page showed, the site asked for a login again, and the admin area asked for the admin login again.
  - The Pi's log has the icon used at 13:44:06 and 13:44:25 local, an admin login after each (13:44:23, 13:44:52), control taken at 13:44:55 and released at 13:46:26, with 0 WARN, 0 ERROR and 0 Exception lines.
  - Not done yet: the second device, an iPhone, and a quick double tap.
- A real change, by the owner's word only. Owner, 2027-01-01: on 2026-12-31 he let a person in with the email field of the Users tab, and named no error. By design that is a write to the viewers group through page, Pi, Worker and Cloudflare with the token's "Access: Groups Write". The owner did not say what the table showed afterwards, Cloudflare's audit log was not read, and no log line of it exists any more:
  - The app's line per change (`People`) is in the container's log, and that log goes with the container at each deploy. The deploy of 2027-01-01 12:58 replaced the container, and the log now starts at 12:58:36. The Pi's journal of that night has no app line.
  - Grafana has no app log either (looked 2027-01-01 with `gcx`, data source `grafanacloud-logs`). As logs, the Pi (`instance="rpi-3"`) sends only its journal, for example `kiri.service` and `systa-deploy.service`. From 2026-12-31 22:28 to 2027-01-01 12:58 local its streams hold 0 lines with "asked for", "Control taken", "Admin elevation" or "People", although control was taken at 23:16:22. The app's metrics there are the `systa_*` gauges and a few JVM values, none about calls to the Worker.
  - Cloudflare's own audit log should show the group change.
- Evidence run on `main` at `639eacc`, 2027-01-01 (main session and one agent, no file changed):
  - The real site without a login: `/`, `/?v-r=init`, `/VAADIN/push`, `/elevate`, `/elevate/apple`, `/admin`, `/internal/busy` and a POST to `/` answer 302 to the sign-in page. `/anmelden` and `/manifest.webmanifest` answer 200. A made-up cookie plus header gets Cloudflare's login, a made-up header alone the sign-in page. The names Worker answers 401 on `/people` and `/names`. TLS 1.3 with a verified certificate; plain http redirects to https.
  - `CF_API_TOKEN`, `api.cloudflare.com` and `FIXED_ADMINS` occur 0 times in `web/src/main` and in the built jar. The Worker's service token is used only in `People` and `Names`.
  - The 10 test classes about access (151 tests, inside the suite's 422) have 0 failures.
  - A recorded browser session on the laptop (`LocalLook`, a stand-in Worker, marker values in place of the service token's id and secret), once as a viewer and once as an admin who changes a role and logs out: the markers, the secret header names, the actor header's name, the API token's name and the stand-in's address occur 0 times in everything the browser sent, received or stored. The page talked only to the app. The change reached the stand-in from the app, and the app logged one `People` line.
  - Limit: the laptop run cannot show what Cloudflare adds to a real browser's requests.
- Open: the rest of the log-out check (second device, iPhone, double tap), check A points 1, 3 and 4, check B, and which events should send notifications. Proposed, not decided: keep the app's log across deploys (decided the same day, see "App log file on the Pi").
- The viewers group's last change, read 2027-01-01. On the owner's word one read-only `cf` call read the viewers group, times and counts only: its last change is 2027-01-01 01:41:19 local, and it holds 4 addresses (4 also at 23:15 on 2026-12-31, before his changes). Owner: that night he let a person in with the email field and also removed one. That fits his account. It does not show how many writes there were or who made them: the audit log was not read.
- Check A, 2027-01-02:
  - Point 1. At 00:13 the agent opened the page from the home network, without a login. Before that the live values on the Pi were 30 s old and the app was idle, so the look started no reading (`docs/readings.md`: an opened page reads only when the newest values are older than 5 minutes). Seen at 390 px: the status line, the schematic and the five cards with values, live values from 00:13:19, the last reading from 23:23. The Admin area button was off there, with the note that operating needs a login over the internet, and there was no log-out icon. Afterwards the Pi was idle and had started no reading.
  - Point 3, the owner's word: when he took control on 2027-01-01 at 13:44 the live screen showed, and after the release at 13:46 the note was back and nobody had control.
  - Point 4, on the laptop only: `LocalLook` with two browser sessions of the same example admin. While one page had control, the other showed the note that someone else has control, and its Take control button was off; a forced click changed nothing. After the release the other page's button was on again within a second, without a reload, and with the roles swapped it went the same way. The lock belongs to the page (`ScreenView.me`), so a second device or browser with the owner's own admin login tests the same on the real site.
  - Open: point 4 on the real site, check B, and the rest of the log-out check (second device, iPhone, double tap).

### App log file on the Pi

2027-01-01. On rpi3h since 23:21 that day, installed by the agent on the owner's word (`OWNER-TODO.md` item 10).

- Why: the app's log lived only in the container, and Kiri deletes it with the container at each deploy. The lines about the owner's changes in the night of 2026-12-31 were gone the next day, and Grafana never had them.
- Owner, 2027-01-01: keep the log on the Pi, with a maximum size and rolling cleanup, built in and nothing home-made, 2 GB in all.
- What: five `LOGGING_` settings in `deploy/pi/compose.yml`, all Spring Boot's own. The app writes its log also to `/var/lib/systa-web/logs/systa-web.log`. logback rolls the file at midnight and past 5 MB, gzips the rolled files, and deletes the oldest when all of them pass 2 GB or are older than 365 days. No code and no new image. The console output stays as it is.
- Looked at and not used: the Pi's journal. Kiri lists no log plugin and documents no journal driver, and the journal is limited to 64 MB and held 62 MB. Kiri limits a container's own log by itself (10 MB per file, 3 files, by its docs), but deletes it with the container.
- Numbers from the Pi, read only, 2027-01-01: about 0.6 MB of log a day (3500 lines, nearly all INFO), 23 GB free of 29 GB. `/var/lib/private` can be entered by root only, so the log with its addresses needs `sudo`.
- Verified on the laptop, 2027-01-01, with the app from `main` and the settings as environment variables only (an agent ran it, the main session checked its files):
  - Small limits so that it shows in minutes (200 KB per file, 1 MB in all, root logging at DEBUG, requests in a loop, all within one day): 1067 roll-overs, and logback deleted 869 rolled files, oldest first. The folder never held more than 1.26 MB, which is the limit plus about one file being written. The file being written never passed 206 KB. No error or warning from logback.
  - The real values (5 MB, 2 GB, 365 days): the app starts, the file holds the same lines as the console (the console shortens the thread name), and the console output keeps coming.
  - A restart onto the existing files, as every deploy does: the numbering of the rolled files went on above the old highest number, the file being written was appended to and not replaced, no rolled file was overwritten, and the folder stayed within the same bound.
- Installed on rpi3h, 2027-01-01 (main session over `ssh rpi3h`, on the owner's word):
  - Before: the unit `systa-web` inactive, the app idle, and the Pi's compose file identical to the repo's version before the change. A copy of it stays as `/opt/systa-web/compose.yml.before-logfile-20270101`.
  - 23:21:30 to 23:21:35: with the new file in place (same checksum as the repo's) and `config --quiet` passed, `up -d systa-web` under the deploy's lock recreated the container.
  - 23:22:14: the app had started (33 s) and answered idle, with 0 restarts. `/var/lib/systa-web/logs/systa-web.log` is written by uid 10001: 53 lines by 23:26, 0 WARN, 0 ERROR.
  - The hourly reading ran on the restarted app from 23:23:18 to 23:23:52, a short run. `values.json` and `readings.jsonl` were written at 23:23:51.
  - The deploy timer ran at 23:24:12, ended with success and left the container alone. Without a login the site answers as before: `/anmelden` 200, `/` 302 to the sign-in page.
  - Midnight: read at 00:03 on 2027-01-02, the file had rolled at 00:00:20 into `systa-web.log.2027-01-01.0.gz` (118 lines), and a new `systa-web.log` went on from there. 0 WARN and 0 ERROR in the new file, 0 restarts.
  - The first hourly reading after midnight ran from 00:23:52 to 00:24:26, with 0 WARN, 0 ERROR and 0 restarts.
- Not verified: the cleanup on the Pi. It needs 2 GB or 365 days there, so it is seen on the laptop only.

### Worker addresses beside the own domain

2027-01-02. Written into the three Workers' configs, nothing changes live and no deploy is needed.

- The owner asked on 2027-01-02 whether the default `workers.dev` address or preview URLs leave a way around Access.
- Checked live the same day with three read-only `cf workers get` calls (made on the owner's question, only the two switches were shown): for `wds3331-names`, `systa-apple-bridge` and `systa-waiting-page` the `workers.dev` address is off and preview URLs are off.
- All three configs already had `workersDev: false`. Now they also say `previewUrls: false`, which is the tool's documented default anyway, and a test in each suite fails when either line is missing.
- The names Worker refuses every request without Access's JWT of the Pi's service token on any address, and the app checks the Access JWT itself.
- Not looked at: other Workers of the account outside this repo.
