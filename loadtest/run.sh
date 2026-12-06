#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Runs loadtest/viewers.js from a laptop on the home LAN and samples the Pi every 5 s into a CSV:
# app memory (RSS, swap), app CPU (% of one core), app threads, load, free memory and open connections to the app.
# A watchdog stops k6 (SIGINT, so it still writes its summary) before the Pi runs out of memory: when free memory
# and free swap together drop under 40 MB (a full swap alone is harmless while RAM is free).
#
#   loadtest/run.sh [out-dir]        env: BASE_URL, STEPS, STEP_SECONDS, PI (ssh host, default rpi0h)
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=${1:-loadtest/results-$(date +%Y%m%d-%H%M%S)}
PI=${PI:-rpi0h}
MIN_HEADROOM_MB=40
mkdir -p "$OUT"

sample() { # one CSV line per 5 s from the Pi, until killed
    exec ssh "$PI" 'pid=$(systemctl show systa-web -p MainPID --value); hz=$(getconf CLK_TCK); prev=""
        while sleep 5; do
            set -- $(cut -d" " -f14,15 /proc/$pid/stat); ticks=$(( $1 + $2 )); now=$(date +%s.%N)
            if [ -n "$prev" ]; then cpu=$(echo "($ticks - ${prev% *}) * 100 / $hz / ($now - ${prev#* })" | bc -l)
            else cpu=0; fi; prev="$ticks $now"
            rss=$(awk "/VmRSS/{print int(\$2/1024)}" /proc/$pid/status); swap=$(awk "/VmSwap/{print int(\$2/1024)}" /proc/$pid/status)
            avail=$(awk "/MemAvailable/{print int(\$2/1024)}" /proc/meminfo); swapfree=$(awk "/SwapFree/{print int(\$2/1024)}" /proc/meminfo)
            conns=$(ss -Htn state established "( sport = :8095 )" | wc -l); threads=$(awk "/^Threads/{print \$2}" /proc/$pid/status)
            printf "%s,%d,%d,%.0f,%s,%d,%d,%d,%d\n" "$(date +%T)" "$rss" "$swap" "$cpu" "$(cut -d" " -f1 /proc/loadavg)" "$avail" "$swapfree" "$conns" "$threads"
        done'
}

thread_names() { # which pools the app's threads belong to, every 15 s, until killed
    exec ssh "$PI" 'pid=$(systemctl show systa-web -p MainPID --value)
        while sleep 15; do echo "== $(date +%T)"; cat /proc/$pid/task/*/comm | sed -E "s/[0-9]+$//" | sort | uniq -c | sort -rn | head -6; done'
}

echo "time,app_rss_mb,app_swap_mb,app_cpu_pct,load1,mem_available_mb,swap_free_mb,connections,threads" > "$OUT/pi.csv"
sample >> "$OUT/pi.csv" &
SAMPLER=$!
thread_names > "$OUT/threads.log" &
NAMES=$!
trap 'kill $SAMPLER $NAMES 2>/dev/null || true' EXIT

mise x k6@latest -- k6 run --summary-export "$OUT/k6-summary.json" loadtest/viewers.js > "$OUT/k6.log" 2>&1 &
K6=$!
while kill -0 $K6 2>/dev/null; do
    sleep 5
    last=$(tail -1 "$OUT/pi.csv")
    IFS=, read -r t rss swap cpu load avail swapfree conns threads <<<"$last"
    [ "$t" = time ] && continue
    echo "$last"
    if [ $((avail + swapfree)) -lt $MIN_HEADROOM_MB ]; then
        echo "WATCHDOG: the Pi is running out of memory (available $avail MB, swap free $swapfree MB), stopping k6" | tee -a "$OUT/k6.log"
        kill -INT $K6 2>/dev/null || true
    fi
done
wait $K6 || true
sleep 20 # how the Pi recovers once everyone left
echo "results in $OUT"
