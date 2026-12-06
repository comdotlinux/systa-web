#!/usr/bin/env bash
# Who may use the heating page: the Cloudflare Access groups "Heating viewers" and "Heating admins".
#
#   cloudflare/heating-people.sh list                 who is in which group
#   cloudflare/heating-people.sh view    <email>      let them in, view only
#   cloudflare/heating-people.sh admin   <email>      view + operate (Take control)
#   cloudflare/heating-people.sh unadmin <email>      back to view only (ends within 15 min)
#   cloudflare/heating-people.sh remove  <email>      out of both groups
#
# Find the exact email a person used (Apple relay addresses too) under Zero Trust -> Logs -> Access after they tried
# to log in. Uses the cf CLI from mise and its login (`cf auth login` if a command says you are not logged in).
set -euo pipefail

export CLOUDFLARE_ACCOUNT_ID=9e23ef4f5a3f91e7ec62ad4ad3f4cc2b
VIEWERS=b4cca8fd-c9d2-4b1b-8995-0cef96eb522e
ADMINS=e74d1bcf-b59d-4c80-92b5-17a5ddfffd84
CF="$(mise where npm:cf@1.0.0-rc.7)/node_modules/.bin/cf"

usage() { sed -n '2,8p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }

group() { # prints the group's JSON
    "$CF" zero-trust access rule-groups get "$1" -q 2>&1 | sed -n '/^[\[{]/,$p' | jq '.result // .'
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
    "$CF" zero-trust access rule-groups update "$1" --body "$body" -q >/dev/null
    echo "$(jq -r .name <<<"$body"): $2 $3"
}

[ $# -ge 1 ] || usage
cmd=$1
if [ "$cmd" = list ]; then
    echo "Heating viewers:"; emails "$VIEWERS" | sed 's/^/  /'
    echo "Heating admins:";  emails "$ADMINS" | sed 's/^/  /'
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
