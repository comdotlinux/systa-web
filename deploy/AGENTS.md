<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# deploy

## Purpose
Files that run on the Raspberry Pi (`rpi3h`) in production. Only `pi/` exists.

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `pi/` | Compose file, `systa-deploy` script, its systemd service and timer, install notes and bats tests (see `pi/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- These files are copied to the Pi by hand or by the owner (`/opt/systa-web/compose.yml`, `/usr/local/bin/systa-deploy`); editing them here changes nothing live. Do not ssh to the Pi to apply them unless asked.
- Never run the container and the systemd unit `systa-web` together: the controller accepts one S-Touch client.

### Testing Requirements
- `bats deploy/pi/test/`.

## Dependencies
### Internal
- `web/Dockerfile.pi` builds the image these files run; `scripts/pi-deploy-image.sh` and `.github/` feed it.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
