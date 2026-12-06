# Load test: how many viewers the Pi carries

`viewers.js` (k6 with its browser module) opens the heating page in real headless Chromium tabs from a laptop on the home LAN. LAN pages are view only, so the test can't change the heating. Each tab is a new session, like a separate phone, and stays open for the whole step. The steps are 1, 5, 10, 20 and 40 viewers, 2 min each, and each step opens its tabs at the same moment (the worst case).

`run.sh` runs k6 and samples the Pi every 5 s into `pi.csv`: the app's memory and swap, its CPU (% of one core), the load, free memory and open connections. A watchdog stops k6 before the Pi runs out of memory: under 30 MB available, or under 15 MB of swap left.

```
K6_BROWSER_EXECUTABLE_PATH=/usr/bin/chromium loadtest/run.sh loadtest/results-$(date +%F)
STEPS=1,5,10 STEP_SECONDS=60 loadtest/run.sh ...   # a shorter run
```

Opening the page can start a scheduled value reading (navigation taps only, about 1 min, with the official app locked out meanwhile).

## Result 2026-12-06 (`results-2026-12-06/`)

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
- **Safe limit with today's setup: about 10 viewers at the same time.** At 20, swap ran out (10 MB left) and the watchdog stopped the test before the Pi could start killing processes. The app stayed up throughout and logged no errors. Restarting it afterwards freed its own swap (70 MB).

### Ways to carry more (not done)

- Free memory on the Pi: stop services it doesn't need (wayvnc, wireplumber/pipewire, exim4, powerline-daemon).
- Use zram instead of the SD-card swap: compressed RAM swap, faster and larger.
- Shorter sessions for closed tabs (`server.servlet.session.timeout`, today 2 min).
