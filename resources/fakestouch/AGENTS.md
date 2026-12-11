<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# fakestouch

## Purpose
Upstream's comparison images for FakeSTouch: nine 320x240 S-Touch screens (`STouch_NN.png`) and the same nine as FakeSTouch drew them (`STouch_NN_fake.png`), plus one overview picture. The fake renderings show text only (no symbols or fonts from the controller); this project's `STouchCanvas` draws pixel-true from the uploaded resources instead. Only the overview picture is used by upstream's README.

## Key Files
| File | Description |
|------|-------------|
| `STouch_01.png` to `STouch_09.png` | 320x240 screens of the S-Touch app (from upstream's controller). |
| `STouch_01_fake.png` to `STouch_09_fake.png` | The same screens as upstream's FakeSTouch renders them. |
| `fake_stouch_screens.png` | 1280x794 overview of the screens. |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none; images are binary, never dump them. Open one only when a task needs it.
- These are not this controller's captures and are not a spec for this project's rendering. The repo rule still holds: never commit captured controller resources or menu recordings (they are Paradigma's bitmaps).
- One of upstream's REST endpoints, `/stouchrest/findsystacomfort`, prints the S-Touch UDP password. Never call it and never copy it.

### Testing Requirements
None. No test reads these files (checked only by name; grep the tests before deleting or renaming anything).

### Common Patterns
Pairs: `STouch_NN.png` and `STouch_NN_fake.png`.

## Dependencies
### Internal
`../../SYSTAPI.md` links `fake_stouch_screens.png`; the pairs are not linked by name in the docs.

### External
None.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
