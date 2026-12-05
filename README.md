# systa-web

A shared web page for a Paradigma SystaComfort II heating controller. It replaces the S-Touch app:

- Everyone with access sees the heating values as a dashboard (German by default, English available, light and dark mode).
- One person at a time takes control and operates the controller's own screen; their taps are the only ones that reach it.
- The server connects to the controller only while someone has control or a value reading is due, so the official app works the rest of the time.

The app lives in `web/` (Vaadin 25.3, Spring Boot 4.1, Java 25, Gradle). See `CLAUDE.md` for the design, how to build and run it, and its rules.

## Credits and license

This project builds on [SystaPi](https://github.com/beep-projects/SystaPi) by beep-projects, which reverse-engineered the S-Touch protocol. Its server code is included in `SystaRESTServer/` (with small changes) and its README is kept as `SYSTAPI.md`; `docs/`, `helpers/` and `resources/` are SystaPi's material as well.

Licensed under the GNU General Public License v3.0, as SystaPi is: see `LICENSE`.
