# Load test: how many viewers the Pi carries

`viewers.js` (k6 with its browser module) opens the heating page in real headless Chromium tabs from a laptop on the home LAN. LAN pages are view only, so the test can't change the heating. Each tab is a new session, like a separate phone, and stays open for the whole step. The steps are 1, 5, 10, 20 and 40 viewers, 2 min each. The viewers of a step arrive spread over 30 s (`ARRIVE_SECONDS`; 0 opens them all in the same second, the worst case).

`run.sh` runs k6 and samples the Pi every 5 s into `pi.csv`: the app's memory and swap, its CPU (% of one core), its threads, the load, free memory and open connections. Every 15 s it also writes which pools the app's threads belong to (`threads.log`). A watchdog stops k6 before the Pi runs out of memory: when free memory and free swap together drop under 40 MB.

```
K6_BROWSER_EXECUTABLE_PATH=/usr/bin/chromium loadtest/run.sh loadtest/results-$(date +%F)
STEPS=1,5,10 STEP_SECONDS=60 loadtest/run.sh ...   # a shorter run
```

Opening the page can start a scheduled value reading (navigation taps only, about 1 min, with the official app locked out meanwhile).

## Results 2026-12-06

### Run 1: all tabs at once, Pi with desktop services (`results-2026-12-06/`)

Pi Zero 2W (4 cores, 415 MB RAM, 199 MB swap), app with `-Xmx180m -XX:+UseSerialGC`, behind nothing (LAN, port 8095).

| Viewers | App memory (RSS + swap) | App CPU while watching | App CPU while the tabs open | Swap left | Connections |
|---:|---:|---:|---:|---:|---:|
| 0-1 | 159 + 29 MB | 0-2 % | - | 49 MB | 4-11 |
| 5 | 178 + 18 MB | 0-1 % | 67 % | 57-64 MB | 39 |
| 10 | 170 + 49 MB | 0-17 % | 142 % | 26-39 MB | 74 |
| 20 | 180 + 63 MB | - | 61-82 % | 10 MB, then the watchdog stopped k6 | 136 |
| 40 | not reached | | | | |

- **Every page loaded:** 31 pages (1 + 5 + 10 + 15 of the 20), 100 % checks, 0 of 1162 requests failed.
- **Page ready** (opening until the status card shows), over all steps: median 9.3 s, p95 15.2 s, fastest 1.5 s (the single viewer). The steps opened 5, 10 and 20 tabs in the same second. This run didn't record times per step; `viewers.js` now reports them per step.
- **The limit is memory, not CPU.** CPU is idle while people watch (push updates are small) and only spikes while tabs open. Each viewer adds about 2-3 MB to the app (RSS + swap). The Pi had only about 50 MB of swap left before the test, because idle programs (cloudflared, exim4, wayvnc, wireplumber, powerline-daemon, unattended-upgrades) keep 8-13 MB each in swap.
- **Safe limit with the desktop services running: about 10 viewers at the same time.** At 20, swap ran out (10 MB left) and the watchdog stopped the test before the Pi could start killing processes. The app stayed up throughout and logged no errors. Restarting it afterwards freed its own swap (70 MB).

### After masking the desktop services (wayvnc, colord, cups, exim4, ...): free memory 118 → 208 MB

**Run 2, all tabs at once** (`results-2026-12-06-lean/`): 1 viewer 6.6 s, 5 viewers 4.0 s (median), 10 viewers 15.5 s (median), then k6 stopped on its 15 s page limit (it aborted on that limit then; now the limit only marks the run failed). All 16 pages loaded, 0 of 518 requests failed. Free memory + swap stayed above 180 MB; the slow pages came from the idle app having been swapped out to the SD card (96 MB in RAM, 90 MB in swap): ten simultaneous openings had to read it back. CPU peaked at 86 % of 400 %.

**Run 3, viewers arriving over 30 s** (`results-2026-12-06-lean-staggered/`), the realistic case:

| Viewers | Page ready, median (max) | App memory (RSS + swap) | App CPU peak | Free memory + swap, lowest | Connections |
|---:|---:|---:|---:|---:|---:|
| 1 | 3.5 s (first page after idle) | 119 + 90 MB | 35 % | 192 MB | 11 |
| 5 | 1.4 s (1.5 s) | 132 + 80 MB | 32 % | 190 MB | 39 |
| 10 | 1.8 s (2.1 s) | 142 + 76 MB | 51 % | 180 MB | 74 |
| 20 | 2.8 s (4.6 s) | 171 + 65 MB | 96 % | 158 MB | 144 |
| 40 | 7.8 s (16.1 s) | 185 + 120 MB | 123 % | 107 MB (swap 6 MB left) | 284 |

76 pages, 100 % checks, 0 of 2765 requests failed, the watchdog never fired. But at 40 viewers (05:08:48-05:10:40, while a value reading also ran) the app logged `java.lang.OutOfMemoryError: unable to create native thread` 62 times: `pthread_create failed (EAGAIN)`. systemd caps the unit at `TasksMax=218` threads (15 % of the Pi's `threads-max` 1456), and Tomcat's worker pool (up to 200) plus Atmosphere's broadcast threads wanted more. Atmosphere then dropped push messages (`Failed to submit broadcast handler runnable`), so some viewers missed updates. The app stayed up; a restart afterwards freed its swap.

**Safe limit now: about 20 viewers at once** (pages in under 5 s, no errors). 40 is over the edge: the thread cap is hit first, and the app's heap spills into swap until swap is nearly full.

### Run 4: audio off, `vm.swappiness` 10, Tomcat capped at 40 workers (`results-2026-12-06-tuned/`)

Masked `snapclient` and PipeWire (free memory + swap 240 MB at 1 viewer, was 192). 5 viewers 1.6 s, 10 viewers 1.8 s, 20 viewers 3.9 s (7.2 s), 40 viewers 4.7 s (10.1 s), all clean; 60 viewers 18.9 s (50.3 s), and the thread cap was hit again at the end. The thread names showed why: not Tomcat but Atmosphere's push pool (`Atmosphere-Shared-558`), which has no upper bound.

### Runs 5 and 6: virtual threads, and finding what floods Atmosphere

Run 5 (`results-2026-12-06-vthreads/`) hit the thread cap already at 10 viewers; run 6 (`results-2026-12-06-vthreads-2/`) with the same build was clean (72 threads at 40 viewers). The difference: in run 5 the app connected to the controller and read the values while viewers watched. 20 viewers across a reading (`results-2026-12-06-vthreads-reading/`) reproduced it: within 40 s of connecting, Atmosphere went from 5 to 184 threads and 57 push messages were dropped. Three causes, all fixed:

1. **Every page was sent the live controller screen** (a PNG data URL) on every change, also viewers whose screen pane is hidden. The font upload after connecting changes it many times a second. Now only the lock holder is sent the screen and its texts (`ScreenView`, test `only_the_resident_in_control_is_sent_the_live_screen`). Alone this halved the peak (93 threads while connecting), but the end of the reading still hit the cap (`results-2026-12-06-screenfix-reading/`).
2. **Atmosphere's pools were unbounded**, and setting `server.servlet.context-parameters` did nothing: Atmosphere reads servlet context parameters only when a flag Vaadin leaves off is set. The limits (10 processing + 10 write threads, the rest queues) are now init parameters on the Vaadin servlet (`Application.atmosphereThreadLimits`, test in `ContainerAccessTest`).
3. **The end of a reading updated each value screen separately**, so every viewer's dashboard was rebuilt once per screen. Now one transaction (`ControllerSession.endTour`).

Tomcat runs requests on virtual threads (`spring.threads.virtual.enabled`, Java 25 has no pinning on `synchronized`), so it needs no worker cap. Atmosphere 3.0.5 has no virtual-thread option.

20 viewers across a reading with all three fixes (`results-2026-12-06-capped-reading/`): at most 47 threads (was 218), no dropped messages, pages 3.0 s (4.6 s), free memory + swap at least 185 MB.

### Run 7: final (`results-2026-12-06-final/`)

| Viewers | Page ready, median (max) | App memory (RSS + swap) | App CPU peak | Threads | Free memory + swap, lowest |
|---:|---:|---:|---:|---:|---:|
| 1 | 2.9 s (first page after idle) | 134 + 81 MB | 15 % | 36 | 209 MB |
| 5 | 1.6 s (2.0 s) | 141 + 63 MB | 58 % | 36 | 205 MB |
| 10 | 1.6 s (2.0 s) | 147 + 58 MB | 43 % | 40 | 203 MB |
| 20 | 2.5 s (3.5 s) | 159 + 53 MB | 59 % | 40 | 192 MB |
| 40 | 6.6 s (9.6 s) | 181 + 65 MB | 113 % | 40 | 168 MB |

76 pages, 0 of 2634 requests failed, no thread errors or dropped push messages. **About 20 viewers at once is what the house needs, and the Pi carries it comfortably; 40 still works, with slower first pages.** 60 is beyond what the Pi should be asked to do (memory spills into swap).

### Still possible (not done)

- zram instead of the SD-card swap: compressed RAM swap, faster and larger.
- Shorter sessions for closed tabs (`server.servlet.session.timeout`, today 2 min).
- `apt-daily` (`unattended-upgrade --download-only`) ran for over 30 min at 92 % of a core during these tests; it competes with the app twice a day. Move it to the night or turn it off.
