<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# resources

## Purpose
Upstream (beep-projects/SystaPi, GPL-3.0) documentation material: contributor docs, the protocol notes, class diagrams and pictures for upstream's README (`../SYSTAPI.md` here). Nothing in this project's build, tests or app reads these files. The root `AGENTS.md` points to `protocols.md` for upstream's reverse-engineering notes; this project's own findings are in the root `AGENTS.md` and in `../docs/status.md`.

## Key Files
| File | Description |
|------|-------------|
| `protocols.md` | Short reverse-engineering notes: the S-Touch app as a canvas, the controller search (sample `systa_test.py` output), the Wireshark dissector, and a small mermaid state diagram of the S-Touch screens. Links `../helpers/systa_test.py`, `../helpers/stouch.lua` and `s-touch_dissector.jpg`. |
| `DEVELOPMENT.md` | Upstream's guide to its Java services: `FakeSystaWeb` and `SystaIndex` (not in this repo), `FakeSTouch`, `STouchProtocol`, `FakeSTouchDisplay` (in `../web/src/main/java/de/freaklamarsch/systarest/`, modified here), with worked examples for a new attribute, UI element and command. Refers to upstream's `build.sh` and pre-commit hook, not this Gradle build. |
| `CONTRIBUTING.md` | Upstream's contribution guide (issues, discussions and pull requests on upstream's GitHub; ShellCheck for shell scripts). Does not apply: changes here are not sent upstream. |
| `fakestouch_classes.excalidraw`, `fakesystaweb_classes.excalidraw` | Class diagram sources (Excalidraw JSON, large); `DEVELOPMENT.md` shows their `.excalidraw.png` exports. |
| `SystaComfort_and_Pi_open.png`, `SystaComfort_and_Pi_closed.png`, `SystaComfort_and_Pi.xcf` | Photos of the Pi Zero with ENC28J60 HAT inside the open and closed controller housing; the `.xcf` is their GIMP source. |
| `SystaPi.jpg` | Photo of the Pi Zero with ENC28J60 HAT on top of the controller. Not linked by any doc here. |
| `enc28j60_right.jpg`, `enc28j60_wrong.jpg` | Correct and wrong jumper settings of the ENC28J60 HAT. |
| `systapidashboard.jpg`, `rawData_react_html.jpg`, `systaWeb_react_html.jpg`, `debug_screen.jpg` | Screenshots of upstream's dashboard, raw data monitor (both themes) and debug screen. |
| `s-touch_dissector.jpg` | Screenshot of the dissector in Wireshark (used by `protocols.md`). |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `fakestouch/` | Screen images: S-Touch screens and FakeSTouch renderings (see `fakestouch/AGENTS.md`) |
| `systapi/` | Upstream's logo and banner images (see `systapi/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none. `protocols.md` may get a short note when this project learns something about the protocol; keep upstream's text and add the dated "Modified ... for systa-web" notice (root `AGENTS.md`, Rules).
- Scripts and setup steps described in these docs (`build.sh`, the pre-commit hook) are for upstream's setup and are not part of this project's build or deploy.
- Upstream's `/SystaREST/findsystacomfort` returns the S-Touch UDP password. Never call it and never copy it. The sample output in `protocols.md` shows a password field (`None`); do not paste real values into any file.
- Do not read the images, `.xcf` or `.excalidraw` files in bulk. Open one image only when a task needs it.
- Never commit captured controller resources or menu recordings (root `AGENTS.md`, Rules).

### Testing Requirements
No tests. After editing `protocols.md`, check that its relative links still resolve (for example `../helpers/stouch.lua`).

### Common Patterns
The three docs start with the banner `systapi/banner.png` and a "Back to README" link to `../README.md`. Upstream's README was renamed `../SYSTAPI.md` here, so that link now opens this project's README.

## Dependencies
### Internal
`../helpers/stouch.lua` and `../helpers/systa_test.py` (linked from `protocols.md`), `../SYSTAPI.md` (links the docs and most images here).

### External
None at run time. Viewing the diagrams needs an Excalidraw editor or the PNG exports.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
