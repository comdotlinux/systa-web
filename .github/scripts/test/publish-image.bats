#!/usr/bin/env bats
# Tests for .github/scripts/publish-image.sh against a fake docker and a fake git (bin/); no test reaches a registry.
# Run: bats .github/scripts/test/

setup() {
    export CALLS="$BATS_TEST_TMPDIR/calls.log" TMPDIR="$BATS_TEST_TMPDIR"
    : > "$CALLS"
    export PATH="$BATS_TEST_DIRNAME/bin:$PATH"
    [ "$(command -v docker)" = "$BATS_TEST_DIRNAME/bin/docker" ] || { echo "fake docker is not first on PATH" >&2; return 1; }
    export IMAGE=ghcr.io/someone/app TAG=tree-0a1b2c3d4e5f GITHUB_TOKEN=the-token GITHUB_ACTOR=someone
    export GITHUB_SERVER_URL=https://github.example GITHUB_REPOSITORY=someone/app
    export GITHUB_SHA=0123456789abcdef0123456789abcdef01234567
    # the usual state: main is still at this commit, the package is private and was published before
    export FAKE_HEAD=$GITHUB_SHA FAKE_ANONYMOUS_TAGS="" FAKE_LOGIN_TAGS="main bootstrap"
}

publish() { run bash "$BATS_TEST_DIRNAME/../publish-image.sh"; }
pushed() { grep '^login push ' "$CALLS" || true; }
# no logged call matches this regex (a bare "! grep" would not fail a test unless it is its last line)
never() { ! grep -q -- "$1" "$CALLS" || { echo "unexpected call: $1"; cat "$CALLS"; return 1; }; }

@test "pushes the tree tag first and main last, the token only on stdin" {
    publish
    [ "$status" -eq 0 ]
    [ "$(pushed)" = "login push ghcr.io/someone/app:tree-0a1b2c3d4e5f
login push ghcr.io/someone/app:main" ]
    grep -Fxq 'login login ghcr.io --username someone --password-stdin' "$CALLS"
    never the-token
}

@test "the first publish: the package has only the owner's bootstrap tag" {
    export FAKE_LOGIN_TAGS=bootstrap
    publish
    [ "$status" -eq 0 ]
    [ "$(pushed | wc -l)" -eq 2 ]
}

@test "main has moved on: stops before any docker call" {
    export FAKE_HEAD=ffffffffffffffffffffffffffffffffffffffff
    publish
    [ "$status" -eq 1 ]
    [[ "$output" == *"::error::main is at ffffffffffffffffffffffffffffffffffffffff"* ]]
    [ ! -s "$CALLS" ]
}

@test "main is gone: stops before any docker call" {
    export FAKE_HEAD=
    publish
    [ "$status" -eq 1 ]
    [[ "$output" == *"main is at an unknown commit"* ]]
    [ ! -s "$CALLS" ]
}

@test "a public package: stops without a login and without a push" {
    for tags in main bootstrap; do
        : > "$CALLS"
        export FAKE_ANONYMOUS_TAGS=$tags
        publish
        [ "$status" -eq 1 ]
        [[ "$output" == *"::error::ghcr.io/someone/app is public"* ]]
        never '^login '
    done
}

@test "no package, or no access to it: stops after the login, without a push" {
    export FAKE_LOGIN_TAGS=""
    publish
    [ "$status" -eq 1 ]
    [[ "$output" == *"::error::ghcr.io/someone/app does not exist"* ]]
    grep -q '^login login ' "$CALLS"
    [ -z "$(pushed)" ]
    never ' tag '
}

@test "a failing push of the tree tag leaves main where it is" {
    cat > "$BATS_TEST_TMPDIR/docker" <<'EOF'
#!/usr/bin/env bash
[ "$1" = push ] && { echo "push $2" >> "$CALLS.failed"; exit 1; }
exec "$REAL_FAKE" "$@"
EOF
    chmod +x "$BATS_TEST_TMPDIR/docker"
    export REAL_FAKE="$BATS_TEST_DIRNAME/bin/docker" PATH="$BATS_TEST_TMPDIR:$PATH"
    publish
    [ "$status" -ne 0 ]
    [ "$(cat "$CALLS.failed")" = "push ghcr.io/someone/app:tree-0a1b2c3d4e5f" ]
}

@test "a missing setting stops at once" {
    unset TAG
    publish
    [ "$status" -ne 0 ]
    [ ! -s "$CALLS" ]
}
