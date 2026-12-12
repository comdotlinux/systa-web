<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# deploy

## Purpose
Files that run on the Raspberry Pi (`rpi3h`) in production. Only `pi/` exists.

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `pi/` | Compose file, `systa-deploy` script, the `systa-health` restart check, their systemd services and timers, install notes and bats tests (see `pi/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- These files are copied to the Pi by hand (`scp`, then `install`; steps in `pi/README-container.md`) to `/opt/systa-web/compose.yml`, `/usr/local/bin/systa-deploy` and `/etc/systemd/system/`. Editing them here changes nothing live. Do not ssh to the Pi to apply them unless asked.
- Never run the container and the systemd unit `systa-web` together: the controller accepts one S-Touch client.

### Testing Requirements
- `bats deploy/pi/test/` (also run by the CI job `manage-access`).

## Dependencies
### Internal
- `web/Dockerfile.pi` builds the image these files run. `.github/workflows/ci.yml` publishes it to GHCR as `:main` (the timer's source); `scripts/pi-deploy-image.sh` pushes laptop builds to the Pi's registry.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
