<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# helpers

## Purpose
Upstream (beep-projects/SystaPi, GPL-3.0) helper files for its Raspberry Pi setup: the HTML pages upstream's SystaREST server serves, a Wireshark dissector, a Python protocol test script, nftables rules, an update script, the Home Assistant example and maintenance scripts. Nothing in this project builds, tests or runs any of it. It stays as reference; `../resources/protocols.md` links `stouch.lua` and `systa_test.py`.

## Key Files
| File | Description |
|------|-------------|
| `stouch.lua` | Wireshark Lua dissector for the S-Touch protocol on UDP 3477: header, OK/ERR replies with the touch fields, and the command list with ids (SETBUTTON, PRINTXY, DRAWSYMBOL, FLASHRESOURCE, ...). Upstream calls it far from finished. Line 86 uses `\|\|`, which Lua does not accept: Wireshark rejects the file until it reads `or`. |
| `systa_test.py` | Upstream's Python 3 class `SystaComfort`: broadcast discovery on UDP 8001 (`0 1 A`), asks for the S-Touch port and the UDP password and prints both, then listens on UDP 22460 as a fake SystaWeb portal and replies to the controller's data packets. Run as a script it calls `find_pwd_offset()`, which also sends "parameter change" packets to the controller in a loop. |
| `enable_stouch.nft` | nftables rules for a SystaPi between the home WiFi (`wlan0`) and the controller (`eth0`): forwards the S-Touch app's broadcast (UDP 8001) and DNATs UDP 3477, 8001 and 30000-65535 both ways. Starts with `flush ruleset`; three `[...]` IP placeholders must be filled in. |
| `update.sh` | Upstream's "poor man's update": in `$HOME`, downloads a branch zip of upstream's GitHub repo, replaces `~/helpers` and `~/SystaRESTServer`, runs its `build.sh`, vacuums the systemd journal and restarts `SystaRESTServer.service`. |
| `systapidashboard.html` | Upstream's 24 h dashboard (served at `/SystaREST/dashboard`). Loads React, Chart.js and moment.js from CDNs; calls `/SystaREST/status`, `/SystaREST/findsystacomfort`, `/SystaREST/servicestatus` and the logging endpoints (`enablelogging`, `disablelogging`, `deletealllogs`, `getalllogs`). |
| `systapidashboard_flat.html` | The same dashboard with those libraries inlined (about 1 MB, works without internet). |
| `rawdatamonitor.html` | Raw data monitor (`/SystaREST/monitorrawdata`): a grid of the raw values from `/SystaREST/rawdata`, refreshed every 5 s. |
| `fakeremoteportal.html` | The same data as a German parameter list in the look of Paradigma's SystaWeb portal (`/SystaREST/monitorrawdata?theme=systaweb`). |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `homeassistant/` | Home Assistant example files for upstream's REST APIs (see `homeassistant/AGENTS.md`) |
| `maintenance/` | Upstream's developer scripts: jar updates, jar list, pre-commit hook (see `maintenance/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none. A changed file needs the dated "Modified ... for systa-web" notice under its header and an entry in the README's list of modified files (see the root `AGENTS.md`, Rules).
- The scripts here are for upstream's Raspberry Pi setup and are not part of this project's deploy. This project's Pi deploy lives in `../deploy/pi/` and `../scripts/`.
- Upstream's `/SystaREST/findsystacomfort` returns the S-Touch UDP password (`DeviceTouchPassword`, see `../SYSTAPI.md`). Never call it and never copy the password. `systa_test.py` prints it too: never run it, log it or paste its output.
- Do not run `systa_test.py`, `update.sh` or `enable_stouch.nft`. The nft file flushes the whole ruleset, `systa_test.py` talks to the real controller (and may send parameter changes), and `update.sh` deletes and replaces directories in `$HOME`.
- The HTML pages expect upstream's REST server on port 1337, which this repo left out. They do not work against the Vaadin app.
- `../.gitattributes` marks `helpers/*.html` as `linguist-documentation`, so GitHub does not count them as code.

### Testing Requirements
No tests. Nothing here is built or run by CI.

### Common Patterns
Most upstream files start with a "this file originated from https://github.com/beep-projects" copyright header ("Do not remove the lines above"). Keep it.

## Dependencies
### Internal
`../resources/protocols.md` (links `stouch.lua` and `systa_test.py`), `../SystaPi_files/` (`secondrun.sh` copies `helpers/` to the Pi and enables IPv4 forwarding for `enable_stouch.nft`), `../SYSTAPI.md` (documents the endpoints the pages call).

### External
Wireshark (dissector), Python 3 (`systa_test.py`), nftables, upstream's SystaREST server (HTML pages).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
