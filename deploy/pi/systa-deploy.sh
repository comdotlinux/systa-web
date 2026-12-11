#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Deploys a systa-web image on the Pi (rpi3h) with Kiri's docker compose. Installed as /usr/local/bin/systa-deploy and
# run as root.
#
#   systa-deploy <image-ref>   deploy that exact image (scripts/pi-deploy-image.sh, a manual rollback)
#   systa-deploy follow        pull ghcr.io/comdotlinux/systa-web:main and deploy it when its digest is new
#                              (systa-deploy.timer, every 5 minutes)
#
# The sequence: refuse while the systemd unit systa-web is active (follow: do nothing); wait until /internal/busy says
# idle (max 15 min; no wait when the app does not answer); write SYSTA_WEB_IMAGE to /opt/systa-web/.env; compose up -d
# systa-web; wait up to 120 s until the container runs that image and /internal/busy answers, else go back to the image
# the container ran before (or, when that already is the new image, the last other image that deployed ok).
#
# follow keeps the last :main digest it handled in /var/lib/systa-deploy/main-seen: after a good deploy, or after the
# second failed attempt at the same digest (counted in attempts), so a broken image is not tried every 5 minutes; the
# next publish is. Still busy after 15 minutes: nothing is marked, the next run tries again. Every attempt adds a line
# to /var/lib/systa-deploy/deploys.log (the rollback targets).
# It never logs in, never prints the docker config, never starts a container that is not there, and never removes an
# image (pruning by hand: README-container.md).
#
# Tests: bats deploy/pi/test/
set -euo pipefail

REPO=ghcr.io/comdotlinux/systa-web
CONTAINER=systa-systa-web-1
dir=${SYSTA_DIR:-/opt/systa-web}         # the overrides are for the tests only
state=${SYSTA_STATE:-/var/lib/systa-deploy}
lock=${SYSTA_LOCK:-/run/systa-deploy.lock}
ghcr_config=${SYSTA_GHCR_CONFIG:-/etc/systa-web/ghcr}

if [[ $# -ne 1 || -z $1 ]]; then
    echo "Usage: systa-deploy follow | systa-deploy <image-ref>" >&2
    exit 2
fi
mode=$1
if [[ $mode != follow && ! $mode =~ ^[A-Za-z0-9][A-Za-z0-9._/:-]*(@sha256:[0-9a-f]{64})?$ ]]; then
    echo "Not an image reference (letters, digits, . _ / : - and an optional @sha256:<64 hex>)." >&2
    exit 2
fi

# The owner's read-only GHCR login, also for a manual run through sudo (which drops DOCKER_CONFIG).
if [[ -z ${DOCKER_CONFIG:-} && -d $ghcr_config ]]; then
    export DOCKER_CONFIG=$ghcr_config
fi

# A laptop deploy and the timer never run at the same time.
exec 9> "$lock"
if ! flock -n 9; then
    echo "Another deploy is running; not deployed."
    [[ $mode == follow ]] && exit 0
    exit 1
fi
mkdir -p "$state"

# One instance only: the controller accepts one client. While the owner runs the systemd fallback, follow waits.
if systemctl is-active --quiet systa-web; then
    if [[ $mode == follow ]]; then
        echo "The systemd unit systa-web is active; the container is left alone."
        exit 0
    fi
    echo "The systemd unit systa-web is active; never run both. Stop and disable it first." >&2
    exit 1
fi

# Only the two bodies the app sends; an error page is no answer.
busy() {
    local body
    body=$(curl -sf --max-time 5 http://127.0.0.1:8095/internal/busy || true)
    case $body in busy | idle) echo "$body" ;; esac
}
record() { echo "$(date -Iseconds) $1 $2" >> "$state/deploys.log"; }
running() { docker inspect --format '{{.Config.Image}}' "$CONTAINER" 2> /dev/null || true; }

free_kb=$(df -Pk / | awk 'NR == 2 { print $4 }')
if ((free_kb < 5 * 1024 * 1024)); then
    echo "WARNING: only $((free_kb / 1024 / 1024)) GB free on /. Prune old images by hand (deploy/pi/README-container.md)." >&2
fi

if [[ $mode == follow ]]; then
    # Before the busy wait: Kiri unpacks the layers while the old container still serves. Quiet: a pass with nothing
    # new writes nothing to the journal (the digest comes from image inspect, not from this output).
    if ! docker pull --quiet "$REPO:main" > /dev/null; then
        echo "Pulling $REPO:main failed (network, GHCR or the token); nothing changed." >&2
        exit 1
    fi
    ref=$(docker image inspect --format '{{range .RepoDigests}}{{println .}}{{end}}' "$REPO:main" |
        grep -m 1 -x "$REPO@sha256:[0-9a-f]\{64\}" || true)
    if [[ -z $ref ]]; then
        echo "No $REPO digest for :main after the pull; nothing changed." >&2
        exit 1
    fi
    if [[ $ref == "$(cat "$state/main-seen" 2> /dev/null || true)" ]]; then
        if [[ -z $(running) ]]; then
            echo "No container $CONTAINER; nothing started (deploy/pi/README-container.md)." >&2
            exit 1
        fi
        exit 0
    fi
    echo "New :main: $ref"
else
    ref=$mode
    # A tag can be pushed again with new content, so always pull. A digest from GHCR is still here without a login.
    if ! docker pull "$ref"; then
        docker image inspect "$ref" > /dev/null 2>&1 || { echo "Cannot pull $ref, and it is not on the Pi." >&2; exit 1; }
        echo "Pull failed; using the copy already on the Pi."
    fi
fi

# Counted, not timed: 60 x 15 s is about 15 minutes, plus the curl calls.
state_now=$(busy)
if [[ -n $state_now ]]; then
    tries=0
    while [[ $state_now == busy ]]; do
        if ((tries >= 60)); then
            echo "Still busy after 15 minutes; not deployed. Try again later." >&2
            [[ $mode == follow ]] && exit 0
            exit 1
        fi
        echo "App busy (reading or someone has control), waiting..."
        sleep 15
        tries=$((tries + 1))
        state_now=$(busy)
    done
else
    echo "App not answering; deploying without waiting."
fi

# From the running container, not from .env: right also after a power loss between writing .env and up. When it
# already runs the new image (a power loss during the last health check, then a restart), the last other image that
# deployed ok.
# shortcut: a laptop tag pushed again with new content (git-<hash>-dirty) then rolls back to the last other good
# image, not to the tag's earlier build, which is gone; upgrade if same-tag redeploys become common.
previous=$(running)
if [[ -z $previous || $previous == "$ref" ]]; then
    previous=$(awk -v ref="$ref" '$3 == "ok" && $2 != ref { image = $2 } END { print image }' "$state/deploys.log" 2> /dev/null || true)
fi
start() {
    # a new file, then a rename: .env is never half written
    printf 'SYSTA_WEB_IMAGE=%s\n' "$1" > "$dir/.env.new" && mv "$dir/.env.new" "$dir/.env" &&
        docker compose -f "$dir/compose.yml" up -d systa-web
}
# The container runs that image and the app answers: an old container that is still up does not count.
answers() {
    local tries
    for ((tries = 0; tries < 24; tries++)); do
        [[ $(running) == "$1" && -n $(busy) ]] && return 0
        sleep 5
    done
    return 1
}

if start "$ref" && answers "$ref"; then
    echo "Deployed $ref (was ${previous:-none})."
    result=ok
else
    echo "Deploy of $ref failed." >&2
    docker compose -f "$dir/compose.yml" logs --tail 40 systa-web >&2 || true
    result=failed
    if [[ -n $previous && $previous != "$ref" ]]; then
        echo "Rolling back to $previous." >&2
        if start "$previous" && answers "$previous"; then
            echo "Rolled back to $previous; it answers again." >&2
            result="rolled back to $previous"
        else
            echo "Rollback to $previous does not answer either. See: sudo docker compose -f $dir/compose.yml logs systa-web" >&2
        fi
    fi
fi
record "$ref" "$result"
if [[ $mode == follow ]]; then
    # A good digest can fail once (compose, a slow first start): handled after the second failed attempt.
    failures=0
    # no such file on the first run: test first, a "2> /dev/null" after "<" comes too late for the open
    if [[ -f $state/attempts ]]; then read -r last count < "$state/attempts" || true; fi
    [[ ${last:-} == "$ref" ]] && failures=${count:-0}
    if [[ $result == ok ]] || ((failures + 1 >= 2)); then
        echo "$ref" > "$state/main-seen"
        echo "$ref 0" > "$state/attempts"
    else
        echo "$ref $((failures + 1))" > "$state/attempts"
        echo "Failed attempt $((failures + 1)) of 2 at $ref; the next run tries again." >&2
    fi
fi
[[ $result == ok ]]
