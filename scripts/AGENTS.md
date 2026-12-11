<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# scripts

## Purpose
Laptop-side scripts. Today only the manual deploy of the Pi's container image; the normal path is CI publishing `:main` and the Pi's timer following it (`deploy/pi/`).

## Key Files
| File | Description |
|------|-------------|
| `pi-deploy-image.sh` | Builds the jar (`./gradlew build` in `web/`), extracts its layers into a new `web/build/layers-<tag>-<time>/`, builds an arm64 image from `web/Dockerfile.pi` tagged `git-<short sha>` (`-dirty` when tracked files changed), pushes it through an ssh tunnel (laptop `localhost:5001` to the Pi's `127.0.0.1:5000` registry), runs `sudo systa-deploy <ref>` on `rpi3h`, then prunes the Pi's registry (keeps the deployed tag and the 4 newest others) |

## For AI Agents
### Working In This Directory
- Running `pi-deploy-image.sh` restarts the live app on the Pi and drops the controller connection. Do not run it unless the owner asks; the Pi should stay up (only a brief restart on deploy).
- The script reaches the Pi with the `rpi3h` ssh alias. Never build an `rpi@<ip>` address; on an ssh failure retry the alias before asking.
- It never runs while the systemd unit `systa-web` is active (`systa-deploy` refuses). Never run the container and the unit together.
- The deploy sequence lives once, in `deploy/pi/systa-deploy.sh`; change it there, not here.
- Keep the SPDX line and the usage header; keep `set -euo pipefail`.

### Testing Requirements
- No bats test covers this script. After editing, run `bash -n scripts/pi-deploy-image.sh` and `shellcheck` if installed. The `systa-deploy` sequence it calls is tested in `deploy/pi/test/`.

### Common Patterns
- Every run writes to a new uniquely named layers directory; nothing is deleted.

## Dependencies
### Internal
- `web/` (Gradle build, `Dockerfile.pi`), `deploy/pi/systa-deploy.sh` and `deploy/pi/compose.yml` (registry on `127.0.0.1:5000`).

### External
- `docker buildx`, `ssh`, `curl`, `jq`, a JDK 25 for the jar's `extract` mode, the Pi `rpi3h`.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
