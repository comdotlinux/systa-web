#!/usr/bin/env bats
# Tests for deploy/pi/systa-deploy.sh against a fake docker, curl, systemctl, sleep and df (bin/); flock is the real
# one. No test reaches a registry, the Pi or the app.
# Run: bats deploy/pi/test/

SCRIPT="$BATS_TEST_DIRNAME/../systa-deploy.sh"
GHCR=ghcr.io/comdotlinux/systa-web
OLD=$GHCR@sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
NEW=$GHCR@sha256:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb
RUNNING=127.0.0.1:5000/systa-web:git-b75d3ba-dirty

setup() {
    export CALLS="$BATS_TEST_TMPDIR/calls.log" FAKE_RUNNING="$BATS_TEST_TMPDIR/running"
    export SYSTA_DIR="$BATS_TEST_TMPDIR/opt" SYSTA_STATE="$BATS_TEST_TMPDIR/state" SYSTA_LOCK="$BATS_TEST_TMPDIR/lock"
    : > "$CALLS"
    export PATH="$BATS_TEST_DIRNAME/bin:$PATH"
    [ "$(command -v docker)" = "$BATS_TEST_DIRNAME/bin/docker" ] || { echo "fake docker is not first on PATH" >&2; return 1; }
    mkdir -p "$SYSTA_DIR" "$SYSTA_STATE"
    touch "$SYSTA_DIR/compose.yml"
    # the usual state: the container runs the last image, .env was written by hand, :main has a new digest
    echo "$RUNNING" > "$FAKE_RUNNING"
    cp "$FAKE_RUNNING" "$FAKE_RUNNING.start"
    echo "SYSTA_WEB_IMAGE=127.0.0.1:5000/systa-web:something-else" > "$SYSTA_DIR/.env"
    echo "$OLD" > "$SYSTA_STATE/main-seen"
    export FAKE_MAIN_DIGESTS="$NEW"
    unset FAKE_PULL_FAIL FAKE_LOCAL FAKE_BEFORE FAKE_DEAD FAKE_UNIT_ACTIVE FAKE_FREE_KB FAKE_UP_FAIL FAKE_UP_KEEP
    unset FAKE_CURL_PAGE DOCKER_CONFIG
    # never the real /etc/systa-web/ghcr of the machine running the tests
    export SYSTA_GHCR_CONFIG="$BATS_TEST_TMPDIR/no-ghcr-config"
}

deploy() { run bash "$SCRIPT" "$@"; }

# no logged call matches this regex (a bare "! grep" would not fail a test unless it is its last line)
never() { ! grep -Eq -- "$1" "$CALLS" || { echo "unexpected call: $1"; cat "$CALLS"; return 1; }; }
hasnt() { ! grep -Fq -- "$1" <<< "$output" || { echo "unexpected output: $1"; echo "$output"; return 1; }; }
calls() { grep -Ec -- "$1" "$CALLS" || true; }
env_is() { [ "$(cat "$SYSTA_DIR/.env")" = "SYSTA_WEB_IMAGE=$1" ] || { cat "$SYSTA_DIR/.env"; return 1; }; }
seen_is() { [ "$(cat "$SYSTA_STATE/main-seen")" = "$1" ] || { cat "$SYSTA_STATE/main-seen"; return 1; }; }
last_log() { tail -n 1 "$SYSTA_STATE/deploys.log" | cut -d ' ' -f 2-; }

@test "nothing new: one pull, no switch" {
    echo "$NEW" > "$SYSTA_STATE/main-seen"
    deploy follow
    [ "$status" -eq 0 ]
    [ "$(calls '^docker pull ')" -eq 1 ]
    never compose
    [ ! -e "$SYSTA_STATE/deploys.log" ]
}

@test "nothing new: the pass writes nothing" {
    echo "$NEW" > "$SYSTA_STATE/main-seen"
    deploy follow
    [ "$status" -eq 0 ]
    [ -z "$output" ] || { echo "output: $output"; return 1; }
}

@test "the first follow run with an empty state directory prints no file error" {
    mkdir "$BATS_TEST_TMPDIR/empty-state"
    export SYSTA_STATE="$BATS_TEST_TMPDIR/empty-state"
    deploy follow
    [ "$status" -eq 0 ]
    hasnt "No such file"
    [ "$(cat "$SYSTA_STATE/main-seen")" = "$NEW" ]
}

@test "a manual deploy shows the pull's progress" {
    deploy 127.0.0.1:5000/systa-web:git-1234567
    [ "$status" -eq 0 ]
    [[ "$output" == *"Already exists"* ]]
}

@test "nothing new and no container: says so, starts nothing, exit 1" {
    echo "$NEW" > "$SYSTA_STATE/main-seen"
    : > "$FAKE_RUNNING"
    deploy follow
    [ "$status" -eq 1 ]
    [[ "$output" == *"No container systa-systa-web-1; nothing started"* ]]
    never compose
}

@test "a new digest, app idle: switches by digest, passes the health check, marks it seen" {
    deploy follow
    [ "$status" -eq 0 ]
    grep -Fxq "docker pull --quiet $GHCR:main" "$CALLS"
    grep -Fxq "up $NEW" "$CALLS"
    env_is "$NEW"
    seen_is "$NEW"
    [ "$(last_log)" = "$NEW ok" ]
    [[ "$output" == *"Deployed $NEW (was $RUNNING)."* ]]
    never '^sleep 15'
    [ ! -e "$SYSTA_DIR/.env.new" ]
}

@test "picks the GHCR digest among other repo digests" {
    export FAKE_MAIN_DIGESTS="127.0.0.1:5000/systa-web@sha256:cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc $NEW"
    deploy follow
    [ "$status" -eq 0 ]
    env_is "$NEW"
}

@test "a new digest, app busy for a while: waits for idle, then switches" {
    export FAKE_BEFORE=busy:3
    deploy follow
    [ "$status" -eq 0 ]
    [ "$(calls '^sleep 15$')" -eq 3 ]
    # the switch comes after the last wait
    [ "$(grep -nE '^sleep 15$' "$CALLS" | tail -n 1 | cut -d : -f 1)" -lt "$(grep -nF "up $NEW" "$CALLS" | cut -d : -f 1)" ]
    seen_is "$NEW"
}

@test "busy for 15 minutes: the app is not interrupted, main-seen stays, exit 0" {
    export FAKE_BEFORE=busy
    deploy follow
    [ "$status" -eq 0 ]
    [[ "$output" == *"Still busy after 15 minutes"* ]]
    [ "$(calls '^sleep 15$')" -eq 60 ]
    never compose
    env_is 127.0.0.1:5000/systa-web:something-else
    seen_is "$OLD"
}

@test "the new image does not answer twice: rolls back to the running container's image, then marks the digest seen" {
    export FAKE_DEAD="$NEW"
    deploy follow
    [ "$status" -eq 1 ]
    env_is "$RUNNING"
    # the first failure: the next run tries again
    seen_is "$OLD"
    [ "$(cat "$SYSTA_STATE/attempts")" = "$NEW 1" ]
    [[ "$output" == *"Failed attempt 1 of 2"* ]]
    : > "$CALLS"
    echo "SYSTA_WEB_IMAGE=127.0.0.1:5000/systa-web:something-else" > "$SYSTA_DIR/.env"
    deploy follow
    [ "$status" -eq 1 ]
    [ "$(grep '^up ' "$CALLS")" = "up $NEW
up $RUNNING" ]
    # from the container, not from the hand-written .env
    env_is "$RUNNING"
    seen_is "$NEW"
    [ "$(last_log)" = "$NEW rolled back to $RUNNING" ]
    [[ "$output" == *"fake app log line"* ]]
}

@test "the rollback does not answer either: exit 1 and a pointer to the logs" {
    export FAKE_DEAD="$NEW $RUNNING"
    deploy follow
    [ "$status" -eq 1 ]
    [[ "$output" == *"Rollback to $RUNNING does not answer either. See: sudo docker compose -f $SYSTA_DIR/compose.yml logs systa-web"* ]]
    [ "$(last_log)" = "$NEW failed" ]
    seen_is "$OLD"
}

@test "a good digest that fails once: deployed on the next run" {
    export FAKE_UP_FAIL="$NEW"
    deploy follow
    [ "$status" -eq 1 ]
    seen_is "$OLD"
    unset FAKE_UP_FAIL
    deploy follow
    [ "$status" -eq 0 ]
    seen_is "$NEW"
    [ "$(cat "$SYSTA_STATE/attempts")" = "$NEW 0" ]
}

@test "compose up fails: rolls back to the running image" {
    export FAKE_UP_FAIL="$NEW"
    deploy follow
    [ "$status" -eq 1 ]
    [ "$(grep -E '^up(-failed)? ' "$CALLS")" = "up-failed $NEW
up $RUNNING" ]
    env_is "$RUNNING"
    [ "$(last_log)" = "$NEW rolled back to $RUNNING" ]
}

@test "the old container still runs after compose up: the health check does not pass on it" {
    export FAKE_UP_KEEP=1
    deploy follow
    [ "$status" -eq 1 ]
    [ "$(calls '^sleep 5$')" -ge 24 ]
    [ "$(last_log)" = "$NEW rolled back to $RUNNING" ]
}

@test "power loss during the health check: the new image already runs, rolls back to the last other good image" {
    echo "$NEW" > "$FAKE_RUNNING"
    cp "$FAKE_RUNNING" "$FAKE_RUNNING.start"
    printf '%s\n' "2026-12-10T10:00:00+01:00 $RUNNING ok" "2026-12-10T11:00:00+01:00 $OLD ok" \
        "2026-12-10T12:00:00+01:00 $GHCR@sha256:dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd failed" \
        > "$SYSTA_STATE/deploys.log"
    export FAKE_DEAD="$NEW"
    deploy follow
    [ "$status" -eq 1 ]
    env_is "$OLD"
    [ "$(last_log)" = "$NEW rolled back to $OLD" ]
}

@test "no running container: no rollback target, the failure is recorded" {
    : > "$FAKE_RUNNING"
    : > "$FAKE_RUNNING.start"
    export FAKE_DEAD="$NEW"
    deploy follow
    [ "$status" -eq 1 ]
    [ "$(calls '^up ')" -eq 1 ]
    [ "$(last_log)" = "$NEW failed" ]
}

@test "GHCR or the login fails: nothing changes" {
    export FAKE_PULL_FAIL=all
    deploy follow
    [ "$status" -eq 1 ]
    [[ "$output" == *"nothing changed"* ]]
    never 'compose|inspect'
    env_is 127.0.0.1:5000/systa-web:something-else
    seen_is "$OLD"
    [ ! -e "$SYSTA_STATE/deploys.log" ]
}

@test "no GHCR digest after the pull: nothing changes" {
    export FAKE_MAIN_DIGESTS=""
    deploy follow
    [ "$status" -eq 1 ]
    never compose
    seen_is "$OLD"
}

@test "the systemd unit systa-web is active: follow does nothing, one line, exit 0" {
    export FAKE_UNIT_ACTIVE=1
    deploy follow
    [ "$status" -eq 0 ]
    [ "$output" = "The systemd unit systa-web is active; the container is left alone." ]
    never docker
    env_is 127.0.0.1:5000/systa-web:something-else
    seen_is "$OLD"
}

@test "the systemd unit systa-web is active: a manual deploy refuses, exit 1" {
    export FAKE_UNIT_ACTIVE=1
    deploy 127.0.0.1:5000/systa-web:git-1234567
    [ "$status" -eq 1 ]
    [[ "$output" == *"never run both"* ]]
    never docker
}

@test "a manual image reference is checked before any use" {
    for bad in -x 'a$b' $'a\nb' 'a b' "$GHCR@sha256:abc" "$GHCR@sha256:${NEW##*:}x" "'q'"; do
        deploy "$bad"
        [ "$status" -eq 2 ] || { echo "accepted: $bad"; return 1; }
        [[ "$output" == *"Not an image reference"* ]]
    done
    [ ! -s "$CALLS" ]
    deploy "$OLD"
    [ "$status" -eq 0 ]
}

@test "an HTTP error page is no answer: deploys without waiting, then fails the health check" {
    export FAKE_CURL_PAGE=error
    deploy follow
    [ "$status" -eq 1 ]
    [[ "$output" == *"App not answering"* ]]
    [ "$(last_log)" = "$NEW failed" ]
}

@test "another body than busy or idle is no answer" {
    export FAKE_CURL_PAGE=other
    deploy follow
    [ "$status" -eq 1 ]
    [[ "$output" == *"App not answering"* ]]
}

@test "the app does not answer before the switch: deploys without waiting" {
    export FAKE_BEFORE=down
    deploy follow
    [ "$status" -eq 0 ]
    [[ "$output" == *"App not answering; deploying without waiting."* ]]
    never '^sleep 15'
    env_is "$NEW"
}

@test "the lock keeps two runs apart: the second exits at once without a docker call" {
    run flock "$SYSTA_LOCK" bash "$SCRIPT" follow
    [ "$status" -eq 0 ]
    [[ "$output" == *"Another deploy is running"* ]]
    [ ! -s "$CALLS" ]
    run flock "$SYSTA_LOCK" bash "$SCRIPT" 127.0.0.1:5000/systa-web:git-1234567
    [ "$status" -eq 1 ]
    [ ! -s "$CALLS" ]
}

@test "a manual deploy: pulls and deploys that ref, main-seen untouched" {
    deploy 127.0.0.1:5000/systa-web:git-1234567
    [ "$status" -eq 0 ]
    grep -Fxq "docker pull 127.0.0.1:5000/systa-web:git-1234567" "$CALLS"
    never ":main"
    env_is 127.0.0.1:5000/systa-web:git-1234567
    seen_is "$OLD"
    [ "$(last_log)" = "127.0.0.1:5000/systa-web:git-1234567 ok" ]
}

@test "a manual rollback to a GHCR digest: no login needed when the image is on the Pi" {
    export FAKE_PULL_FAIL="$OLD" FAKE_LOCAL="$OLD"
    deploy "$OLD"
    [ "$status" -eq 0 ]
    env_is "$OLD"
    seen_is "$OLD"
}

@test "a manual deploy of an image that cannot be pulled and is not here: nothing changes" {
    export FAKE_PULL_FAIL=all
    deploy 127.0.0.1:5000/systa-web:git-1234567
    [ "$status" -eq 1 ]
    never compose
    env_is 127.0.0.1:5000/systa-web:something-else
}

@test "a manual deploy while busy for 15 minutes: exit 1, not deployed" {
    export FAKE_BEFORE=busy
    deploy 127.0.0.1:5000/systa-web:git-1234567
    [ "$status" -eq 1 ]
    never compose
}

@test "docker uses the GHCR login folder when DOCKER_CONFIG is unset (sudo drops it); never logs in" {
    mkdir -p "$SYSTA_GHCR_CONFIG"
    deploy follow
    [ "$status" -eq 0 ]
    grep -Fxq "pull-config $SYSTA_GHCR_CONFIG" "$CALLS"
    never 'login|config (ls|inspect|show)|pull-config unset'
}

@test "a DOCKER_CONFIG that is set wins; without the folder it stays unset" {
    export DOCKER_CONFIG="$BATS_TEST_TMPDIR/own"
    deploy follow
    grep -Fxq "pull-config $BATS_TEST_TMPDIR/own" "$CALLS"
    unset DOCKER_CONFIG
    : > "$CALLS"
    echo "$OLD" > "$SYSTA_STATE/main-seen"
    deploy follow
    grep -Fxq "pull-config unset" "$CALLS"
}

@test "low disk: warns and still deploys; removes nothing" {
    export FAKE_FREE_KB=1000000
    deploy follow
    [ "$status" -eq 0 ]
    [[ "$output" == *"WARNING: only 0 GB free on /"* ]]
    never ' (rm|rmi|prune) '
}

@test "the script has no command that removes anything" {
    run grep -nEw 'rm|rmi|rmdir|prune|unlink|truncate' <(grep -v '^ *#' "$SCRIPT")
    [ "$status" -eq 1 ] || { echo "$output"; return 1; }
}

@test "no argument: usage, nothing called" {
    deploy
    [ "$status" -eq 2 ]
    [ ! -s "$CALLS" ]
}
