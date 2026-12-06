#!/usr/bin/env bash
# Who may use the heating page: the Cloudflare Access groups "Heating viewers" and "Heating admins".
#
#   cloudflare/manage-access.sh list                 who is in which group
#   cloudflare/manage-access.sh awaiting-approvals [days]  denied logins of people in no group (default 7 days)
#   cloudflare/manage-access.sh view    <email>      let them in, view only
#   cloudflare/manage-access.sh admin   <email>      view + operate (Take control)
#   cloudflare/manage-access.sh unadmin <email>      back to view only (ends within 15 min)
#   cloudflare/manage-access.sh remove  <email>      out of both groups
#
# awaiting-approvals shows the exact email a person used (Apple relay addresses too) after they tried to log in;
# the dashboard has the same under Zero Trust -> Logs -> Access. Uses the cf CLI from mise and its login (`cf auth login` if a command says you are not logged in).
set -euo pipefail

export CLOUDFLARE_ACCOUNT_ID=9e23ef4f5a3f91e7ec62ad4ad3f4cc2b
VIEWERS=b4cca8fd-c9d2-4b1b-8995-0cef96eb522e
ADMINS=e74d1bcf-b59d-4c80-92b5-17a5ddfffd84

usage() { sed -n '2,9p' "$0" | sed 's/^# \{0,1\}//'; exit "${1:-1}"; }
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

cmd=$1
if [ "$cmd" = list ]; then
    echo "Heating viewers:"; emails "$VIEWERS" | sed 's/^/  /'
    echo "Heating admins:";  emails "$ADMINS" | sed 's/^/  /'
    exit 0
fi

if [ "$cmd" = awaiting-approvals ]; then
    days=${2:-7}
    [[ "$days" =~ ^[0-9]+$ ]] || usage
    known=$( { emails "$VIEWERS"; emails "$ADMINS"; } | jq -R . | jq -s .)
    cf zero-trust access logs access-requests list --limit 1000 -q \
        --since "$(date -u -d "-$days days" +%FT%TZ)" 2>&1 | sed -n '/^[\[{]/,$p' |
        jq -r --argjson known "$known" '
            (if type == "array" then . else .result end)
            | map(select(.allowed == false and (.app_domain | startswith("wds3331.munich-tech.de"))
                         and ((.user_email // "") != "") and ((.user_email | ascii_downcase) as $e | $known | index($e) | not)))
            | group_by(.user_email | ascii_downcase)
            | map({email: (.[0].user_email | ascii_downcase), last: (map(.created_at) | max), tries: length,
                   via: (map({oidc: "apple", google: "google", onetimepin: "email PIN"}[.connection] // .connection)
                         | unique | join(","))})
            | sort_by(.last) | reverse
            | if length == 0 then "Nobody waiting (last '"$days"' days)."
              else (["LAST TRY (UTC)", "TRIES", "VIA", "EMAIL"] | @tsv),
                   (.[] | [(.last | sub("\\.[0-9]+"; "") | sub("T"; " ") | sub("Z$"; "")), .tries, .via, .email] | @tsv)
              end' | column -t -s $'\t'
    exit 0
fi

[ $# -eq 2 ] || usage
email=$(tr '[:upper:]' '[:lower:]' <<<"$2")
[[ "$email" =~ ^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$ ]] || { echo "Not an email: $2" >&2; exit 1; }

case "$cmd" in
    view)    change "$VIEWERS" add "$email" ;;
    admin)   change "$VIEWERS" add "$email"; change "$ADMINS" add "$email" ;;
    unadmin) change "$ADMINS" remove "$email" ;;
    remove)  change "$ADMINS" remove "$email"; change "$VIEWERS" remove "$email" ;;
    *)       usage ;;
esac
