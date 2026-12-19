# Menu readings: when they run and what they give

Moved here from the root `AGENTS.md` on 2026-12-11, restructured on 2026-12-11, facts unchanged. Paths are from the repository root.

## What a reading is

- A reading is a menu tour: about 40 navigation taps, about 1 min.
- A reading is a run of 8 sections (`MenuTour.SECTIONS`: Heating, Hot water, Hot water times 2, Circulation, Solar, Tank, Boiler, Faults).
- Each section goes from the main menu back to it.
- A run reads its sections in one attempt or more.

## When a reading starts

| Trigger | Delay | Condition |
|---|---|---|
| Schedule, every hour (`stouch.tour-every`) | 2 min countdown with a page open; at once with no page open | Runs also with nobody watching |
| Read now | No delay | |
| Opening a page | The same 2 min countdown | The newest values are older than 5 min (`stouch.live-stale-for`), and the rules below |

### The schedule

- `stouch.tour-every`: 24 readings a day since 2026-12-19, 12 a day from 2026-12-09, before that 4 a day.
- The countdown is `stouch.read-delay`.
- During the countdown the status line shows "Reading the values in 1m 59s", from `ControllerSession.readsIn`.
- The countdown is hidden while someone has control, so an admin can Take control first.
- A started countdown always ends in a reading, also when every page closed.

### Opening a page and the 5-minute rule

- The newest values are the later of:
  - the last live round (kept after the live values turned stale);
  - the last complete reading.
- So while live values arrive, opening a page reads nothing.
- With `stouch.live=false` only the reading's time counts.
- After a start (a deploy) the live values get 5 min to arrive before an opened page reads the menus.
- The last attempt, complete or not, must also be 5 min old, so a failing reading is not repeated on every page open.
- Opening a page reads nothing:
  - while a reading runs;
  - while a retry is planned;
  - after a run that skipped sections.
- A page opened while someone has control waits. When they let go and the page is still open, it plans the reading.
- History: between the two changes on 2026-12-09, opening the page started no reading. Before, values older than `stouch.fresh-for` did.

## Short and whole runs

Since 2026-12-11 most runs are short. From the evening of 2026-12-11 a short run read only Faults; since 2026-12-19 it reads Tank, Boiler and Faults.

| Run | Sections | Taps | When |
|---|---|---|---|
| Short | Tank, Boiler, Faults | 20 | While the live values are fresh |
| Whole | All 8 | 40 | See the list below |

| Section | Read by a short run? |
|---|---|
| Heating | No |
| Hot water | No |
| Hot water times 2 | No |
| Circulation | No |
| Solar | No |
| Tank | Yes |
| Boiler | Yes |
| Faults | Yes |

- Faults is read every hour: the live values lack its pages, except the boiler fault (live since 2026-12-19, see below).
- Four others hold only settings and values that also come live.
- Tank and Boiler have values the live stream lacks (heating water S1, the hot water outlet TWW, both flows; the boiler pressure). The owner's decision, 2026-12-19: read them every hour, so these values are at most about 1 h old.
- Their cards keep the time of the run that read them (the card's tooltip, "Menus read ..."), and their values keep the "*" while live values are fresh: they still come from the menus.
- Taps: 20 per short run, 40 per whole run. About 24 x 20 + 20 / 3 = 487 a day (one run in 72 is whole). Before 2026-12-19: about 139 (11 x 9 + 40).

A whole run of all 8 comes:

- after someone had control (settings change only there);
- every 3 days (`ControllerSession.WHOLE_EVERY`, 72 h). It starts only in a schedule slot, so up to 1 h late;
- on Read now;
- whenever the live values are missing: then every hourly slot is whole;
- when the app has never read everything.

Not after a start: the start of the last complete whole run and the time someone last had control are kept in the values file.

What a short run leaves:

- A short run's line in `readings.jsonl` holds only what it read.
- The gauges also keep what the run did not read (the settings sections; the pressure and the tank pages' values when a run left them out), but no older copy of a value the live round has.

## Failures, retries and skipped sections

| Name | Value | Meaning |
|---|---|---|
| `retryAt` | 1 min | When a failed attempt is repeated |
| `ControllerSession.SECTION_ATTEMPTS` | 3 | Failed attempts before a section is skipped |
| `ControllerSession.MENU_ATTEMPTS` | 3 | Failures before the main menu, in a row, that end the run |

### A failed attempt

- A failed attempt stops and disconnects.
- It is repeated after 1 min (`retryAt`) only when a page was open when it failed and nobody had control.
- The repeat reaches the main menu and goes straight to the section that failed, never reading the earlier ones again.
- The repeat is dropped when the last page closes.

### Skipped sections

- A section that failed 3 times (`ControllerSession.SECTION_ATTEMPTS`) is skipped.
- The next attempt starts with the section after it.

### Failures before the main menu

- A failure before the main menu counts against no section. That is the prelude, or the first tap still on the home screen (`MenuTour.beforeMenu`).
- 3 of them in a row (`ControllerSession.MENU_ATTEMPTS`) end the run like a skipped section.
- The log line is then "Did not reach the main menu in 3 attempts; read again at the next scheduled reading or Read now".

### After a run that skipped a section

- A run that ended with a skipped section saves its screens but sets none of the things a complete run sets (below), so the values stay stale.
- Only the schedule or Read now read again (`runSkippedSome`), with a new run of every section and fresh counts.

### Status line

- The log line "Reading again in 1 minute from "Solar"" (or "Skipped "Tank" after 3 failed attempts; ...") shows in the status line until it starts.

### Connection

- After a reading the session disconnects (decided 2026-12-06: fewer connects and lockouts of the official app).
- Take control connects for the lock holder.
- It also disconnects on shutdown.

## What a complete run sets and a stopped run keeps

- Only a run that read every section is complete.
- A complete run sets the last read time, the gauges and `readings.jsonl`.
- Each screen goes on the dashboard as soon as the tour has read it.
- A stopped reading keeps the screens it read. The other screens keep their older values.
- The top card's last read, the due logic and `readings.jsonl` count only complete readings.

## Files next to the values file

| File | Content | Kept |
|---|---|---|
| Values file (`--stouch.values-file`) | The dashboard's screens; the start of the last complete whole run; the time someone last had control | The screens: saved when a reading ends (complete or stopped); loaded on start |
| `boiler-meter.json` | The boiler meter history, for the starts in the last 24 h / 7 days | 8 days |
| `readings.jsonl` | One JSON line per complete reading, appended | Never pruned |

- `--stouch.values-file` is dev only. `web/dev-values.json` is gitignored.
- A restart within `stouch.tour-every` of a complete reading shows the values without reading the menus again.

## What the dashboard shows

- The cards update one by one.
- Each card has its read time at the top right: the oldest of its screens.
- Each card has its fault pages as small badges in the title row, between the title and the read time:
  - "No fault" muted;
  - a fault red, with the value as sent.
- The boiler's badge follows the live boiler fault while it is fresh and newer than the page: block `0c 02`, offset 22, 0xffff for none. The live code tells only whether there is a fault; the badge keeps the page's text.
- A card's icon arrow stops once all its screens are newer than the reading's start (`ControllerSession.readingSince`, class `read`).

## Metrics and OTLP export

- The reading's numbers (`stouch/HeatingValues`, the dashboard's label helpers) are also Micrometer gauges `systa.*`.
- The fault pages are `systa.fault{area=sensor|boiler|solar|hot_water|hot_water_message}`: 1 fault, 0 none.
- `systa.fault{area=boiler}` takes the live value while it is fresh, like the other live keys.
- A fault gauge is not registered before the first complete reading with it.
- The gauges are pushed over OTLP every minute, only when `MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED=true` and `MANAGEMENT_OTLP_METRICS_EXPORT_URL` are set.
- Off by default. No actuator endpoints.
- Both routes to Grafana Cloud work:

| Route | `MANAGEMENT_OTLP_METRICS_EXPORT_URL` | Authorization header |
|---|---|---|
| Direct | The stack's OTLP endpoint plus `/v1/metrics` | `MANAGEMENT_OTLP_METRICS_EXPORT_HEADERS_AUTHORIZATION=Basic <base64 of instanceID:token>` |
| Through Alloy on the same host (the Pi, since 2026-12-11) | `http://127.0.0.1:4318/v1/metrics` | None: Alloy holds the credentials |

- On the Pi the variables come from `/etc/systa-web/grafana.env` (see `OWNER-TODO.md`), which since 2026-12-11 holds only the first two lines, no secret.
- Alloy receives them with `otelcol.receiver.otlp` on `127.0.0.1:4318` and passes the metrics through `otelcol.exporter.prometheus` to its existing `prometheus.remote_write`.
- The series arrive with `job="systa-web"`.
- Resource attribute `service.version` is the git commit of the image (`GIT_COMMIT`, `docs/ci.md`), `unknown` outside an image. Grafana shows it as label `service_version` on `target_info{job="systa-web"}` (since 2026-12-20).
- Cost of that route: the metrics depend on Alloy running.

## The weather

- The Solar card also shows the weather and sun times for Munich city centre from Open-Meteo (`stouch/Weather`).
- It is fetched every hour on its own, independent of the readings.
- It is hidden once the last good fetch is older than 3 h.
- The card has the attribution link CC BY 4.0 asks for.
