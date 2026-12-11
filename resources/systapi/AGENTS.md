<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# systapi

## Purpose
Upstream's SystaPi logo, icon, social preview and banner images with their GIMP sources. Only `banner.png` is used: upstream's README and docs show it at the top. Nothing in this project's code uses any of them.

## Key Files
| File | Description |
|------|-------------|
| `banner.png`, `banner.xcf` | Banner (1721x320) shown on top of `../../SYSTAPI.md`, `../CONTRIBUTING.md`, `../DEVELOPMENT.md` and `../protocols.md`; `.xcf` is the GIMP source. |
| `SystaPi.png`, `SystaPi.xcf` | Logo (1067x1299) and its GIMP source. |
| `SystaPi_small.png`, `SystaPi_icon.png` | Smaller logo (526x640) and icon (568x725); no `.xcf` of their own. |
| `GitHub_SystaPi.png`, `GitHub_Systapi.xcf` | 1280x640 social preview image and its GIMP source (note the different case of the stem). |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none; binary files, never dump them.
- This is upstream's branding. Do not reuse it for systa-web's own pages (the web app has its own look).
- Upstream's `/SystaREST/findsystacomfort` returns the S-Touch UDP password: never call or copy it.

### Testing Requirements
None.

### Common Patterns
GIMP `.xcf` sources sit beside the exported PNGs.

## Dependencies
### Internal
`../../SYSTAPI.md`, `../CONTRIBUTING.md`, `../DEVELOPMENT.md` and `../protocols.md` link `banner.png`; no file in this repo links the other images (checked by a text search).

### External
None.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
