#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Pushes the Pi's image, already built as systa-web:ci, to the registry: first as $TAG, then as :main, the tag the Pi
# follows. Run by the publish job of ci.yml, after the owner's approval.
#
#   IMAGE=ghcr.io/<owner>/<repo> TAG=tree-<hash> .github/scripts/publish-image.sh
#
# It stops before any push unless all three hold:
# 1. The commit is still main's newest one: approving an older run must not move :main back.
# 2. The package is not public: a public package can never be made private again.
# 3. The package exists. CI must not create it, because GitHub's docs disagree on whether a package created by a
#    workflow of a public repo is public. The owner creates it once, privately (OWNER-TODO.md).
#
# Tests: bats .github/scripts/test/
set -euo pipefail
: "${IMAGE:?}" "${TAG:?}" "${GITHUB_SHA:?}" "${GITHUB_TOKEN:?}" "${GITHUB_ACTOR:?}" "${GITHUB_SERVER_URL:?}" "${GITHUB_REPOSITORY:?}"

stop() {
    echo "::error::$*"
    exit 1
}

head=$(git ls-remote "$GITHUB_SERVER_URL/$GITHUB_REPOSITORY" refs/heads/main | cut -f1)
[[ $head == "$GITHUB_SHA" ]] ||
    stop "main is at ${head:-an unknown commit}, this run built $GITHUB_SHA. Approve the run of main's newest commit instead."

# Does the registry show the package to this docker command? After the first publish the package has :main, before
# that only the owner's :bootstrap.
shows() {
    "$@" manifest inspect "$IMAGE:main" > /dev/null 2>&1 || "$@" manifest inspect "$IMAGE:bootstrap" > /dev/null 2>&1
}

# An empty config directory: docker without any login. A check that fails for another reason (the network) reads as
# "not public" too: this push cannot change the visibility, and the next run checks again.
if shows docker --config "$(mktemp -d)"; then
    stop "$IMAGE is public. It must be private, and a public package cannot be made private again (OWNER-TODO.md)."
fi
docker login "${IMAGE%%/*}" --username "$GITHUB_ACTOR" --password-stdin <<< "$GITHUB_TOKEN"
shows docker ||
    stop "$IMAGE does not exist, or this repository has no access to it. Create it first, privately (OWNER-TODO.md)."

docker tag systa-web:ci "$IMAGE:$TAG"
docker push "$IMAGE:$TAG"
# last: the Pi installs what :main points to
docker tag systa-web:ci "$IMAGE:main"
docker push "$IMAGE:main"
