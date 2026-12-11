<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# fakestouch

## Purpose
Upstream's comparison images for FakeSTouch: nine 320x240 screenshots of the S-Touch app (`STouch_NN.png`) and the same nine as upstream's FakeSTouch drew them (`STouch_NN_fake.png`), plus one overview picture. The screenshots carry yellow outlines on the buttons. The fake renderings show texts, rectangles, colour fills and button outlines with their ids, but no symbols and not the controller's fonts; this project's `STouchCanvas` draws pixel-true from the uploaded resources instead.

## Key Files
| File | Description |
|------|-------------|
| `STouch_01.png` to `STouch_09.png` | 320x240 S-Touch app screens (for example the main menu, Tank, Heating circuit, a Hot water setting), button outlines in yellow. |
| `STouch_01_fake.png` to `STouch_09_fake.png` | The same screens as upstream's FakeSTouch renders them. |
| `fake_stouch_screens.png` | 1280x794 overview: three fake renderings above the matching three app screens (Tank, Heating circuit, main menu). |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none; images are binary, never dump them. Open one only when a task needs it.
- These are upstream's screens, not this controller's captures, and not a spec for this project's rendering. The repo rule still holds: never commit captured controller resources or menu recordings (they are Paradigma's bitmaps).
- Upstream's `/SystaREST/findsystacomfort` returns the S-Touch UDP password. Never call it and never copy it.

### Testing Requirements
None. No code or test in this repo reads these files (checked by a text search for their names).

### Common Patterns
Pairs: `STouch_NN.png` and `STouch_NN_fake.png`.

## Dependencies
### Internal
None. No doc in this repo links any file here, also not `../../SYSTAPI.md` (checked by a text search).

### External
None.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
