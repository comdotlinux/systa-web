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
    unset FAKE_PULL_FAIL FAKE_LOCAL FAKE_BEFORE FAKE_DEAD FAKE_UNIT_ACTIVE FAKE_FREE_KB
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
    never 'compose|systemctl'
    [ ! -e "$SYSTA_STATE/deploys.log" ]
}

@test "a new digest, app idle: switches by digest, passes the health check, marks it seen" {
    deploy follow
    [ "$status" -eq 0 ]
    grep -Fxq "docker pull $GHCR:main" "$CALLS"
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

@test "the new image does not answer: rolls back to the running container's image and marks the digest seen" {
    export FAKE_DEAD="$NEW"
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
    seen_is "$NEW"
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
    never 'compose|systemctl|inspect'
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

@test "the systemd unit systa-web is active: refuses before any compose call" {
    export FAKE_UNIT_ACTIVE=1
    deploy follow
    [ "$status" -eq 1 ]
    [[ "$output" == *"never run both"* ]]
    never compose
    env_is 127.0.0.1:5000/systa-web:something-else
    seen_is "$OLD"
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

@test "the token in the docker config never shows up" {
    export DOCKER_CONFIG="$BATS_TEST_TMPDIR/ghcr"
    mkdir -p "$DOCKER_CONFIG"
    echo '{"auths":{"ghcr.io":{"auth":"ZmFrZS10b2tlbi0xMjM0NQ=="}}}' > "$DOCKER_CONFIG/config.json"
    export FAKE_DEAD="$NEW"
    deploy follow
    hasnt ZmFrZS10b2tlbi0xMjM0NQ
    never 'ZmFrZS10b2tlbi0xMjM0NQ|login|config'
    ! grep -rq ZmFrZS10b2tlbi0xMjM0NQ "$SYSTA_STATE" "$SYSTA_DIR" || { echo "token in the state"; return 1; }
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
