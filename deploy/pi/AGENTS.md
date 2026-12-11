<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# pi

## Purpose
Runs systa-web as a container on `rpi3h` under Kiri's `docker compose`. `systa-deploy` installs a new image: `follow` pulls `ghcr.io/comdotlinux/systa-web:main` every 5 minutes through a systemd timer and deploys it when the digest is new; `systa-deploy <image-ref>` deploys one exact ref (laptop deploy, manual rollback).

## Key Files
| File | Description |
|------|-------------|
| `compose.yml` | Compose project `systa` at `/opt/systa-web/compose.yml`: `systa-web` (image from `SYSTA_WEB_IMAGE` in `/opt/systa-web/.env`, host network, `TZ=Europe/Berlin`, `STOUCH_TARGET_IP=192.168.10.100`, port 8095, `RES_OPTIONS=single-request`, env files `/etc/systa-web/names.env` required and `grafana.env` optional, volume `/var/lib/systa-web`) and `registry` (127.0.0.1:5000 only) |
| `systa-deploy.sh` | Installed as `/usr/local/bin/systa-deploy`, run as root. Refuses while unit `systa-web` is active (`follow`: does nothing), waits for `/internal/busy` to say idle (max 15 min), writes `SYSTA_WEB_IMAGE`, `compose up -d systa-web`, health check 120 s, rolls back to the previous image on failure. Keeps `main-seen`, `attempts` and `deploys.log` in `/var/lib/systa-deploy`; locks with `flock /run/systa-deploy.lock` |
| `systa-deploy.service` | Oneshot running `systa-deploy follow` with `DOCKER_CONFIG=/etc/systa-web/ghcr` (read-only GHCR login), `TimeoutStartSec=30min` |
| `systa-deploy.timer` | Starts the service 5 min after boot and 5 min after each run |
| `README-container.md` | One-time install, caveats (Kiri group is root-equivalent, no memory limits), revert to the systemd unit, image pruning |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `test/` | `systa-deploy.bats`: tests of `systa-deploy.sh` against fakes; no test reaches a registry, the Pi or the app |
| `test/bin/` | Fake `curl`, `df`, `docker`, `sleep`, `systemctl`, put first on PATH (`flock` is the real one); steered by `FAKE_*` variables, an unmocked call exits 99 |

## For AI Agents
### Working In This Directory
- Never run the container and the systemd unit `systa-web` together. `systa-deploy` enforces this; keep that check.
- The deploy sequence exists once, in `systa-deploy.sh`. `scripts/pi-deploy-image.sh` calls it over ssh; do not copy the logic.
- Never read, print or log the GHCR login in `/etc/systa-web/ghcr` or the env files under `/etc/systa-web/`; the owner places them. The script must never log in, never print the docker config, never start a missing container and never remove an image (pruning is the owner's, see `README-container.md`).
- Do not ssh to the Pi or run `systa-deploy` to try a change. A deploy restarts the app and drops the controller connection for several minutes (first start of a new image takes about 4.5 min in Kiri).
- The compose file's header comments describe how `SYSTA_WEB_IMAGE` is set; keep them true when editing.
- Keep the SPDX line on new files.

### Testing Requirements
- `bats deploy/pi/test/` (part of the CI `manage-access` job). Change the script and `systa-deploy.bats` together; add a fake in `test/bin/` before the script calls a new command.

### Common Patterns
- Test overrides via env: `SYSTA_DIR`, `SYSTA_STATE`, `SYSTA_LOCK`, `CALLS` (call log), `FAKE_RUNNING`, `FAKE_UNIT_ACTIVE`, `FAKE_PULL_FAIL`, `FAKE_LOCAL`, `FAKE_MAIN_DIGESTS`, `FAKE_FREE_KB`.
- A digest counts as seen after its second failed attempt, so a broken image is not retried every 5 minutes; still busy after 15 minutes leaves it unmarked.

## Dependencies
### Internal
- `web/Dockerfile.pi` (image), `scripts/pi-deploy-image.sh` (caller), `.github/workflows/ci.yml` (publishes `:main`), app endpoint `/internal/busy`.

### External
- Kiri (`docker`, `docker compose`), systemd, `curl`, `flock`, GHCR, `registry:2` image.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
