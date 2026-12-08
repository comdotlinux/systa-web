# Shared setup for manage-access.bats. Nothing here reaches Cloudflare: a fake mise (bin/mise) is first on PATH.
SCRIPT="$BATS_TEST_DIRNAME/../manage-access.sh"
VIEWERS=b4cca8fd-c9d2-4b1b-8995-0cef96eb522e
ADMINS=e74d1bcf-b59d-4c80-92b5-17a5ddfffd84

setup_sandbox() {
    export FX="$BATS_TEST_TMPDIR/fixtures" CALLS="$BATS_TEST_TMPDIR/calls.log" TZ=UTC
    mkdir -p "$FX"; cp "$BATS_TEST_DIRNAME"/fixtures/* "$FX"/; : > "$CALLS"
    export PATH="$BATS_TEST_DIRNAME/bin:$PATH"
    [ "$(command -v mise)" = "$BATS_TEST_DIRNAME/bin/mise" ] || { echo "fake mise is not first on PATH" >&2; return 1; }
    unset CLOUDFLARE_API_TOKEN CLOUDFLARE_API_KEY CLOUDFLARE_EMAIL FAKE_NOTICE
    export FAKE_NOW=1796724000 # 2026-12-08 10:00 UTC, "now" for "(x ago)" (bin/date)
    export SYSTA_NAMES_NAMESPACE=testns
}

run_script() { run bash "$SCRIPT" "$@"; }

# the output has a line matching this extended regex
has() { grep -Eq -- "$1" <<<"$output" || { echo "no line matches: $1"; echo "$output"; return 1; }; }
hasnt() { ! grep -Eq -- "$1" <<<"$output" || { echo "unexpected line: $1"; echo "$output"; return 1; }; }

# a call was logged (fixed string)
called() { grep -Fq -- "$1" "$CALLS" || { echo "no cf call: $1"; cat "$CALLS"; return 1; }; }
no_calls() { [ ! -s "$CALLS" ] || { echo "unexpected cf calls:"; cat "$CALLS"; return 1; }; }

# the include emails of the rule-groups update call for a group, one per line
update_emails() { grep -F "rule-groups update $1" "$CALLS" | sed 's/.*--body //; s/ -q$//' | jq -r '.include[].email.email'; }
