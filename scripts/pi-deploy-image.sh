#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Build systa-web on the laptop and deploy it as a container to the Pi (rpi3h), sending only the changed image layers.
#
#   scripts/pi-deploy-image.sh
#
# 1. ./gradlew build in web/, extract the jar's layers into web/build/layers-<tag>-<time>/ (a new dir every run).
# 2. docker buildx build an arm64 image from web/Dockerfile.pi, tag git-<short sha> (+ -dirty for uncommitted changes).
# 3. Push through an ssh tunnel (laptop localhost:5001 -> Pi 127.0.0.1:5000, the registry from deploy/pi/compose.yml).
#    Docker allows plain HTTP to localhost registries, so no insecure-registry setting is needed on the laptop.
# 4. On the Pi: sudo systa-deploy 127.0.0.1:5000/systa-web:<tag> (deploy/pi/systa-deploy.sh, the same code the
#    timer runs): pull, wait until /internal/busy says idle (max 15 min; no wait when the app is down), set the image in
#    /opt/systa-web/.env, docker compose up -d systa-web, wait up to 120 s for /internal/busy to answer. On failure the
#    container's previous image is started again.
# 5. After a good deploy: prune the Pi's local registry (prune_registry below).
#
# One-time Pi setup and the revert to systemd: deploy/pi/README-container.md.
set -euo pipefail

PI=rpi3h
LOCAL_PORT=5001
repo=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
cd "$repo"

tag="git-$(git rev-parse --short HEAD)"
commit=$(git rev-parse HEAD)
[[ -n $(git status --porcelain --untracked-files=no) ]] && tag+="-dirty" && commit+="-dirty"
layers="build/layers-$tag-$(date +%Y%m%d-%H%M%S)"
image="localhost:$LOCAL_PORT/systa-web:$tag"

echo "== build $tag"
(cd web && ./gradlew build && java -Djarmode=tools -jar build/libs/systa-web-1.0-SNAPSHOT.jar \
    extract --layers --launcher --destination "$layers")
docker buildx build --platform linux/arm64 --provenance=false --build-arg GIT_COMMIT="$commit" -f web/Dockerfile.pi -t "$image" --load "web/$layers"

echo "== push $image through the tunnel to $PI"
ssh -N -o ExitOnForwardFailure=yes -L "$LOCAL_PORT:127.0.0.1:5000" "$PI" &
tunnel=$!
trap 'kill "$tunnel" 2>/dev/null || true' EXIT
for _ in $(seq 1 20); do
    curl -sf "http://localhost:$LOCAL_PORT/v2/" >/dev/null && break
    sleep 0.5
done
# Shows "Pushed" or "Layer already exists" per layer.
docker push "$image"
echo "Layer sizes (compressed bytes), unchanged ones were not sent:"
curl -sf -H 'Accept: application/vnd.oci.image.manifest.v1+json' \
    "http://localhost:$LOCAL_PORT/v2/systa-web/manifests/$tag" | jq -r '.layers[] | "\(.size)\t\(.digest)"'
kill "$tunnel" 2>/dev/null || true
trap - EXIT

echo "== deploy $tag on $PI"
# Fails (and stops this script) when the deploy failed, also after a rollback.
# shellcheck disable=SC2029 # $tag is meant to expand here, on the laptop
ssh "$PI" sudo /usr/local/bin/systa-deploy "127.0.0.1:5000/systa-web:$tag"

ssh "$PI" bash -s -- "$tag" <<'REMOTE'
set -euo pipefail
tag=$1
dir=${SYSTA_DIR:-/opt/systa-web}

# After a good deploy: keep the running tag and the 4 newest others in the registry, remove the rest, then
# garbage-collect their layers. Needs REGISTRY_STORAGE_DELETE_ENABLED=true (deploy/pi/compose.yml).
KEEP_OTHERS=4
prune_registry() {
    local reg=http://127.0.0.1:5000 repo=systa-web data=/var/lib/systa-registry
    local accept='application/vnd.docker.distribution.manifest.v2+json, application/vnd.docker.distribution.manifest.list.v2+json, application/vnd.oci.image.manifest.v1+json, application/vnd.oci.image.index.v1+json'
    digest() { curl -fsSI -H "Accept: $accept" "$reg/v2/$repo/manifests/$1" | tr -d '\r' | sed -n 's/^[Dd]ocker-[Cc]ontent-[Dd]igest: //p'; }
    # Tags newest first, by the mtime of each tag's link file (readable by root only).
    local tags kept=" $1 " old=() t
    tags=$(sudo sh -c "stat -c '%Y %n' $data/docker/registry/v2/repositories/$repo/_manifests/tags/*/current/link" \
        | sort -rn | awk '{n = split($2, a, "/"); print a[n-2]}')
    local others=0
    for t in $tags; do
        [[ $t == "$1" ]] && continue
        if ((others < KEEP_OTHERS)); then kept+="$t "; others=$((others + 1)); else old+=("$t"); fi
    done
    local keptdigests=" " d
    for t in $kept; do keptdigests+="$(digest "$t") "; done
    local removed=0
    for t in "${old[@]}"; do
        d=$(digest "$t")
        if [[ $keptdigests == *" $d "* ]]; then echo "Registry: $t shares its manifest with a kept tag; left alone."; continue; fi
        echo "Registry: removing $t"
        curl -fsS -X DELETE "$reg/v2/$repo/manifests/$d" && removed=$((removed + 1))
    done
    if ((removed > 0)); then
        sudo docker compose -f "$dir/compose.yml" exec -T registry registry garbage-collect --delete-untagged /etc/docker/registry/config.yml
    fi
    local used
    used=$(sudo du -sm "$data" | cut -f1)
    echo "Registry: kept$kept(${used} MB used)."
    ((used <= 5120)) || echo "WARNING: registry data is over 5 GB." >&2
}

prune_registry "$tag" || echo "Registry clean-up failed; the deploy itself is fine." >&2
REMOTE
