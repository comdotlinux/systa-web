<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# systarest

## Purpose
SystaPi's S-Touch core (beep-projects/SystaPi, GPL-3.0), embedded in the same JVM so the app needs no REST server: UDP discovery, the S-Touch protocol, a fake S-Touch client that keeps an object tree of the controller's screen. SystaPi's REST server was left out. Two files are this project's own, not upstream: `STouchCanvas` (the pixel-true screen) and `ScreenTexts` (in this package because the object tree is package-private).

## Key Files
| File | Description |
|------|-------------|
| `DeviceTouchSearch.java` | UDP discovery of the controller: `search()` returns a `DeviceTouchDeviceInfo` (info string, UDP password, S-Touch port). Modified 2026-12-05: unicast to env `STOUCH_TARGET_IP`, because broadcasts are dropped on the controller's network. `DeviceTouchDeviceInfo` carries the password: never log it |
| `FakeSTouch.java` | The S-Touch client session: `connect()`, `disconnect()`, `touch(x, y)`, `getDisplay()`, `getObjectTree()` (JSON), `getScreenAsImage()` (upstream AWT image), `processCommands(packet)`. Modified 2026-12-05: draws on `STouchCanvas`, accepts the font and symbol upload and reports its checksum back, no UDP password in the debug line. Modified 2026-12-07: a tap is held for 3 replies (`PRESS_REPLIES`) and released inside the reply that carries the last press; no finger down on connect |
| `FakeSTouchDisplay.java` | The display's object tree (texts, rectangles, circles, buttons; `Display*` inner classes), the object tree as JSON (`jakarta.json`), and the `STouchCanvas` it draws on (`getCanvas()`). Modified 2026-12-05: text anchor from style bits `0x30`, font type, symbols, canvas pixels |
| `STouchProtocol.java` | Parsers and writers for the S-Touch commands, the `STouchCommand` enum, the shapes (`TextXY`, `Button`, `Symbol`, ...). Decodes controller text as windows-1252. Modified 2026-12-05: texts keep their raw, untrimmed bytes for drawing |
| `STouchCanvas.java` | Own file. The 320x240 screen as RGB pixels, drawn from the fonts and symbols the controller uploads (resource format in its javadoc). Keeps the upload (`uploaded()` progress, `getResources()`/`setResources()` for a later session). Ids 0-2 are built into the app and not drawn. `toPng()` encodes without AWT, so it also works in a native image |
| `RTree.java`, `RTreeNode.java` | Spatial index behind the object tree; `findContainingObject(x, y)` finds the object at a point |
| `ColorNamer.java` | Color names for the colors in the JSON object tree |
| `ScreenTexts.java` | Own file. `positioned(display)`: the non-blank texts top to bottom, left to right (`Text(x, y, text)`, `y` is the bottom row). `buttons(display)`: touch areas by button id (`Area`, corners inclusive). `of(display)`: one line per text. `describe(display)`: every text with position and style, and every button, for mapping menus |

## For AI Agents
### Working In This Directory
- Keep changes to upstream files small. Each changed upstream file carries a dated `Modified ... for systa-web` notice under its header (GPL-3.0 section 5a): add or update it with the change, and keep the table of modified files in `../../../../../../README.md` (after "Based on SystaPi commit") current. Currently modified: `DeviceTouchSearch` (2026-12-05), `FakeSTouch` (2026-12-05, 2026-12-07), `FakeSTouchDisplay` (2026-12-05), `STouchProtocol` (2026-12-05), and the test `tests/FakeSTouchTest` (2026-12-06).
- New files here get `// SPDX-License-Identifier: GPL-3.0-or-later` and the line `// Written for systa-web, not part of upstream SystaPi.` (as `ScreenTexts` and `STouchCanvas` have).
- Never call or add anything that prints the UDP password or `DeviceTouchDeviceInfo.password`.
- Every `touch()` reaches the real heating. Do not tap without asking; read-only work (connect, screen, object tree, disconnect) is fine, and the official app is locked out while connected.
- Never commit captured controller resources (fonts, symbols, `tour-record*/`): they are Paradigma's bitmaps.
- The REST classes of SystaPi are deliberately absent; do not add an endpoint that sends touches around the edit lock.

### Testing Requirements
- Tests live in `../../../../../test/java/de/freaklamarsch/systarest/` (see its `AGENTS.md`): upstream ones in `tests/`, own ones (`STouchCanvasTest`, `FakeSTouchPressTest`) beside them. Run `./gradlew test` from `web/`.
- Tests use recorded dumps or a fake controller on localhost; none reach the real controller.

### Common Patterns
- The app reads the screen through `ScreenTexts`, never through the package-private tree.
- `FakeSTouchDisplay`'s methods are synchronized on the display; take its lock when reading several parts at once, as `ScreenTexts` and `FakeSTouch.touch` do.

## Dependencies
### Internal
- Used by `io.github.comdotlinux.stouch`: `ControllerSession` (`FakeSTouch`, `FakeSTouchDisplay`, `STouchCanvas`, `ScreenTexts`), `LiveValues` and `ServiceFrames` (`DeviceTouchSearch`), `MenuTour` (`ScreenTexts.Area`, `describe`), `HeatingValues` and `ui/Dashboard` (`ScreenTexts.Text`).

### External
- `jakarta.json-api` (`FakeSTouchDisplay`'s JSON), JDK `java.net` UDP, `java.awt` only for the upstream `getScreenAsImage()`.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
