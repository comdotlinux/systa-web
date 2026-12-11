<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# loadtest

## Purpose
Measures how many viewers the Pi carries. `viewers.js` (k6 with its browser module) opens the heating page in headless Chromium tabs from a laptop on the home LAN in steps of 1, 5, 10, 20 and 40 viewers. `run.sh` runs k6 and samples the Pi every 5 s. Results from 2026-12-06 are kept in `results-*` directories; `README.md` explains each run and what was fixed because of it.

## Key Files
| File | Description |
|------|-------------|
| `README.md` | How to run, results of runs 1 to 7, causes found (live screen sent to every page, unbounded Atmosphere pools, per-screen updates), remaining ideas |
| `viewers.js` | k6 browser scenario, one `constant-vus` scenario per step, a fresh browser context per viewer; ready when `.bar` shows. Env: `BASE_URL` (default the old Pi's LAN address, port 8095), `STEPS` (default `1,5,10,20,40`), `STEP_SECONDS` (120), `ARRIVE_SECONDS` (30; 0 opens all tabs in the same second). Trend `page_ready` per step; thresholds p95 under 15 s and checks over 99 % |
| `run.sh` | Runs k6 through `mise x k6@latest` and samples the Pi over ssh every 5 s into `<out-dir>/pi.csv` (app RSS and swap, CPU, load, available memory, free swap, connections on 8095, threads), thread pool names every 15 s into `threads.log`, k6 output into `k6.log`, summary into `k6-summary.json`. A watchdog sends SIGINT to k6 when available memory plus free swap drop under 40 MB. Usage `loadtest/run.sh [out-dir]`; env `BASE_URL`, `STEPS`, `STEP_SECONDS`, `ARRIVE_SECONDS`, `PI` |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `results-2026-12-06/` | Run 1: all tabs at once, Pi with desktop services |
| `results-2026-12-06-lean/`, `-lean-staggered/` | Runs 2 and 3: after masking desktop services, then viewers arriving over 30 s |
| `results-2026-12-06-tuned/` | Run 4: audio off, `vm.swappiness` 10, Tomcat capped |
| `results-2026-12-06-vthreads/`, `-vthreads-2/`, `-vthreads-reading/` | Runs 5 and 6 and a 20-viewer run across a reading: virtual threads, finding what floods Atmosphere |
| `results-2026-12-06-screenfix-reading/`, `-capped-reading/` | 20 viewers across a reading after the live-screen fix, then after the Atmosphere thread caps |
| `results-2026-12-06-final/` | Run 7: all fixes, the reference numbers |

Each results directory tracks `k6-summary.json` and `pi.csv`; `k6.log` and `threads.log` are not in git. Run 1's `pi.csv` has no `threads` column.

## For AI Agents
### Working In This Directory
- Results directories are records. Do not edit them; write a new run to a new directory (`run.sh` defaults to `loadtest/results-<timestamp>`).
- Opening the page can start a scheduled menu reading (about 1 min of navigation taps, official app locked out). LAN pages are view only, so the test cannot change the heating, but never run it against the live Pi without the owner's say-so.
- `run.sh` defaults `PI` to `rpi0h`, which is powered off; pass `PI=rpi3h` (the `ssh rpi3h` alias) and a matching `BASE_URL`. The remote sampler reads the app's PID from the systemd unit `systa-web`, so it does not fit the container setup unchanged. These defaults are not verified against the current Pi.
- Keep the SPDX line in new files.

### Testing Requirements
- No automated tests. A run needs `mise` (it fetches k6), Chromium (`K6_BROWSER_EXECUTABLE_PATH=/usr/bin/chromium`) and `ssh` on the laptop, and `bc`, `ss` and `systemctl` on the Pi.

### Common Patterns
- Result tables in `README.md` list viewers, page-ready median (max), app memory (RSS + swap), CPU peak, threads, lowest free memory plus swap.

## Dependencies
### Internal
- The running app on the Pi (`web/`); `ScreenView`, `Application.atmosphereThreadLimits` and `ControllerSession.endTour` are the code the README ties to its fixes.

### External
- k6 (`k6/browser`, via mise), Chromium, ssh access to the Pi.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
