<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# homeassistant

## Purpose
Upstream's example Home Assistant integration for SystaPi: REST sensors, REST commands, scripts and a dashboard that talk to upstream's SystaREST and STouchREST servers on port 1337. This project defers Home Assistant (see the root `AGENTS.md`, Goal), and upstream's REST server is not in this repo, so none of this works against the Vaadin app. It stays as reference for what a later integration might need.

## Key Files
| File | Description |
|------|-------------|
| `README.md` | Upstream's install steps and file descriptions. |
| `configuration.yaml` | Example `include` lines for the other YAML files. |
| `systarestapi.yaml` | `rest` sensors polling `http://systapi:1337/SystaREST/status` every 10 s. |
| `stouchrestapi.yaml` | `rest_command` entries for `/STouchREST/connect`, `disconnect`, `touch`, `hasbutton`, `touchbutton`. |
| `systapi_scripts.yaml` | Scripts that change the heating program with button taps. The names match the controller's English menu. |
| `systapi_dashboard.yaml` | Dashboard definition with program buttons and the schema picture. |
| `schema.png`, `schema.svg` | Heating schema background for the dashboard (`.svg` is the editable source). |
| `homeassistant.tar.gz` | Archive of this directory, rebuilt by upstream's pre-commit hook; not a source of truth. |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none. If a YAML file changes, `homeassistant.tar.gz` goes stale (upstream's hook in `../maintenance/pre-commit` rebuilds it); do not hand-edit the archive and do not unpack it into this directory.
- These files are for upstream's setup, not this project's deploy. The scripts send real taps that change the heating, so never run or trigger them against the controller.
- One of upstream's REST endpoints, `/stouchrest/findsystacomfort`, prints the S-Touch UDP password. Never call it and never copy it into a new file.
- The hostname `systapi` and port 1337 are upstream defaults; this project's app uses other ports (see the root `AGENTS.md`, Build and run).

### Testing Requirements
No tests, no CI check. A YAML edit can only be tried in a Home Assistant instance, which this project does not run.

### Common Patterns
Sensor names are prefixed `systapi_`; scripts call one shared `rest_command` with `program_name` and a `touchbutton` id.

## Dependencies
### Internal
`../maintenance/pre-commit` (archive step). The REST API shape comes from upstream's `SystaRESTServer`, not in this repo; see `../../SYSTAPI.md`.

### External
Home Assistant, upstream's SystaPi REST server.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
