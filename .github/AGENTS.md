<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# .github

## Purpose
GitHub configuration: the CI workflow (build, test, scan, and publish of the Pi's arm64 image), Dependabot, and the scripts CI calls. No job has a stored secret; only `publish` has a token that can write (packages only).

## Key Files
| File | Description |
|------|-------------|
| `dependabot.yml` | Weekly update PRs: Actions, the Gradle catalog and wrapper in `/web`, the two Workers' npm packages (one grouped PR), Docker base images in `/web` (Java's major version ignored) |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `workflows/` | `ci.yml`: the only workflow. Jobs: `web` (Gradle build + tests, tars the jar's layers, outputs their SHA-256), `image` (arm64 build from `web/Dockerfile.pi`, Trivy scan, HIGH/CRITICAL with a fix fails), `changed` (is `:main` already this commit's `tree-<hash of web/>` image), `publish` (environment `pi`, owner approval, pushes to private `ghcr.io/comdotlinux/systa-web`), `apple-bridge` and `names-worker` (Node tests), `manage-access` (bats tests for `cloudflare/test/`, `.github/scripts/test/`, `deploy/pi/test/`). Runs on PRs, pushes to `main`, Mondays 05:23 UTC and `workflow_dispatch` |
| `scripts/` | Scripts that CI runs |
| `scripts/test/` | bats tests for `publish-image.sh` (`publish-image.bats`) |
| `scripts/test/bin/` | Fake `docker` and `git` put first on PATH by the tests; any unmocked call exits 99 |

Files in `scripts/`:

| File | Description |
|------|-------------|
| `scripts/publish-image.sh` | Pushes `systa-web:ci` as `$TAG`, then `:main` last. Stops before any push unless `main` is still this commit, the package is not public, and the package exists |
| `scripts/test-summary.py` | Turns JUnit XML into a Markdown report for `$GITHUB_STEP_SUMMARY` (`test-summary.py "<title>" <xml>...`) |

## For AI Agents
### Working In This Directory
- Every third-party action is pinned by full commit SHA with a `# vX.Y.Z` comment. The repo allow-list accepts only GitHub's own actions plus `gradle/actions/setup-gradle`, `aquasecurity/trivy-action` and `aquasecurity/setup-trivy`. Another third-party action needs its pattern added to the allow-list first, else the run fails at its start.
- Never use `pull_request_target` and never a self-hosted runner (the Pi is not one). A job with write permission runs only on a push to `main`.
- Required checks go by job name: rename a job in the repo settings first, then here.
- The `pi` environment (owner as required reviewer, `main` only) must exist before a job names it. To remove the gate, remove the job first.
- An agent never approves, rejects or bypasses a pending `publish` deployment (no `pending_deployments` call) and never pushes to the package. CI must never create the package: the owner creates it once, privately (`OWNER-TODO.md`).
- `publish` rebuilds the image with the same command from the same layers as `image`, after checking the layers artifact against the `web` job's SHA-256 output. Keep both build commands identical.
- Accepted vulnerabilities go into `/.trivyignore` with a reason and `exp:` date.
- After a merge, check jobs with `gh run view`, not `gh run watch`: `publish` waits for the owner's click. For a later approval use Re-run all jobs on `main`'s newest commit (a push's layers artifact is kept 7 days).

### Testing Requirements
- `bats .github/scripts/test/` (needs `bats`; the CI job also installs `bsdextrautils`). Tests use fake docker and git; none reaches a registry.
- Change `publish-image.sh` and `publish-image.bats` together.

### Common Patterns
- Scripts: `#!/usr/bin/env bash`, SPDX line, `set -euo pipefail`, `::error::` messages on stop.
- Fakes log every call to `$CALLS` and exit 99 on a call they do not know.

## Dependencies
### Internal
- `web/Dockerfile.pi` and `web/` (build), `cloudflare/apple-bridge`, `cloudflare/names-worker`, `cloudflare/test/`, `deploy/pi/test/` (tested here), `/.trivyignore`.

### External
- GitHub Actions, GHCR, Trivy, Dependabot, `bats`, Docker buildx.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
