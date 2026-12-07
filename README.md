# systa-web

A shared web page for a Paradigma SystaComfort II heating controller. It replaces the S-Touch app:

- Everyone with access sees the heating values as a dashboard (German by default, English available, light and dark mode).
- One person at a time takes control and operates the controller's own screen; their taps are the only ones that reach it.
- The server connects to the controller only while someone has control or a value reading is due, so the official app works the rest of the time.

The app lives in `web/` (Vaadin 25.3, Spring Boot 4.1, Java 25, Gradle). See `CLAUDE.md` for the design, how to build and run it, and its rules.

## Credits and license

This project builds on [SystaPi](https://github.com/beep-projects/SystaPi) by beep-projects, which reverse-engineered the S-Touch protocol. Its S-Touch core (`FakeSTouch`, `FakeSTouchDisplay`, `STouchProtocol`, `DeviceTouchSearch`, `RTree`, `RTreeNode`, `ColorNamer`) and their tests are included in `web/src/main/java/de/freaklamarsch/systarest/` and `web/src/test/java/de/freaklamarsch/systarest/tests/` with small changes; SystaPi's REST server is not. Its README is kept as `SYSTAPI.md`; `docs/`, `helpers/` and `resources/` are SystaPi's material as well.

Based on SystaPi commit `827b95b` (2026-04-03). Modified upstream files: `DeviceTouchSearch.java`, `FakeSTouch.java`, `FakeSTouchDisplay.java`, `STouchProtocol.java`, `FakeSTouchTest.java`; `STouchCanvas.java`, `ScreenTexts.java` and `FakeSTouchPressTest.java` are new. Each modified file carries a dated notice.

Licensed under the GNU General Public License v3.0 or later, as SystaPi is: see `LICENSE`. The web UI uses only Vaadin's free components (`vaadin-core`, Apache-2.0).
