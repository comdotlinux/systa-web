<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# systarest

## Purpose
Tests of SystaPi's S-Touch core classes embedded in the app (`web/src/main/java/de/freaklamarsch/systarest/`): the pixel renderer, the tap press logic, device discovery, the display object tree and the R-tree. The two top-level files are new for this fork; `tests/` holds upstream's tests.

## Key Files
| File | Description |
|------|-------------|
| `FakeSTouchPressTest.java` | A tap is held for `FakeSTouch.PRESS_REPLIES` replies, then released, and the next tap is held again. `connect()` lifts a finger left down: a `DatagramSocket` on loopback plays a controller that answers "device in use" |
| `STouchCanvasTest.java` | `STouchCanvas` with a font and symbol set built in the test: symbols centred on their position, right-anchored text, missing fonts and symbols draw nothing, a chunked upload becomes active only on activate, garbage is rejected, the PNG is 320x240 |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `tests/` | Upstream SystaPi tests, 4 files. `DeviceTouchSearchTest`: the search message, the search and password reply strings, from in-test strings. `FakeSTouchDisplayTest`: add, find, overlap, clear buttons. `FakeSTouchTest`: replays upstream's recorded packet dumps (`web/src/test/resources/de/freaklamarsch/systarest/tests/*.h`) through `FakeSTouch.processCommands`, no socket; its only change is loading them as classpath resources. `RTreeTest`: add, find, remove, contains, tree shape |

## For AI Agents
### Working In This Directory
- These are GPL-3.0 upstream tests. Keep edits to `tests/` small; a changed upstream file gets a dated "Modified ... for systa-web" line in its header, like `FakeSTouchTest`. New files start with `// SPDX-License-Identifier: GPL-3.0-or-later`.
- Never commit captured controller resources: they are Paradigma's bitmaps. Build test fonts and symbols in code, as `STouchCanvasTest` does.

### Testing Requirements
- Never open a socket to the controller. The only socket here is the loopback stand-in in `FakeSTouchPressTest`.
- Never print `DeviceTouchDeviceInfo.password`. The "1234" in the tests is the recorded dumps' value, not the house controller's.
- Done means the full build has 0 failures; never `@Disabled`.

### Common Patterns
- Plain JUnit 5, package-private test classes, no Spring context. The fork's tests use AssertJ, upstream's JUnit assertions.
- The fork's test names read as sentences (`a_tap_is_held_for_3_replies_and_then_released`); upstream's are `testXxx` or camel case.

## Dependencies
### Internal
- `de.freaklamarsch.systarest.*` in `web/src/main/java`.

### External
- JUnit 5, AssertJ.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
