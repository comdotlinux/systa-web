<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# pi

## Purpose
Runs systa-web as a container on `rpi3h` under Kiri's `docker compose`. `systa-deploy` installs a new image: `follow` pulls `ghcr.io/comdotlinux/systa-web:main` every 5 minutes through a systemd timer and deploys it when the digest is new; `systa-deploy <image-ref>` deploys one exact ref (laptop deploy, manual rollback).

## Key Files
| File | Description |
|------|-------------|
| `compose.yml` | Compose project `systa` at `/opt/systa-web/compose.yml`: `systa-web` (image from `SYSTA_WEB_IMAGE` in `/opt/systa-web/.env`, host network, `init`, SIGTERM with 30 s grace, `TZ=Europe/Berlin`, `STOUCH_TARGET_IP=192.168.10.100`, `SERVER_ADDRESS=0.0.0.0`, port 8095, values file in `/var/lib/systa-web`, `RES_OPTIONS=single-request`, the app's log also as files in `/var/lib/systa-web/logs/` through Spring Boot's `LOGGING_` settings (5 MB per file, 2 GB in all, 365 days), env files `/etc/systa-web/names.env` required and `grafana.env` optional) and `registry` (`registry:2` pinned by digest, 127.0.0.1:5000 only, `REGISTRY_STORAGE_DELETE_ENABLED=true` for the laptop script's prune, data in `/var/lib/systa-registry`) |
| `systa-deploy.sh` | Installed as `/usr/local/bin/systa-deploy`, run as root. Checks a manual ref's format (regex, exit 2). Locks with `flock -n /run/systa-deploy.lock`. Refuses while unit `systa-web` is active (`follow`: exit 0). Warns below 5 GB free on `/`. Waits for `/internal/busy` to say idle (60 x 15 s; no wait when the app does not answer), writes `SYSTA_WEB_IMAGE` (via `.env.new`, then a rename), `compose up -d systa-web`, waits up to 120 s for container `systa-systa-web-1` on the new image and `busy` or `idle`. On failure it rolls back to the container's previous image, or to the last other `ok` image in `deploys.log` when the container already runs the new one. Keeps `main-seen`, `attempts` and `deploys.log` in `/var/lib/systa-deploy` |
| `systa-deploy.service` | Oneshot after `kiri.service` and `network-online.target`, running `systa-deploy follow` with `DOCKER_CONFIG=/etc/systa-web/ghcr` (read-only GHCR login), `StateDirectory=systa-deploy`, `TimeoutStartSec=30min` |
| `systa-deploy.timer` | Starts the service 5 min after boot and 5 min after each run ends (up to 30 s random delay) |
| `systa-container-names.sh` | Installed as `/usr/local/bin/systa-container-names` (root): writes the Alloy module `/etc/alloy/container-names.alloy` with the labels `name` and `image` per running container, matched on the cgroup id, because cAdvisor does not recognise Kiri's cgroup layout. Rewrites the file only when it differs |
| `systa-container-names.service`, `systa-container-names.timer` | Oneshot and its timer: 1 min after boot and 1 min after each run ends |
| `systa-health.sh` | Installed as `/usr/local/bin/systa-health` (root). Asks `http://127.0.0.1:8095/` (any HTTP answer is alive, no answer in 10 s a failure); after 4 failures in a row `docker restart -t 30 systa-systa-web-1` and a line in `/var/lib/systa-deploy/restarts.log`. Skips while it cannot take the deploy lock, while unit `systa-web` is active, while the container is not running (never starts it) and in the 90 s after the container started. Count in `health-fails`, written only on a change |
| `systa-health.service`, `systa-health.timer` | Oneshot (`StateDirectory=systa-deploy`) and its timer: 2 min after boot, then 30 s after each run ends, `AccuracySec=1s` |
| `README-container.md` | Kiri caveats (group is root-equivalent, no memory limits), one-time install, each deploy, the GHCR pull setup in 4 steps each with its revert (token placed by the owner), manual rollback, pause, image pruning by hand (owner only, never `docker image prune -a`), the app's log file (its limits, install, how to read it), revert to the systemd unit |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `test/` | `systa-deploy.bats`: tests of `systa-deploy.sh` against fakes; `systa-health.bats` and `systa-container-names.bats` make their fakes per test; no test reaches a registry, the Pi or the app |
| `test/bin/` | Fake `curl`, `df`, `docker`, `sleep`, `systemctl`, put first on PATH (`flock` is the real one); steered by `FAKE_*` variables. An unmocked call exits 99, except `sleep`, which logs and returns at once |

## For AI Agents
### Working In This Directory
- Never run the container and the systemd unit `systa-web` together. `systa-deploy` and `systa-health` enforce this; keep those checks.
- `systa-health` restarts only that one container and never starts a stopped one: the owner may have stopped it on purpose.
- The deploy sequence exists once, in `systa-deploy.sh`. `scripts/pi-deploy-image.sh` calls it over ssh; do not copy the logic.
- Never read, print or log the GHCR login in `/etc/systa-web/ghcr` or the env files under `/etc/systa-web/`; the owner places them. The script must never log in, never print the docker config, never start a missing container and never remove an image (pruning is the owner's, see `README-container.md`).
- Do not ssh to the Pi or run `systa-deploy` to try a change. A deploy restarts the app and drops the controller connection for several minutes (first start of a new image takes about 4.5 min in Kiri).
- The compose file's header comments describe how `SYSTA_WEB_IMAGE` is set; keep them true when editing.
- Keep the SPDX line on new files.

### Testing Requirements
- `bats deploy/pi/test/` (part of the CI `manage-access` job). Change the script and `systa-deploy.bats` together; add a fake in `test/bin/` before the script calls a new command.

### Common Patterns
- Script overrides, for the tests only: `SYSTA_DIR`, `SYSTA_STATE`, `SYSTA_LOCK`, `SYSTA_GHCR_CONFIG`. Fakes: `CALLS` (call log), `FAKE_RUNNING` (a file with the running image), `FAKE_BEFORE` (`idle`, `busy`, `busy:N`, `down`), `FAKE_DEAD`, `FAKE_UP_FAIL`, `FAKE_UP_KEEP`, `FAKE_CURL_PAGE`, `FAKE_UNIT_ACTIVE`, `FAKE_PULL_FAIL`, `FAKE_LOCAL`, `FAKE_MAIN_DIGESTS`, `FAKE_FREE_KB`.
- A test greps the script for `rm`, `rmi`, `rmdir`, `prune`, `unlink`, `truncate` outside comments and fails on any.
- A digest counts as seen after its second failed attempt, so a broken image is not retried every 5 minutes; still busy after 15 minutes leaves it unmarked.

## Dependencies
### Internal
- `web/Dockerfile.pi` (image), `scripts/pi-deploy-image.sh` (caller), `.github/workflows/ci.yml` (publishes `:main`), app endpoint `/internal/busy`.

### External
- Kiri (`docker`, `docker compose`), systemd, `curl`, `flock`, `df`, `awk`, GHCR, `registry:2` image. Tests: `bats`.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
