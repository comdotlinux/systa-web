<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# SystaPi_files

## Purpose
Upstream's files for setting up a Raspberry Pi OS image as a SystaPi: copied to the SD card's boot partition, they configure WiFi and the optional ENC28J60 Ethernet HAT at the first boot, then install dnsmasq, Java and upstream's `SystaRESTServer` as a systemd service. Upstream's steps are in `../SYSTAPI.md` (Getting Started). This project's Pi (`rpi3h`) was set up by hand and runs the Vaadin app, so none of this is used.

## Key Files
| File | Description |
|------|-------------|
| `cmdline.txt` | Kernel command line that starts `firstrun.sh` once; its `root=PARTUUID=` must be replaced by the value from the real SD card, else the Pi does not boot. |
| `firstrun.sh` | First boot: hostname, user, WiFi, timezone, keyboard, ENC28J60 switch; sets up `secondrun.service`. Has a configuration block at the top with example credentials. |
| `secondrun.sh` | Second boot, after the network is up: apt upgrade, enables IPv4 forwarding, installs dnsmasq, builds `SystaRESTServer` with its `build.sh` and installs the `SystaRESTServer.service` unit. |
| `thirdrun.sh` | Disables and removes `secondrun.service` and strips the `systemd.run` part from `cmdline.txt`. Its cleanup `rm` lines are partly commented out upstream. |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none.
- The scripts here are for upstream's Raspberry Pi setup and are not part of this project's deploy (see `../deploy/pi/` and `../scripts/`). They assume a Pi booted from a fresh image and reboot it; never run them on a dev machine or on `rpi3h`.
- `firstrun.sh` holds example values for user, password hash, WiFi name and WPA key. Never put real ones in this repo, and do not copy the example values into other files.
- One of upstream's REST endpoints, `/stouchrest/findsystacomfort`, prints the S-Touch UDP password. Never call it and never copy it. `secondrun.sh` installs the server that serves it.
- `secondrun.sh` copies `SystaRESTServer/` from `/boot`; that tree is not in this repo.

### Testing Requirements
None. Upstream asks for ShellCheck-clean shell scripts (`../resources/CONTRIBUTING.md`); run `shellcheck` on a file only after an edit, and do not run the scripts.

### Common Patterns
Three-stage boot: `firstrun.sh` (network) then `secondrun.sh` (software) then `thirdrun.sh` (cleanup), each logging to `/boot/*.log`. Copyright header "originated from https://github.com/beep-projects" stays.

## Dependencies
### Internal
`../helpers/enable_stouch.nft` (mentioned by `secondrun.sh`), `../SYSTAPI.md`.

### External
Raspberry Pi OS (Bookworm or newer), apt, dnsmasq, Azul OpenJDK, upstream's `SystaRESTServer`.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
