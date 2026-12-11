<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# maintenance

## Purpose
Upstream's developer scripts for its own repository: update the jars in `SystaRESTServer/lib`, list the newest versions, and a git pre-commit hook. They assume upstream's layout (`SystaRESTServer/`, a repo named `SystaPi`). That layout does not exist here, so they do not apply to this project.

## Key Files
| File | Description |
|------|-------------|
| `check_versions.sh` | Checks for newer jar versions; exits unless run from the root of a repo named `SystaPi`. Runs `git checkout main` and `git pull`. |
| `update_jars.sh` | Replaces jars in `SystaRESTServer/lib` with the versions and URLs listed inside (also removes old jars). |
| `pre-commit` | Hook: writes the commit date into `FakeSystaWeb.java`, stages it, and rebuilds `../homeassistant/homeassistant.tar.gz` when files there changed. |
| `install-pre-commit-hook.sh` | Copies `scripts/pre-commit` into `.git/hooks/` (path from upstream's old layout; the hook sits in this directory here). |

## For AI Agents
### Working In This Directory
- Upstream material. Keep changes small or none.
- The scripts here are for upstream's repository and are not part of this project's deploy. Do not run any of them: they change git state, rewrite source files or delete jars. Never install the hook into this repo's `.git/hooks`.
- One of upstream's REST endpoints, `/stouchrest/findsystacomfort`, prints the S-Touch UDP password. Never call it and never copy it.
- This project's jars come from the Gradle version catalog (`../../web/gradle/libs.versions.toml`), not from these scripts.

### Testing Requirements
No tests. Do not run the scripts to check them.

### Common Patterns
Plain bash with copyright header; hard-coded upstream paths.

## Dependencies
### Internal
`../homeassistant/` (archived by `pre-commit`).

### External
git, curl (downloads in `update_jars.sh`), upstream's `SystaRESTServer/` tree (absent here).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
