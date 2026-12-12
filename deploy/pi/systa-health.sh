#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Restarts the container systa-systa-web-1 when the app has stopped answering on http://127.0.0.1:8095/ for about
# 2 minutes. Installed as /usr/local/bin/systa-health, run as root by systa-health.timer every 30 seconds.
#
# Why: compose's restart policy acts only when the process ends. On 2026-12-12 the app hung after running out of
# memory, the container stayed "Up" without a listener, and the page was offline for an hour. Docker does not restart
# an "unhealthy" container either, so this check lives on the host.
#
# Any HTTP answer counts as alive (403 is the normal answer without a Cloudflare identity); only no answer within
# 10 s counts as a failure. After 4 failures in a row it runs docker restart on that one container and adds a line to
# /var/lib/systa-deploy/restarts.log. It does nothing while a deploy runs (it takes the deploy's lock), while the
# container is not running (it never starts a stopped container), in the first 90 s after the container started (the
# app needs about 30 s on the Pi), or while the systemd unit systa-web is active (never two instances).
# It never removes a container or an image.
#
# Tests: bats deploy/pi/test/
set -euo pipefail

CONTAINER=systa-systa-web-1
FAILURES=4 # checks in a row; with the timer's 30 s about 2 minutes
GRACE=90   # seconds after the container started
state=${SYSTA_STATE:-/var/lib/systa-deploy} # the overrides are for the tests only
lock=${SYSTA_LOCK:-/run/systa-deploy.lock}
mkdir -p "$state"
fails_file=$state/health-fails

fails=$(cat "$fails_file" 2> /dev/null || echo 0)
# written only on a change: a healthy app writes nothing to the SD card
set_fails() { [[ $1 == "$fails" ]] || echo "$1" > "$fails_file"; }

# A deploy stops and starts the app itself; a deploy that starts during this check finds the lock taken and waits for
# its next run.
exec 9> "$lock"
if ! flock -n 9; then
    set_fails 0
    exit 0
fi

if systemctl is-active --quiet systa-web; then
    set_fails 0
    exit 0
fi

read -r running started < <(docker inspect --format '{{.State.Running}} {{.State.StartedAt}}' "$CONTAINER" 2> /dev/null || true) || true
if [[ ${running:-} != true ]] || (($(date +%s) - $(date -d "$started" +%s) < GRACE)); then
    set_fails 0
    exit 0
fi

code=$(curl -s -o /dev/null --max-time 10 -w '%{http_code}' http://127.0.0.1:8095/ || true)
if [[ -n $code && $code != 000 ]]; then
    set_fails 0
    exit 0
fi

if ((fails + 1 < FAILURES)); then
    set_fails $((fails + 1))
    echo "The app did not answer ($((fails + 1)) of $FAILURES)."
    exit 0
fi
set_fails 0
echo "The app did not answer $FAILURES times in a row; restarting $CONTAINER."
# 30 s as compose's stop_grace_period: @PreDestroy disconnects from the controller.
if docker restart -t 30 "$CONTAINER" > /dev/null; then
    echo "$(date -Iseconds) restarted after $FAILURES failed checks" >> "$state/restarts.log"
else
    echo "$(date -Iseconds) restart failed" >> "$state/restarts.log"
    echo "docker restart $CONTAINER failed." >&2
    exit 1
fi
