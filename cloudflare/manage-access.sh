#!/usr/bin/env bash
# Who may use the heating page: the Cloudflare Access groups "Heating viewers" and "Heating admins".
#
#   cloudflare/manage-access.sh list                 who is in which group: name, first and last login; also names of people in no group
#   cloudflare/manage-access.sh awaiting-approvals [days]  denied logins of people in no group (default 7 days); short: ap
#   cloudflare/manage-access.sh view    <email> [name]  let them in, view only
#   cloudflare/manage-access.sh admin   <email> [name]  view + operate (Take control)
#   cloudflare/manage-access.sh name    <email> <name>  set or change the name the page greets them with
#   cloudflare/manage-access.sh unname  <email>      delete that one name from KV (cf asks to confirm)
#   cloudflare/manage-access.sh unadmin <email>      back to view only (ends within 15 min)
#   cloudflare/manage-access.sh remove  <email>      out of both groups (the name stays in KV; unname drops it)
#
# Names live in the Workers KV namespace wds3331-heating-system-names (key: lower-case email, value: the name), not in this repo;
# people can also set their own on the page. This script uses KV directly with your cf login; the app only reaches
# it through cloudflare/names-worker. See cloudflare/names.md.
#
# awaiting-approvals shows the exact email a person used (Apple relay addresses too) after they tried to log in;
# the dashboard has the same under Zero Trust -> Logs -> Access. Uses the cf CLI from mise and its login (`cf auth login` if a command says you are not logged in).
# Tests (a fake cf, nothing reaches Cloudflare): bats cloudflare/test/
set -euo pipefail

export CLOUDFLARE_ACCOUNT_ID=9e23ef4f5a3f91e7ec62ad4ad3f4cc2b
VIEWERS=b4cca8fd-c9d2-4b1b-8995-0cef96eb522e
ADMINS=e74d1bcf-b59d-4c80-92b5-17a5ddfffd84
# the id of the KV namespace wds3331-heating-system-names (not secret), created 2026-12-08; see cloudflare/names.md
NAMES_NS=${SYSTA_NAMES_NAMESPACE:-968f5f14206043ba8d4fe3ea0fa56e05}

usage() { sed -n '2,11p' "$0" | sed 's/^# \{0,1\}//'; exit "${1:-1}"; }
case "${1:-}" in "" | -h | --help | help) usage 0 ;; esac

# mise installs the cf CLI on first use
cf() { mise x npm:cf@1.0.0-rc.7 -- cf "$@"; }

group() { # prints the group's JSON
    cf zero-trust access rule-groups get "$1" -q 2>&1 | sed -n '/^[\[{]/,$p' | jq '.result // .'
}

emails() { group "$1" | jq -r '.include[] | .email.email // empty' | sort; }

# change <group-id> add|remove <email>: rewrites the group's include list with the email added or removed
change() {
    local body
    body=$(group "$1" | jq --arg op "$2" --arg e "$3" '
        {name, exclude, require,
         include: (if $op == "add"
                   then (if any(.include[]; .email.email == $e) then .include else .include + [{email: {email: $e}}] end)
                   else [.include[] | select(.email.email != $e)] end)}')
    if [ "$2" = remove ] && [ "$(jq '.include | length' <<<"$body")" -eq 0 ]; then
        echo "Refusing to empty the group: an empty include matches nobody, but keep at least the owner in it." >&2
        exit 1
    fi
    cf zero-trust access rule-groups update "$1" --body "$body" -q >/dev/null
    echo "$(jq -r .name <<<"$body"): $2 $3"
}

# json <cf args>: runs cf and prints its JSON answer only (cf may print notices before it)
json() { cf "$@" -q 2>/dev/null | sed -n '/^[\[{]/,$p'; }

# names: a JSON object email -> name of every key in KV; {} when the namespace isn't set or KV can't be read.
# shortcut: one page of keys (1000) and one bulk read (100 keys); page with --cursor when the house has more people
names() {
    [ -n "$NAMES_NS" ] || { echo '{}'; return; }
    local keys out
    keys=$(json kv keys list --namespace-id "$NAMES_NS" --limit 1000 |
        jq -c 'if type == "array" then . else .result end | if type == "array" then map(.name) else [] end' 2>/dev/null) || keys=
    [ -n "$keys" ] && [ "$keys" != "[]" ] || { echo '{}'; return; }
    out=$(json kv keys bulk-get --namespace-id "$NAMES_NS" --body "$(jq -c '{keys: .[:100]}' <<<"$keys")" |
        jq -c '.result.values // .values // {} | objects' 2>/dev/null) || out=
    echo "${out:-{\}}"
}

need_namespace() {
    [ -n "$NAMES_NS" ] || { echo "Set NAMES_NS (or SYSTA_NAMES_NAMESPACE) first, see cloudflare/names.md" >&2; exit 1; }
}

# set_name <email> <name>: writes the name to KV, replacing any earlier one
set_name() {
    need_namespace
    # --body=: a name starting with "-" stays the value, never a flag
    cf kv keys put "$1" --namespace-id "$NAMES_NS" --body="$2" -q >/dev/null
    echo "Name of $1: $2"
}

# seen: a JSON object lower-case email -> {n: Cloudflare's name, c: created_at, l: last_successful_login} of every
# Access user, all pages; {} if unreadable. Access creates the user at their first successful login, so "created" is
# that first login, not when they were added to a group; someone who never logged in is absent.
seen() {
    local page=1 all='[]' batch last=
    while [ "$page" -le 50 ]; do # 5000 users: far more than a house; stops a CLI that ignores --page
        batch=$(json zero-trust access users list --page "$page" --per-page 100 |
            jq -c 'if type == "array" then . else (.result // []) end' 2>/dev/null) || batch=
        [ -n "$batch" ] && [ "$batch" != "[]" ] && [ "$batch" != "$last" ] || break
        all=$(jq -c --argjson b "$batch" '. + $b' <<<"$all")
        last=$batch; page=$((page + 1))
    done
    jq -c 'map(select(.email) | {key: (.email | ascii_downcase), value: {n: .name, c: .created_at,
        l: .last_successful_login}}) | from_entries' <<<"$all" 2>/dev/null || echo '{}'
}

# jq: an ISO time from Cloudflare in local time, minutes, and how long ago ("2026-12-07 23:50 (10 minutes ago)");
# null = "never". Needs --argjson now "$NOW".
NOW=$(date +%s)
WHEN='def n(u): "\(.) \(u)\(if . == 1 then "" else "s" end) ago";
      def ago: ($now - .) | floor | if . < 60 then "just now" elif . < 3600 then ./60 | floor | n("minute")
               elif . < 172800 then ./3600 | floor | n("hour") else ./86400 | floor | n("day") end;
      def when: if . then sub("\\.[0-9]+"; "") as $t  # catch gets the error, not the time: hence $t
                | try ($t | fromdateiso8601 | "\(strflocaltime("%Y-%m-%d %H:%M")) (\(ago))")
                  catch ($t | sub("T"; " ") | .[0:16]) else "never" end;'

# table <known> <seen> [extra headers]: one row per stdin line "email[<tab>extra columns]": the email as given, name
# (KV, else Cloudflare's, marked), created and last login in local time ("never" = no login through Access yet), extras
table() {
    { printf '  EMAIL\tNAME\tCREATED\tLAST LOGIN%s\n' "${3:+$'\t'$3}"
      jq -Rr --argjson now "$NOW" --argjson known "$1" --argjson seen "$2" "$WHEN"'
        select(. != "") | split("\t") as $f | ($f[0] | ascii_downcase) as $e
        | ["  " + $f[0],
           ($known[$e] // (if ($seen[$e].n // "") != "" then $seen[$e].n + " (Cloudflare)" else "-" end)),
           ($seen[$e].c | when), ($seen[$e].l | when)] + $f[1:] | @tsv'
    } | column -t -s $'\t'
}

cmd=$1
if [ "$cmd" = list ]; then
    viewers=$(emails "$VIEWERS"); admins=$(emails "$ADMINS")
    known=$(names); seen=$(seen)
    echo "Heating viewers:"; table "$known" "$seen" <<<"$viewers"
    echo "Heating admins:";  table "$known" "$seen" <<<"$admins"
    # names whose email is in no group (left, or never let in): kept until unname
    others=$(jq -r --arg in "$viewers"$'\n'"$admins" '($in | split("\n")) as $g | keys[] | select(. as $e | $g | index($e) | not)' <<<"$known")
    if [ -n "$others" ]; then echo "Names of people in no group:"; table "$known" "$seen" <<<"$others"; fi
    echo "Times are local. CREATED is the person's first login through Cloudflare Access, not when they joined a group;"
    echo "never = not logged in yet. A name marked (Cloudflare) comes from the login provider; set one with: name <email> <name>"
    exit 0
fi

if [ "$cmd" = awaiting-approvals ] || [ "$cmd" = ap ]; then
    days=${2:-7}
    [[ "$days" =~ ^[0-9]+$ ]] || usage
    ingroup=$( { emails "$VIEWERS"; emails "$ADMINS"; } | jq -R ascii_downcase | jq -s .)
    # one row per person, newest denied try first: the exact email they used, then tries, last try, login methods
    # cf's errors stay on the terminal (e.g. "not logged in"); set -e then stops here
    waiting=$(cf zero-trust access logs access-requests list --limit 1000 -q \
        --since "$(date -u -d "-$days days" +%FT%TZ)" | sed -n '/^[\[{]/,$p' |
        jq -r --argjson now "$NOW" --argjson ingroup "$ingroup" "$WHEN"'
            (if type == "array" then . else .result end)
            | map(select(.allowed == false and (.app_domain | startswith("wds3331.munich-tech.de"))
                         and ((.user_email // "") != "") and ((.user_email | ascii_downcase) as $e | $ingroup | index($e) | not)))
            | group_by(.user_email | ascii_downcase)
            | map({email: (max_by(.created_at).user_email), last: (map(.created_at) | max), tries: length,
                   via: (map({oidc: "apple", google: "google", onetimepin: "email PIN"}[.connection] // .connection)
                         | unique | join(","))})
            | sort_by(.last) | reverse
            | .[] | [.email, .tries, (.last | when), .via] | @tsv')
    if [ -z "$waiting" ]; then echo "Nobody waiting (last $days days)."; exit 0; fi
    table "$(names)" "$(seen)" $'TRIES\tLAST TRY\tVIA' <<<"$waiting"
    echo "Times are local; TRIES and LAST TRY count denied logins in the last $days days. CREATED and LAST LOGIN are"
    echo "Cloudflare's first and last successful login (never = not let in yet). Let someone in with: view <email> [name]"
    exit 0
fi

case "$cmd" in
    view | admin) [ $# -eq 2 ] || [ $# -eq 3 ] || usage ;;
    name)         [ $# -eq 3 ] || usage ;;
    unname)       [ $# -eq 2 ] || usage ;;
    *)            [ $# -eq 2 ] || usage ;;
esac
email=$(tr '[:upper:]' '[:lower:]' <<<"$2")
# never starts with "-": the email is a positional argument of cf (kv keys put/delete) and must not read as a flag
[[ "$email" =~ ^[^-@[:space:]][^@[:space:]]*@[^@[:space:]]+\.[^@[:space:]]+$ ]] || { echo "Not an email: $2" >&2; exit 1; }
# as the page checks a typed name (Names.valid): trimmed, 1 to 40 code points, no control or format characters
# (Unicode-wide, so also C1 controls and bidi overrides; jq's regex knows the categories, bash's doesn't)
name=
if [ $# -eq 3 ]; then
    name=$(jq -nr --arg n "$3" '$n | sub("^\\s+"; "") | sub("\\s+$"; "")
        | select(length >= 1 and length <= 40 and (test("[\\p{Cc}\\p{Cf}]") | not))')
    [ -n "$name" ] || { echo "Not a name (one line, 1 to 40 characters, no control characters)" >&2; exit 1; }
fi

case "$cmd" in
    view)    change "$VIEWERS" add "$email" ;;
    admin)   change "$VIEWERS" add "$email"; change "$ADMINS" add "$email" ;;
    name)    ;;
    unname)  need_namespace; cf kv keys delete "$email" --namespace-id "$NAMES_NS" ;;
    unadmin) change "$ADMINS" remove "$email" ;;
    remove)  change "$ADMINS" remove "$email"; change "$VIEWERS" remove "$email" ;;
    *)       usage ;;
esac
if [ -n "$name" ]; then set_name "$email" "$name"; fi
