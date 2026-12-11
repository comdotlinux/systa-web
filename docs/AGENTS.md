<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# docs

## Purpose
Two things share this directory. The Markdown files are this project's design and operations notes. Everything else is upstream SystaPi's generated javadoc, published with its GitHub Pages config.

## Key Files
| File | Description |
|------|-------------|
| `readings.md` | The menu readings: schedule, countdown, short (16 taps) and whole (40 taps) runs, retries, the values file, gauges, `readings.jsonl`, the weather. Moved from the root `AGENTS.md` on 2026-12-11 |
| `raspberry-pi.md` | The Pi `rpi3h` (network, container, systemd fallback, deploy) and the old `rpi0h`. Moved from the root `AGENTS.md` on 2026-12-11 |
| `ci.md` | The CI jobs, the image publishing with the owner's approval, and the repo settings that are not in the repo. Moved from the root `AGENTS.md` on 2026-12-11 |
| `status.md` | The dated status log: what was built, decided and verified, and what is open. New entries go at its end |
| `auth-cloudflare.md` | Auth design in use: Cloudflare Access in front, `CloudflareAccessFilter` decides the caller per request, `/elevate` stores an admin elevation for 15 min, home LAN without a token is view only, `EditLock` and `readNow()` enforce ADMIN, public PWA files, config properties, tests, residual risks. Its status line ("not deployed", 117 tests) and the bind address `192.168.0.108` date from `rpi0h`; `raspberry-pi.md` has the current state |
| `auth-pangolin.md` | Superseded Pangolin design (2026-12-06, never implemented). Only its `EditLock.callerIsAdmin()` check and the admin-only `readNow()` match the code; its UI and Spring config sketches do not |
| `pi-wifi-tuning.md` | WiFi power save turned off on `rpi0h`'s controller link `wlan1` (2026-12-07/08), readings before, each change with its revert. Historic: the Pi now reaches the controller by cable |
| `_config.yml` | Jekyll theme (`jekyll-theme-tactile`) for the upstream GitHub Pages |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `de/` | Upstream javadoc for `de.freaklamarsch.systarest` and its `tests` package (generated, javadoc 15, 2025-07-30). It also covers upstream classes left out of this repo (`SystaRESTServer`, `SystaRESTAPI`, `FakeSystaWeb`, `DataLogger`, ...) and lacks this repo's `ScreenTexts` and `STouchCanvas` |
| `index-files/`, `script-dir/`, `resources/` | Upstream javadoc: index pages, JavaScript libraries, images |

Top-level `*.html`, `*.js`, `*.css` and `element-list` are generated javadoc too (`index.html`, `allclasses-index.html`, `overview-tree.html`, `*-search-index.js`, `stylesheet.css`, ...). Do not list or edit them by file.

## For AI Agents
### Working In This Directory
- Edit only the Markdown notes. Never edit the generated javadoc by hand: regenerate it with javadoc if it must change, and keep the diff separate.
- `.gitattributes` marks `docs/**` as documentation and `*.html` as generated.
- Date new notes and say whether the described change is deployed.
- Do not write WiFi names, people's names, emails, tokens or passwords into these notes; the real SSIDs stay out of the public repo.

### Testing Requirements
- No tests. Check that paths and class names a note mentions still exist (`web/src/main/java/io/github/comdotlinux/`). The tests `auth-cloudflare.md` lists live in `web/src/test/java/`.

### Common Patterns
- A superseded note keeps its file and starts with a "Superseded by ..." line.

## Dependencies
### Internal
- `web/` (`CloudflareAccessFilter`, `EditLock`, `ControllerSession.readNow`, `ScreenView`), `cloudflare/names.md` (names Worker), the root `AGENTS.md` (the summary these notes expand).

### External
- Jekyll / GitHub Pages theme `jekyll-theme-tactile`; javadoc 15.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
