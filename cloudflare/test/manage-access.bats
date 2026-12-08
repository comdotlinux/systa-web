#!/usr/bin/env bats
# Tests for cloudflare/manage-access.sh against a fake `mise`/cf (see bin/mise); no test reaches Cloudflare.
# Run: bats cloudflare/test/

load helpers

setup() { setup_sandbox; }

@test "the fake mise refuses an unknown cf call with 99" {
    run mise x npm:cf@1.0.0-rc.7 -- cf zero-trust access apps delete x
    [ "$status" -eq 99 ]
    [[ "$output" == *"unmocked call"* ]]
}

@test "no arguments prints usage and exits 0" {
    run_script
    [ "$status" -eq 0 ]
    [[ "$output" == *"awaiting-approvals"* ]]
    no_calls
}

# ---- list

@test "list: groups, KV name beats the Cloudflare name, Cloudflare name is marked, - when none, never" {
    run_script list
    [ "$status" -eq 0 ]
    has '^Heating viewers:'
    has '^Heating admins:'
    has 'EMAIL +NAME +CREATED +LAST LOGIN'
    has 'alice@example.com +Alice KV +2026-01-02 03:04 \(340 days ago\) +2026-12-01 10:00 \(7 days ago\)'
    has 'bob@example.com +Bob Cloud \(Cloudflare\) +2026-02-03 04:05 \(308 days ago\) +never'
    has 'carol@example.com +- +never +never'
}

# regression: the KV keys filter once failed on cf's bare array, so list showed no KV names at all
@test "list: with both a KV and a Cloudflare name the KV name shows, not (Cloudflare)" {
    run_script list
    [ "$status" -eq 0 ]
    has 'alice@example.com +Alice KV '
    hasnt 'Alice Cloud'
}

@test "list: names of people in no group" {
    run_script list
    has '^Names of people in no group:'
    has 'zed@example.com +Zed Gone +never +never'
}

@test "list: no 'no group' section when every KV name is in a group" {
    echo '[{"name":"alice@example.com"}]' > "$FX/kv-keys.json"
    echo '{"values":{"alice@example.com":"Alice KV"}}' > "$FX/kv-values.json"
    run_script list
    hasnt 'Names of people in no group'
}

@test "list: still works when KV has no keys" {
    echo '[]' > "$FX/kv-keys.json"
    run_script list
    [ "$status" -eq 0 ]
    has 'alice@example.com +Alice Cloud \(Cloudflare\)'
}

@test "list: cf notices before the JSON are ignored" {
    FAKE_NOTICE=1 run_script list
    [ "$status" -eq 0 ]
    has 'alice@example.com +Alice KV +2026-01-02 03:04'
    hasnt 'notice'
}

@test "list: how long ago, in the largest whole unit; an unreadable time is shown as it came" {
    # now = 2026-12-08 10:00 UTC (FAKE_NOW)
    echo '[{"name":"Carol Cloud","email":"carol@example.com","created_at":"2026-12-08T09:59:30.123Z","last_successful_login":"2026-12-08T09:59:00Z"},
           {"name":"Bob Cloud","email":"bob@example.com","created_at":"2026-12-08T09:50:00Z","last_successful_login":"2026-12-08T10:05:00Z"},
           {"name":"Alice Cloud","email":"alice@example.com","created_at":"2026-12-06T10:00:01Z","last_successful_login":"soon"}]' > "$FX/users-1.json"
    run_script list
    [ "$status" -eq 0 ]
    has 'carol@example.com +Carol Cloud \(Cloudflare\) +2026-12-08 09:59 \(just now\) +2026-12-08 09:59 \(1 minute ago\)'
    # a time ahead of this clock: "just now", never negative
    has 'bob@example.com +Bob Cloud \(Cloudflare\) +2026-12-08 09:50 \(10 minutes ago\) +2026-12-08 10:05 \(just now\)'
    has 'alice@example.com +Alice KV +2026-12-06 10:00 \(47 hours ago\) +soon$'
}

@test "list: reads more than one page of Access users" {
    echo '[{"name":"Carol Cloud","email":"carol@example.com","created_at":"2026-03-04T05:06:00Z","last_successful_login":null}]' > "$FX/users-2.json"
    run_script list
    has 'carol@example.com +Carol Cloud \(Cloudflare\) +2026-03-04 05:06 \(279 days ago\) +never'
    called "--page 3"
}

# ---- awaiting-approvals

@test "ap: only denied logins to the heating app of people in no group, newest first" {
    run_script ap
    [ "$status" -eq 0 ]
    has 'EMAIL +NAME +CREATED +LAST LOGIN +TRIES +LAST TRY +VIA'
    has 'dave@example.com +- +never +never +2 +2026-12-08 09:00 \(1 hour ago\) +email PIN,google'
    has 'Eve@Example.com +Eve Cloud \(Cloudflare\) +2026-11-05 12:00 \(32 days ago\) +2026-11-06 12:30 \(31 days ago\) +1 +2026-12-07 22:00 \(12 hours ago\) +apple'
    has 'ivan@example.com +- +never +never +1 +2026-12-06 08:00 \(2 days ago\) +github'
    [[ "$output" == *dave@example.com*Eve@Example.com*ivan@example.com* ]]
    hasnt 'alice'      # already in a group, matched case-insensitively
    hasnt 'frank'      # allowed
    hasnt 'grace'      # another app
    called "--since "
}

@test "ap: awaiting-approvals is the same as ap and takes a days argument" {
    run_script awaiting-approvals 3
    [ "$status" -eq 0 ]
    has 'dave@example.com'
    called "--limit 1000"
}

@test "ap: Nobody waiting" {
    echo '[]' > "$FX/logs.json"
    run_script ap 3
    [ "$status" -eq 0 ]
    [ "$output" = "Nobody waiting (last 3 days)." ]
}

@test "ap: a bad days argument prints usage and exits 1" {
    run_script ap soon
    [ "$status" -eq 1 ]
    [[ "$output" == *"awaiting-approvals"* ]]
    run_script ap -1
    [ "$status" -eq 1 ]
}

# ---- view / admin

@test "view: adds the lower-cased email to the viewers group, keeps the others" {
    run_script view New.Person@Example.com
    [ "$status" -eq 0 ]
    [ "$output" = "Heating viewers: add new.person@example.com" ]
    [ "$(update_emails "$VIEWERS")" = $'alice@example.com\nbob@example.com\ncarol@example.com\nnew.person@example.com' ]
    ! called "kv keys put"
}

@test "view: someone already in the group is not added twice" {
    run_script view ALICE@example.com
    [ "$status" -eq 0 ]
    [ "$(update_emails "$VIEWERS" | grep -c alice)" -eq 1 ]
}

@test "view with a name: group updated and the name put in KV" {
    run_script view new@example.com "  New Person  "
    [ "$status" -eq 0 ]
    [[ "$output" == *"Name of new@example.com: New Person" ]]
    update_emails "$VIEWERS" | grep -qx new@example.com
    called "kv keys put new@example.com --namespace-id testns --body=New Person -q"
}

@test "admin: adds to viewers and admins" {
    run_script admin new@example.com Nina
    [ "$status" -eq 0 ]
    update_emails "$VIEWERS" | grep -qx new@example.com
    update_emails "$ADMINS" | grep -qx new@example.com
    [[ "$output" == *"Heating admins: add new@example.com"* ]]
    called "--body=Nina"
}

@test "view and admin take at most an email and a name" {
    run_script view a@example.com Name extra
    [ "$status" -eq 1 ]
    no_calls
}

# ---- name / unname

@test "name: puts the name in KV and does not touch the groups" {
    run_script name Alice@Example.com "Alice Two"
    [ "$status" -eq 0 ]
    [ "$output" = "Name of alice@example.com: Alice Two" ]
    called "kv keys put alice@example.com --namespace-id testns --body=Alice Two -q"
    ! called "rule-groups update"
}

@test "name: needs an email and a name" {
    run_script name alice@example.com
    [ "$status" -eq 1 ]
    no_calls
}

@test "unname: deletes the key" {
    run_script unname Alice@Example.com
    [ "$status" -eq 0 ]
    called "kv keys delete alice@example.com --namespace-id testns"
}

@test "name: a name starting with - is the value, not a flag" {
    run_script name alice@example.com -dash
    [ "$status" -eq 0 ]
    called "--body=-dash"
}

# ---- validation

@test "a bad email is rejected before any cf call" {
    for e in notanemail "a@b" "a b@example.com" "@example.com" "a@@example.com"; do
        run_script view "$e"
        [ "$status" -eq 1 ]
        [[ "$output" == *"Not an email"* ]]
    done
    no_calls
}

@test "an email starting with - is rejected (it would read as a cf flag)" {
    run_script unname -x@example.com
    [ "$status" -eq 1 ]
    [[ "$output" == *"Not an email"* ]]
    run_script view --body@example.com
    [ "$status" -eq 1 ]
    no_calls
}

@test "names: empty, blank, over 40 characters and control characters are rejected" {
    long=$(printf 'a%.0s' {1..41})
    bidi=$(printf 'a\xe2\x80\xaeb')   # U+202E right-to-left override
    for n in "" "   " "$long" $'a\tb' $'a\nb' $'a\x01b' "$bidi"; do
        run_script name a@example.com "$n"
        [ "$status" -eq 1 ]
        [[ "$output" == *"Not a name"* ]]
    done
    run_script view a@example.com "$long"
    [ "$status" -eq 1 ]
    no_calls
}

@test "names: 40 characters are fine, counted as code points not bytes" {
    ok=$(printf 'a%.0s' {1..40})
    uni=$(printf 'ä%.0s' {1..40})
    run_script name a@example.com "$ok"
    [ "$status" -eq 0 ]
    run_script name a@example.com "$uni"
    [ "$status" -eq 0 ]
    called "--body=$uni"
}

@test "an unknown command prints usage and exits 1" {
    run_script frobnicate a@example.com
    [ "$status" -eq 1 ]
    no_calls
}

# ---- remove / unadmin

@test "unadmin: refuses to empty the admins group" {
    run_script unadmin alice@example.com
    [ "$status" -eq 1 ]
    [[ "$output" == *"Refusing to empty the group"* ]]
    ! called "rule-groups update"
}

@test "remove: refuses when it would empty a group, before changing the other" {
    run_script remove alice@example.com
    [ "$status" -eq 1 ]
    [[ "$output" == *"Refusing to empty the group"* ]]
    ! called "rule-groups update"
}

@test "remove: takes someone out of both groups; the KV name stays" {
    run_script remove Bob@example.com
    [ "$status" -eq 0 ]
    [ "$(update_emails "$VIEWERS")" = $'alice@example.com\ncarol@example.com' ]
    [ "$(update_emails "$ADMINS")" = "alice@example.com" ]
    ! called "kv keys"
}
