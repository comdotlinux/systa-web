#!/usr/bin/env bats
# Tests for deploy/pi/systa-container-names.sh against a fake docker made per test. Nothing reaches the Pi.
# Run: bats deploy/pi/test/

SCRIPT="$BATS_TEST_DIRNAME/../systa-container-names.sh"

setup() {
    mkdir -p "$BATS_TEST_TMPDIR/bin"
    cat > "$BATS_TEST_TMPDIR/bin/docker" <<'FAKE'
#!/bin/sh
echo 'e1ca44 systa-systa-web-1 ghcr.io/comdotlinux/systa-web@sha256:ee09'
echo 'bad1 evil"name img'
echo '135f39 systa-registry-1 registry:2@sha256:a3d8'
FAKE
    chmod +x "$BATS_TEST_TMPDIR/bin/docker"
    export PATH="$BATS_TEST_TMPDIR/bin:$PATH"
    OUT="$BATS_TEST_TMPDIR/container-names.alloy"
    export SYSTA_NAMES_NEW="$BATS_TEST_TMPDIR/names.new" # the default is in /run, which only root can write
}

@test "writes a name and an image rule per container, and none for a name with a quote" {
    run sh "$SCRIPT" "$OUT"
    [ "$status" -eq 0 ]
    [ "$(grep -c 'rule {' "$OUT")" -eq 4 ]
    grep -qF 'replacement   = "systa-systa-web-1"' "$OUT"
    grep -qF 'replacement   = "registry:2@sha256:a3d8"' "$OUT"
    ! grep -q evil "$OUT"
}

@test "the pattern holds no backslash, whichever sh runs the script" {
    for shell in sh dash bash; do
        command -v "$shell" > /dev/null || continue
        "$shell" "$SCRIPT" "$OUT.$shell"
        grep -qF 'regex         = "/system[.]slice/kiri[.]service/kiri/e1ca44"' "$OUT.$shell"
        ! grep -qF '\' "$OUT.$shell"
    done
}

@test "leaves the module alone when nothing changed" {
    sh "$SCRIPT" "$OUT"
    touch -d '2020-01-01' "$OUT"
    sh "$SCRIPT" "$OUT"
    [ "$(date -r "$OUT" +%Y)" = 2020 ]
}
