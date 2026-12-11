<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# helpers

## Purpose
Upstream (beep-projects/SystaPi, GPL-3.0) helper files for its Raspberry Pi setup: static HTML dashboards for upstream's REST server, a Wireshark dissector, a protocol test script, nftables rules, an update script and the Home Assistant example. This project does not use any of it at run time. It stays as reference, mainly `stouch.lua` and `systa_test.py` for the protocol work (see `../resources/protocols.md`).

## Key Files
| File | Description |
|------|-------------|
| `stouch.lua` | Wireshark dissector for the S-Touch UDP protocol (unfinished upstream). Copy into Wireshark's plugin folder to use. |
| `systa_test.py` | Upstream's Python 3 class `SystaComfort` for reverse-engineering the controller: discovery, S-Touch password, connection test. Sends UDP to the controller. |
| `enable_stouch.nft` | nftables rules that forward the S-Touch app's broadcast (UDP 8001) and display traffic (UDP 3477) through a SystaPi sitting between WiFi and the controller. Placeholders in `[...]` must be filled in; starts with `flush ruleset`. |
| `update.sh` | Upstream's "poor man's update": downloads a branch zip from upstream's GitHub and replaces the local `SystaRESTServer` (not in this repo). |
| `systapidashboard.html`, `systapidashboard_flat.html` | Upstream's dashboard pages; fetch `/SystaREST/status`, `/SystaREST/findsystacomfort`, `/SystaREST/servicestatus` from the REST server. |
| `rawdatamonitor.html`, `fakeremoteportal.html` | Upstream's raw data monitor pages; fetch `/SystaREST/rawdata`. |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `homeassistant/` | Home Assistant example files for upstream's REST APIs (see `homeassistant/AGENTS.md`) |
| `maintenance/` | Upstream's developer scripts: jar updates, version check, pre-commit hook (see `maintenance/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none. A changed file needs the dated "Modified ... for systa-web" notice under its header and an entry in the README's list of modified files (see the root `AGENTS.md`, Rules).
- The scripts here are for upstream's Raspberry Pi setup and are not part of this project's deploy. This project's Pi deploy lives in `../deploy/pi/` and `../scripts/`.
- One of upstream's REST endpoints, `/stouchrest/findsystacomfort`, prints the S-Touch UDP password. Never call it and never copy it. The same goes for the password field in `systa_test.py` output: do not log or print it.
- Do not run `systa_test.py`, `update.sh` or `enable_stouch.nft` here. The nft file flushes the whole ruleset, and the others talk to the real controller or the network.
- The dashboards expect upstream's REST server, which this repo left out. They do not work against the Vaadin app.

### Testing Requirements
No tests. Nothing here is built or run by CI.

### Common Patterns
Every upstream file starts with a "this file originated from https://github.com/beep-projects" copyright header ("Do not remove the lines above"). Keep it.

## Dependencies
### Internal
`../resources/protocols.md` (protocol notes, links to `stouch.lua`), `../SystaPi_files/` (its `secondrun.sh` mentions `enable_stouch.nft` and IPv4 forwarding).

### External
Wireshark (dissector), Python 3 (`systa_test.py`), nftables, upstream's SystaREST server (dashboards).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
