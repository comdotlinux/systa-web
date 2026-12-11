<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# docs

## Purpose
Two things share this directory. The Markdown files are this project's design and operations notes. Everything else is upstream SystaPi's generated javadoc, published with its GitHub Pages config.

## Key Files
| File | Description |
|------|-------------|
| `auth-cloudflare.md` | Auth design in use: Cloudflare Access in front, `CloudflareAccessFilter` verifies the JWT, admins elevate for 15 min, home LAN without a token is view only |
| `auth-pangolin.md` | Superseded Pangolin design (2026-12-06); its sections on enforcement in `EditLock` and admin-only Read now still describe the code |
| `pi-wifi-tuning.md` | Notes on the Pi's controller WiFi link tuning (written for `rpi0h`; the Pi now reaches the controller by cable) |
| `_config.yml` | Jekyll theme (`jekyll-theme-tactile`) for the upstream GitHub Pages |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `de/` | Upstream javadoc: package and class pages for `de.freaklamarsch.systarest` (generated, javadoc 15, 2025-07-30) |
| `index-files/`, `script-dir/`, `resources/` | Upstream javadoc: index pages, JavaScript libraries, images |

Top-level `*.html`, `*.js`, `*.css` and `element-list` are generated javadoc too (`index.html`, `allclasses-index.html`, `overview-tree.html`, `*-search-index.js`, `stylesheet.css`, ...). Do not list or edit them by file.

## For AI Agents
### Working In This Directory
- Edit only the Markdown notes. Never edit the generated javadoc by hand: regenerate it with javadoc if it must change, and keep the diff separate.
- `.gitattributes` marks `docs/**` as documentation and `*.html` as generated.
- Date new notes and say whether the described change is deployed.
- Do not write WiFi names, people's names, emails, tokens or passwords into these notes; the real SSIDs stay out of the public repo.

### Testing Requirements
- No tests. Check that paths and class names a note mentions still exist (`web/src/main/java/io/github/comdotlinux/`).

### Common Patterns
- A superseded note keeps its file and starts with a "Superseded by ..." line.

## Dependencies
### Internal
- `web/` (`CloudflareAccessFilter`, `EditLock`), `cloudflare/` (login page, Workers), the root `AGENTS.md` (the summary these notes expand).

### External
- Jekyll / GitHub Pages theme `jekyll-theme-tactile`; javadoc 15.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
