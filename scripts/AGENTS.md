<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# scripts

## Purpose
Laptop-side scripts. Today only the manual deploy of the Pi's container image; the normal path is CI publishing `:main` and the Pi's timer following it (`deploy/pi/`).

## Key Files
| File | Description |
|------|-------------|
| `pi-deploy-image.sh` | Builds the jar (`./gradlew build` in `web/`), extracts its layers into a new `web/build/layers-<tag>-<time>/`, builds an arm64 image from `web/Dockerfile.pi` tagged `git-<short sha>` (`-dirty` when tracked files have uncommitted changes) with `--build-arg GIT_COMMIT=<full sha>` (same `-dirty` rule), pushes it through an ssh tunnel (laptop `localhost:5001` to the Pi's `127.0.0.1:5000` registry) and prints each layer's size, runs `sudo /usr/local/bin/systa-deploy 127.0.0.1:5000/systa-web:<tag>` on `rpi3h` (stops when that fails), then prunes the Pi's registry: keeps the deployed tag and the 4 newest others, deletes the other tags' manifests, runs the registry's `garbage-collect`, warns above 5 GB. A failed prune does not fail the deploy |

## For AI Agents
### Working In This Directory
- Running `pi-deploy-image.sh` restarts the live app on the Pi and drops the controller connection. Do not run it unless the owner asks; the Pi should stay up (only a brief restart on deploy).
- The script reaches the Pi with the `rpi3h` ssh alias. Never build an `rpi@<ip>` address; on an ssh failure retry the alias before asking.
- While the systemd unit `systa-web` is active it still builds and pushes, then stops: `systa-deploy` refuses. Never run the container and the unit together.
- The deploy sequence lives once, in `deploy/pi/systa-deploy.sh`; change it there, not here.
- Keep the SPDX line and the usage header; keep `set -euo pipefail`.

### Testing Requirements
- No bats test covers this script. After editing, run `bash -n scripts/pi-deploy-image.sh` and `shellcheck` if installed. The `systa-deploy` sequence it calls is tested in `deploy/pi/test/`.

### Common Patterns
- Every run writes to a new uniquely named layers directory; nothing on the laptop is deleted. On the Pi it deletes old registry tags (needs `REGISTRY_STORAGE_DELETE_ENABLED=true` in `deploy/pi/compose.yml`), never Kiri's images.

## Dependencies
### Internal
- `web/` (Gradle build, `Dockerfile.pi`), `deploy/pi/systa-deploy.sh` and `deploy/pi/compose.yml` (registry on `127.0.0.1:5000`).

### External
- On the laptop: `git`, `docker buildx`, `ssh`, `curl`, `jq`, a JDK 25 for the jar's `extract` mode. On the Pi `rpi3h`: `sudo`, `docker compose` (Kiri), the `registry` service.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
