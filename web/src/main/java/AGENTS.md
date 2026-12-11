<!-- Parent: ../../../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# java

## Purpose
Source root of the app. It holds two package trees: SystaPi's S-Touch core (upstream code, small changes) and the app's own code.

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `de/freaklamarsch/systarest/` | Upstream SystaPi S-Touch core plus `ScreenTexts` (see `de/freaklamarsch/systarest/AGENTS.md`) |
| `io/github/comdotlinux/` | The app: Spring Boot entry, security, Cloudflare Access, names, sign-in page, `stouch/` controller logic and UI (see `io/github/comdotlinux/AGENTS.md`) |

## For AI Agents
### Working In This Directory
- Do not `cd` here; use absolute paths.
- Upstream files in `de/freaklamarsch/systarest/` carry GPL-3.0 notices: read that directory's file before editing one.

### Testing Requirements
- Tests mirror these packages in `../../test/java/` (see `../../test/java/AGENTS.md`).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
