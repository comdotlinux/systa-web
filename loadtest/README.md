# Load test: how many viewers the Pi carries

`viewers.js` (k6 with its browser module) opens the heating page in real headless Chromium tabs from a laptop on the home LAN. LAN pages are view only, so the test can't change the heating. Each tab is a new session, like a separate phone, and stays open for the whole step. The steps are 1, 5, 10, 20 and 40 viewers, 2 min each. The viewers of a step arrive spread over 30 s (`ARRIVE_SECONDS`; 0 opens them all in the same second, the worst case).

`run.sh` runs k6 and samples the Pi every 5 s into `pi.csv`: the app's memory and swap, its CPU (% of one core), the load, free memory and open connections. A watchdog stops k6 before the Pi runs out of memory: when free memory and free swap together drop under 40 MB.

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

### Ways to carry more (not done)

- Cap Tomcat's worker threads (`server.tomcat.threads.max`, 200 by default) well below `TasksMax=218`, so a crowd waits in the queue instead of failing to start threads; or raise `TasksMax` in the unit (memory permitting: each thread reserves a 512 KB stack).

- Lower `vm.swappiness` (60 today) so the idle app stays in RAM instead of the SD card: the first page after a quiet time would open faster.
- Use zram instead of the SD-card swap: compressed RAM swap, faster and larger.
- Shorter sessions for closed tabs (`server.servlet.session.timeout`, today 2 min).
