<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# homeassistant

## Purpose
Upstream's example Home Assistant integration for SystaPi: REST sensors, REST commands, scripts and a dashboard that talk to upstream's SystaREST and STouchREST APIs at `http://systapi:1337`. This project defers Home Assistant (see the root `AGENTS.md`, Goal), and upstream's REST server is not in this repo, so none of this works against the Vaadin app. It stays as reference for a later integration.

## Key Files
| File | Description |
|------|-------------|
| `README.md` | Upstream's install steps (download `homeassistant.tar.gz` from upstream's latest release, copy `schema.png` to `www/systapi`, include the YAML files, add the dashboard) and file descriptions. |
| `configuration.yaml` | `default_config:` plus the three `!include` lines for `rest`, `rest_command` and `script`. |
| `systarestapi.yaml` | One `rest` resource polling `/SystaREST/status` every 10 s: `systapi_*` sensors (temperatures, operation modes, pump speeds, ...) and binary sensors (burner, pumps, `systapi_relay_bit00` to `bit15` from the `relay` field). |
| `stouchrestapi.yaml` | `rest_command` entries for `/STouchREST/connect`, `disconnect`, `touch`, `hasbutton`, `touchbutton`, `hastext`, `touchtext`, `automation`, and `systapi_heating_program_request`: one `/stouchrest/automation` call that connects, taps three fixed points, taps button `touchbutton` until the program name shows, taps the name and disconnects (timeout 60 s). |
| `systapi_scripts.yaml` | Eight scripts (Heating program 1 and 2, Contin. normal, comfort and reduce, Summer mode, Off, Party), each calling `systapi_heating_program_request` with the program name and button 19 or 20. The names match the controller's English menu. |
| `systapi_dashboard.yaml` | Dashboard with the eight program buttons, a `picture-elements` card over `/local/systapi/schema.png` (needs the `card_mod` custom card), and history graphs of the buffer temperatures and relays. |
| `schema.png`, `schema.svg` | Heating schema background for the dashboard; `schema.svg` is the Inkscape source. |
| `homeassistant.tar.gz` | Archive of this directory (README, YAML files, schema images), built by upstream's pre-commit hook; not a source of truth. |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none. If a file here changes, `homeassistant.tar.gz` goes stale (upstream's hook `../maintenance/pre-commit` rebuilds it, but it is not installed here). Do not hand-edit the archive and do not unpack it into this directory.
- These files are for upstream's setup, not this project's deploy. The scripts and the program request send real taps that change the heating for the whole house: never run or trigger them against the controller.
- Upstream's `/SystaREST/findsystacomfort` returns the S-Touch UDP password. Never call it and never copy it into a new file.
- The hostname `systapi` and port 1337 are upstream defaults; this project's app uses other ports (see the root `AGENTS.md`, Build and run).

### Testing Requirements
No tests, no CI check. A YAML edit can only be tried in a Home Assistant instance, which this project does not run.

### Common Patterns
Entity names are prefixed `systapi_`; every script calls the shared `rest_command.systapi_heating_program_request` with `program_name` and a `touchbutton` id.

## Dependencies
### Internal
`../maintenance/pre-commit` (archive step). The REST API shape comes from upstream's `SystaRESTServer`, not in this repo; `../../SYSTAPI.md` documents it.

### External
Home Assistant, the `card_mod` custom card (dashboard only), upstream's SystaPi REST server.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
