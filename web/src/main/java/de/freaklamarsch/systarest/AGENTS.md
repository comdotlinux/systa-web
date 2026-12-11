<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# systarest

## Purpose
SystaPi's S-Touch core (beep-projects/SystaPi, GPL-3.0), embedded in the same JVM so the app needs no REST server: UDP discovery, the S-Touch protocol, a fake S-Touch client that keeps an object tree of the controller's screen, and a pixel-true canvas. Only SystaPi's REST server was left out. `ScreenTexts` is the one file written for systa-web; it lives in this package because the object tree is package-private.

## Key Files
| File | Description |
|------|-------------|
| `DeviceTouchSearch.java` | UDP discovery of the controller (info string, UDP password, S-Touch port). Modified: unicast to env `STOUCH_TARGET_IP`, because broadcasts are dropped on the controller's network. `DeviceTouchDeviceInfo` carries the password: never log it |
| `FakeSTouch.java` | The S-Touch client session: `connect()`, `disconnect()`, `touch(x, y)`, `getDisplay()`, `getObjectTree()`, `getScreenAsImage()`, `processCommands(packet)`. Modified: draws on `STouchCanvas`, accepts the font/symbol upload, no password in the debug line, a tap is held for 3 replies (`PRESS_REPLIES`) and released inside the reply that carries the last press |
| `FakeSTouchDisplay.java` | The display's object tree: texts, rectangles, circles, buttons, with the `Display*` wrappers. Modified: text anchor from style bits `0x30`, font type, symbols, canvas pixels |
| `STouchProtocol.java` | Parsers for every S-Touch command and the `STouchCommand` enum. Modified: texts keep raw untrimmed bytes for drawing. Decodes controller text as windows-1252 |
| `STouchCanvas.java` | The 320x240 screen as pixels, drawn from the uploaded fonts and symbols (resource format in its javadoc). Ids 0-2 are built into the app and not drawn. `toPng()` gives the image |
| `RTree.java`, `RTreeNode.java` | Spatial index behind the object tree (touch lookup by x/y) |
| `ColorNamer.java` | Color name lookup, used by `FakeSTouchDisplay` |
| `ScreenTexts.java` | Written for systa-web: `positioned(display)` returns the non-blank texts top to bottom, left to right (`Text(x, y, text)`, `y` is the bottom row); `buttons(display)` returns the touch areas by button id (`Area`) |

## For AI Agents
### Working In This Directory
- Keep changes to upstream files small. Each changed upstream file carries a dated `Modified ... for systa-web` notice under its header (GPL-3.0 section 5a): add or update it with the change, and keep the list of modified files in `../../../../../../README.md` (the repo README, "Based on SystaPi commit" table) current. Currently modified: `DeviceTouchSearch`, `FakeSTouch`, `FakeSTouchDisplay`, `STouchProtocol`, and the test `tests/FakeSTouchTest`.
- New files here get `// SPDX-License-Identifier: GPL-3.0-or-later` (as `ScreenTexts` and `STouchCanvas` have).
- Never call or add anything that prints the UDP password or `DeviceTouchDeviceInfo.password`.
- Every `touch()` reaches the real heating. Do not tap without asking; read-only work (connect, screen, object tree, disconnect) is fine, and the official app is locked out while connected.
- Never commit captured controller resources (fonts, symbols, `tour-record*/`): they are Paradigma's bitmaps.
- The REST classes of SystaPi are deliberately absent; do not add an endpoint that sends touches around the edit lock.

### Testing Requirements
- Upstream-derived tests live in `../../../../test/java/de/freaklamarsch/systarest/` (see its `AGENTS.md`). Run `./gradlew test` from `web/`.
- Tests use recorded dumps or a fake controller on localhost; none reach the real controller.

### Common Patterns
- Callers in `io.github.comdotlinux.stouch` read the screen through `ScreenTexts.positioned` and `ScreenTexts.buttons`, never through the package-private tree.
- `FakeSTouchDisplay` is synchronized on itself; take its lock when reading several parts at once, as `ScreenTexts` does.

## Dependencies
### Internal
- Used by `io.github.comdotlinux.stouch` (`ControllerSession`, `LiveValues` for discovery, `MenuTour` via `ScreenTexts.Area`).

### External
- `jakarta.json-api` (FakeSTouchDisplay), JDK `java.net` UDP and `java.awt` image classes.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
