<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# systarest

## Purpose
Tests of SystaPi's S-Touch core classes embedded in the app (`web/src/main/java/de/freaklamarsch/systarest/`): the pixel renderer, the tap press logic, device discovery, the display object tree and the R-tree. The two top-level files test this fork's changes; `tests/` holds upstream's tests with few changes.

## Key Files
| File | Description |
|------|-------------|
| `FakeSTouchPressTest.java` | A tap is held for 3 replies (`FakeSTouch.PRESS_REPLIES`), then released; `connect()` lifts a finger left down. No real controller |
| `STouchCanvasTest.java` | Pixel-true drawing from uploaded resources: symbol centring and colours, right-anchored text, missing fonts draw nothing, chunked upload and activate, PNG output |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `tests/` | Upstream SystaPi tests, 4 files: `DeviceTouchSearchTest` (search message, password reply parsing), `FakeSTouchDisplayTest` (buttons, overlap, clear), `FakeSTouchTest` (replays recorded packet dumps from `web/src/test/resources/de/freaklamarsch/systarest/tests/*.h`), `RTreeTest` (add, find, remove nodes) |

## For AI Agents
### Working In This Directory
- These classes are GPL-3.0 upstream code. Keep edits to `tests/` small; new files get `// SPDX-License-Identifier: GPL-3.0-or-later`.
- Never commit captured controller resources: they are Paradigma's bitmaps. Build test fonts and symbols in code, as `STouchCanvasTest` does.

### Testing Requirements
- Never open a socket to the controller. `FakeSTouchTest` and `DeviceTouchSearchTest` work from recorded data.
- Never print `DeviceTouchDeviceInfo.password`.

### Common Patterns
- Plain JUnit 5 with package-private test classes; no Spring context.
- The press test names read as sentences (`a_tap_is_held_for_3_replies_and_then_released`).

## Dependencies
### Internal
- `de.freaklamarsch.systarest.*` in `web/src/main/java`.

### External
- JUnit 5.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
