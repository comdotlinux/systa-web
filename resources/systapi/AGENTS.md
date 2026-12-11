<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# systapi

## Purpose
Upstream's SystaPi logo, icon and banner images with their GIMP sources. Upstream's README and docs show `banner.png` at the top. Nothing in this project's code uses them.

## Key Files
| File | Description |
|------|-------------|
| `banner.png`, `banner.xcf` | Banner (1721x320) shown on top of upstream's docs; `.xcf` is the GIMP source. |
| `SystaPi.png`, `SystaPi.xcf`, `SystaPi_small.png`, `SystaPi_icon.png` | Logo and icon in several sizes. |
| `GitHub_SystaPi.png`, `GitHub_Systapi.xcf` | 1280x640 social preview image. |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none; binary files, never dump them.
- This is upstream's branding. Do not reuse it for systa-web's own pages (the web app has its own look).
- Scripts in sibling directories are for upstream's Raspberry Pi setup and are not part of this project's deploy. One upstream REST endpoint, `/stouchrest/findsystacomfort`, prints the S-Touch UDP password: never call or copy it.

### Testing Requirements
None.

### Common Patterns
Each exported PNG has a `.xcf` source with the same stem, except `SystaPi_small.png` and `SystaPi_icon.png`, which are exports of `SystaPi.xcf`.

## Dependencies
### Internal
`../CONTRIBUTING.md`, `../DEVELOPMENT.md`, `../protocols.md` and `../../SYSTAPI.md` link the images here (checked with a text search, not every file).

### External
None.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
