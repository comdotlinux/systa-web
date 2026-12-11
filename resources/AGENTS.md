<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# resources

## Purpose
Upstream (beep-projects/SystaPi, GPL-3.0) documentation material: contributor docs, the protocol notes, class diagrams and pictures for its README. `protocols.md` is the one file this project reads: it holds the reverse-engineering notes of the controller's protocols (S-Touch search, Wireshark dissector, S-Touch flow chart). This project's own findings are in the root `AGENTS.md`; the rest here is upstream's.

## Key Files
| File | Description |
|------|-------------|
| `protocols.md` | Reverse-engineering notes: S-Touch protocol, controller search, dissector, state diagram (mermaid). Links to `../helpers/stouch.lua`. |
| `DEVELOPMENT.md` | Upstream's guide to its Java services (`FakeSystaWeb`, `FakeSTouch`) and how to add attributes or UI elements. Refers to upstream's `build.sh` and `SystaRESTServer/`, not this Gradle build. |
| `CONTRIBUTING.md` | Upstream's contribution guide (issues and pull requests go to upstream). Does not apply: changes here are not sent upstream. |
| `fakestouch_classes.excalidraw`, `fakesystaweb_classes.excalidraw` | Class diagram sources (JSON, large) with `.excalidraw.png` exports beside them. |
| `SystaComfort_and_Pi.xcf` | GIMP source of the two `SystaComfort_and_Pi_*.png` photos. |
| `*.jpg`, `*.png` | Screenshots and photos used by upstream's README (`SYSTAPI.md`): dashboards, debug screen, dissector, ENC28J60 jumper settings, the Pi in the controller housing. |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `fakestouch/` | Screen images: real S-Touch screens and FakeSTouch renderings (see `fakestouch/AGENTS.md`) |
| `systapi/` | Upstream's logo and banner images (see `systapi/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none. `protocols.md` may get a short note when this project learns something about the protocol; keep upstream's text.
- Scripts and setup steps described in these docs are for upstream's Raspberry Pi setup and are not part of this project's deploy.
- One of upstream's REST endpoints, `/stouchrest/findsystacomfort`, prints the S-Touch UDP password. Never call it and never copy it. The sample output in `protocols.md` shows a password field; do not paste real values into any file.
- Do not read the images, `.xcf` or `.excalidraw` files in bulk. Open one image only when a task needs it.
- Never commit captured controller resources or menu recordings (the root `AGENTS.md`, Rules).

### Testing Requirements
No tests. After editing `protocols.md`, check that its relative links still resolve (for example `../helpers/stouch.lua`).

### Common Patterns
Docs start with the banner image `systapi/banner.png` and a "Back to README" link to upstream's README (`../SYSTAPI.md` in this repo).

## Dependencies
### Internal
`../helpers/stouch.lua`, `../SYSTAPI.md` (links to most files here).

### External
None at run time. Viewing the diagrams needs an Excalidraw editor or the PNG exports.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
