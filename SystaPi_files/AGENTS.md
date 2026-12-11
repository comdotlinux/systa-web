<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# SystaPi_files

## Purpose
Upstream's files for setting up a Raspberry Pi OS image as a SystaPi. Copied to the SD card's boot partition (by hand, or by `../install_systapi.sh`), they configure WiFi and the optional ENC28J60 Ethernet HAT at the first boot, then set up a static IP on `eth0`, dnsmasq as DHCP server and fake DNS for Paradigma's remote portal, Java and upstream's `SystaRESTServer` as a systemd service. Upstream's steps are in `../SYSTAPI.md` (Getting Started). This project's Pi (`rpi3h`) was set up by hand and runs the Vaadin app, so none of this is used.

## Key Files
| File | Description |
|------|-------------|
| `cmdline.txt` | Kernel command line that runs `/boot/firstrun.sh` once (`systemd.run=`, then reboot). Its `root=PARTUUID=` must be the value from the real SD card, else the Pi does not boot; `../install_systapi.sh` sets it. |
| `firstrun.sh` | First boot, logs to `/boot/firstrun.log`: links files from `/boot/firmware` (Bookworm), copies `IP_PREFIX` and `USERNAME` into `secondrun.sh`, sets hostname, user, SSH, WiFi, timezone and keyboard, enables the ENC28J60 overlay, installs `secondrun.service`, removes its own `systemd.run` from `cmdline.txt`. Has a configuration block at the top with example credentials. |
| `secondrun.sh` | Second boot, after the network is up, logs to `/boot/secondrun.log`: enables IPv4 forwarding, runs `apt full-upgrade` three times, adds the NetworkManager profile `SystaConnect` on `eth0` (hard-coded `192.168.11.1/24`, not `IP_PREFIX`), configures dnsmasq (DHCP on `eth0`, `paradigma.remoteportal.de` pointing to the Pi), installs Azul Zulu JDK 11, copies `SystaRESTServer/` and `helpers/` from `/boot` to the user's home, builds the server with its `build.sh`, installs `SystaRESTServer.service`, adds `thirdrun.sh` to `cmdline.txt` and reboots. |
| `thirdrun.sh` | Third boot: stops, disables and deletes `secondrun.service`, strips `systemd.run` from `cmdline.txt`. Its `/boot` cleanup lines are all commented out upstream. |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none.
- The scripts here are for upstream's Raspberry Pi setup and are not part of this project's deploy (see `../deploy/pi/` and `../scripts/`). They run as root on a Pi booted from a fresh image, change system files and reboot it; never run them on a dev machine or on `rpi3h`, and never run `../install_systapi.sh` (it writes an SD card).
- `firstrun.sh` holds example values for user, password hash, WiFi name and WPA key. Never put real ones in this repo, and do not copy the example values into other files.
- Upstream's `/SystaREST/findsystacomfort` returns the S-Touch UDP password. Never call it and never copy it. `secondrun.sh` installs the server that serves it.
- `secondrun.sh` copies `SystaRESTServer/` from `/boot`; that tree is not in this repo.
- `../install_systapi.sh` reads `HOSTNAME` and `USERNAME` from `firstrun.sh` with `grep "^HOSTNAME="` and `grep "^USERNAME="`; keep those lines in that form.

### Testing Requirements
None. Upstream asks for ShellCheck-clean shell scripts (`../resources/CONTRIBUTING.md`); run `shellcheck` on a file only after an edit, and do not run the scripts.

### Common Patterns
Three-stage boot, each stage started from `cmdline.txt` or a oneshot unit and ending in a reboot: `firstrun.sh` (system and network), `secondrun.sh` (software), `thirdrun.sh` (cleanup). The first two log to `/boot/*.log`. The copyright header "originated from https://github.com/beep-projects" stays.

## Dependencies
### Internal
`../install_systapi.sh` (copies these files to the SD card), `../helpers/` (copied to the Pi; `secondrun.sh` enables forwarding for `../helpers/enable_stouch.nft`), `../SYSTAPI.md`.

### External
Raspberry Pi OS (Bookworm or newer: `secondrun.sh` uses `nmcli`), apt, dnsmasq, Azul Zulu JDK 11, upstream's `SystaRESTServer`.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
