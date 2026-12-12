#!/usr/bin/env bats
# Tests for deploy/pi/systa-health.sh against a fake docker, curl and systemctl made per test; flock is the real one.
# Nothing reaches the Pi or the app.
# Run: bats deploy/pi/test/

SCRIPT="$BATS_TEST_DIRNAME/../systa-health.sh"

setup() {
    export CALLS="$BATS_TEST_TMPDIR/calls.log" SYSTA_STATE="$BATS_TEST_TMPDIR/state" SYSTA_LOCK="$BATS_TEST_TMPDIR/lock"
    : > "$CALLS"
    mkdir -p "$BATS_TEST_TMPDIR/bin"
    # FAKE_INSPECT: what docker inspect prints (empty: no such container); FAKE_RESTART_FAIL=1: restart fails
    cat > "$BATS_TEST_TMPDIR/bin/docker" << 'FAKE'
#!/usr/bin/env bash
echo "docker $*" >> "$CALLS"
case "$*" in
    "inspect --format {{.State.Running}} {{.State.StartedAt}} systa-systa-web-1")
        [ -n "$FAKE_INSPECT" ] || { echo "Error: No such object: systa-systa-web-1" >&2; exit 1; }
        echo "$FAKE_INSPECT" ;;
    "restart -t 30 systa-systa-web-1") [ "${FAKE_RESTART_FAIL:-0}" != 1 ] ;;
    *) echo "FAKE DOCKER: unmocked call: $*" >&2; exit 99 ;;
esac
FAKE
    # FAKE_CODE: the HTTP status the app answers with; 000 = no answer (curl prints 000 and exits 7 or 28)
    cat > "$BATS_TEST_TMPDIR/bin/curl" << 'FAKE'
#!/usr/bin/env bash
echo "curl $*" >> "$CALLS"
[ "${*: -1}" = http://127.0.0.1:8095/ ] || { echo "FAKE CURL: unmocked call: $*" >&2; exit 99; }
printf '%s' "$FAKE_CODE"
[ "$FAKE_CODE" != 000 ] || exit 7
FAKE
    cat > "$BATS_TEST_TMPDIR/bin/systemctl" << 'FAKE'
#!/usr/bin/env bash
echo "systemctl $*" >> "$CALLS"
[ "$*" = "is-active --quiet systa-web" ] || { echo "FAKE SYSTEMCTL: unmocked call: $*" >&2; exit 99; }
[ "${FAKE_UNIT_ACTIVE:-0}" = 1 ]
FAKE
    chmod +x "$BATS_TEST_TMPDIR/bin/"*
    export PATH="$BATS_TEST_TMPDIR/bin:$PATH"
    # the usual state: the container started 10 minutes ago and the app answers 403
    export FAKE_INSPECT="true $(started 600)" FAKE_CODE=403
    unset FAKE_UNIT_ACTIVE FAKE_RESTART_FAIL
}

# StartedAt as docker prints it, $1 seconds ago
started() { date -u -d "@$(($(date +%s) - $1))" +%Y-%m-%dT%H:%M:%S.123456789Z; }
check() { run bash "$SCRIPT"; }
restarts() { grep -c '^docker restart' "$CALLS" || true; }
fails() { cat "$SYSTA_STATE/health-fails" 2> /dev/null || echo none; }

@test "an app that answers 403 is alive: no restart, nothing written" {
    check
    [ "$status" -eq 0 ]
    [ "$(restarts)" -eq 0 ]
    [ "$(fails)" = none ]
    [ -z "$output" ]
}

@test "an HTTP error page also counts as alive" {
    FAKE_CODE=502 check
    [ "$status" -eq 0 ]
    [ "$(fails)" = none ]
}

@test "no answer 3 times counts, the 4th restarts the one container and logs it" {
    export FAKE_CODE=000
    for n in 1 2 3; do
        check
        [ "$status" -eq 0 ]
        [ "$(fails)" = "$n" ]
        [ "$(restarts)" -eq 0 ]
    done
    check
    [ "$status" -eq 0 ]
    [ "$(restarts)" -eq 1 ]
    grep -qx 'docker restart -t 30 systa-systa-web-1' "$CALLS"
    [ "$(fails)" = 0 ]
    grep -Eq '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9:]{8}[+-][0-9:]{5} restarted after 4 failed checks$' "$SYSTA_STATE/restarts.log"
}

@test "an answer between failures starts the count again" {
    mkdir -p "$SYSTA_STATE"
    echo 3 > "$SYSTA_STATE/health-fails"
    check
    [ "$(fails)" = 0 ]
    FAKE_CODE=000 check
    [ "$(fails)" = 1 ]
    [ "$(restarts)" -eq 0 ]
}

@test "in the first 90 s after a start nothing is checked and the count starts again" {
    mkdir -p "$SYSTA_STATE"
    echo 3 > "$SYSTA_STATE/health-fails"
    FAKE_CODE=000 FAKE_INSPECT="true $(started 30)" check
    [ "$status" -eq 0 ]
    [ "$(restarts)" -eq 0 ]
    [ "$(fails)" = 0 ]
    [ "$(grep -c '^curl' "$CALLS")" -eq 0 ]
}

@test "a stopped container is never started" {
    mkdir -p "$SYSTA_STATE"
    echo 3 > "$SYSTA_STATE/health-fails"
    FAKE_CODE=000 FAKE_INSPECT="false 0001-01-01T00:00:00Z" check
    [ "$status" -eq 0 ]
    [ "$(restarts)" -eq 0 ]
    [ "$(grep -c '^curl' "$CALLS")" -eq 0 ]
}

@test "no container: nothing happens" {
    FAKE_CODE=000 FAKE_INSPECT= check
    [ "$status" -eq 0 ]
    [ "$(restarts)" -eq 0 ]
}

@test "while the systemd unit systa-web is active the container is left alone" {
    mkdir -p "$SYSTA_STATE"
    echo 3 > "$SYSTA_STATE/health-fails"
    FAKE_CODE=000 FAKE_UNIT_ACTIVE=1 check
    [ "$status" -eq 0 ]
    [ "$(restarts)" -eq 0 ]
    [ "$(grep -c '^docker' "$CALLS")" -eq 0 ]
}

@test "while a deploy holds the lock nothing is checked" {
    mkdir -p "$SYSTA_STATE"
    echo 3 > "$SYSTA_STATE/health-fails"
    exec 8> "$SYSTA_LOCK"
    flock -n 8
    FAKE_CODE=000 check
    exec 8>&-
    [ "$status" -eq 0 ]
    [ ! -s "$CALLS" ]
    [ "$(fails)" = 0 ]
}

@test "a failed restart is logged and exits 1" {
    mkdir -p "$SYSTA_STATE"
    echo 3 > "$SYSTA_STATE/health-fails"
    FAKE_CODE=000 FAKE_RESTART_FAIL=1 check
    [ "$status" -eq 1 ]
    grep -q ' restart failed$' "$SYSTA_STATE/restarts.log"
}

@test "the script removes nothing" {
    run grep -nEw 'rm|rmi|rmdir|prune|unlink|truncate' <(grep -v '^ *#' "$SCRIPT")
    [ "$status" -eq 1 ]
}
