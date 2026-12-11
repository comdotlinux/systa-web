<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# maintenance

## Purpose
Upstream's developer scripts for its own repository: update the jars in `SystaRESTServer/lib`, list the jars there, and a git pre-commit hook. They assume upstream's layout (`SystaRESTServer/`, a repo named `SystaPi`). That layout does not exist here, so they do not apply to this project.

## Key Files
| File | Description |
|------|-------------|
| `check_versions.sh` | Despite its name, only lists the jars in `SystaRESTServer/lib` into `current_jars.txt`. Exits unless run from the root of a repo named `SystaPi`; before listing it runs `git checkout main` and `git pull origin main`. |
| `update_jars.sh` | Deletes the old jars in `SystaRESTServer/lib` and downloads the versions hard-coded inside from Maven Central with `curl`, plus JUnit 5 jars. |
| `pre-commit` | Hook: writes the commit date into `SystaRESTServer/src/de/freaklamarsch/systarest/FakeSystaWeb.java`, stages it, and rebuilds `../homeassistant/homeassistant.tar.gz` when staged files there changed. |
| `install-pre-commit-hook.sh` | Copies `scripts/pre-commit` into `.git/hooks/` (path from upstream's old layout; the hook sits in this directory here). `../../resources/DEVELOPMENT.md` tells contributors to run it. |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none.
- The scripts here are for upstream's repository and are not part of this project's deploy. Do not run any of them: they change git state, rewrite source files or delete jars. Never install the hook into this repo's `.git/hooks`, whatever `DEVELOPMENT.md` says.
- Upstream's `/SystaREST/findsystacomfort` returns the S-Touch UDP password. Never call it and never copy it.
- This project's dependencies come from the Gradle version catalog (`../../web/gradle/libs.versions.toml`), not from these scripts.

### Testing Requirements
No tests. Do not run the scripts to check them.

### Common Patterns
Plain shell with hard-coded upstream paths. Only `pre-commit` carries upstream's copyright header.

## Dependencies
### Internal
`../homeassistant/` (archived by `pre-commit`), `../../resources/DEVELOPMENT.md` (refers to `install-pre-commit-hook.sh`).

### External
git, curl (downloads in `update_jars.sh`), tar, upstream's `SystaRESTServer/` tree (absent here).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
