<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# java

## Purpose
Source root of the app. It holds two package trees: SystaPi's S-Touch core (upstream code, small changes) and the app's own code.

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `de/freaklamarsch/systarest/` | Upstream SystaPi S-Touch core plus this project's own `STouchCanvas` and `ScreenTexts` (see `de/freaklamarsch/systarest/AGENTS.md`) |
| `io/github/comdotlinux/` | The app: Spring Boot entry, security, Cloudflare Access, names, sign-in page, `stouch/` controller logic and UI (see `io/github/comdotlinux/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Do not `cd` here; use absolute paths.
- Changed upstream files in `de/freaklamarsch/systarest/` carry dated GPL-3.0 notices: read that directory's guide before editing one.
- SystaPi's REST server classes are not in this repo; only the S-Touch core is compiled.

### Testing Requirements
- Tests mirror these packages in `../../test/java/` (see `../../test/java/AGENTS.md`).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
