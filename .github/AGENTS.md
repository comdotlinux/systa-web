<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# .github

## Purpose
GitHub configuration: the CI workflow (build, test, scan, and publish of the Pi's arm64 image), Dependabot auto-merge, Dependabot, and the scripts CI calls. No job has a stored secret; only `publish` (packages) and the Dependabot auto-merge job (contents and pull requests, only on the repository's own `dependabot[bot]` pull requests) have a token that can write.

## Key Files
| File | Description |
|------|-------------|
| `dependabot.yml` | Weekly update PRs: Actions (one grouped PR; SHA and `# vX.Y.Z` comment move together), the Gradle catalog and wrapper in `/web`, the three Workers' npm packages (one grouped PR), the base images of `web/Dockerfile.pi` and `web/Dockerfile` (major updates of `eclipse-temurin` ignored) |
| `workflows/dependabot-auto-merge.yml` | Arms GitHub auto-merge on the repository's Dependabot PRs (`gh pr merge --auto --merge`), so they merge once the required checks pass. Needs the repo setting Allow auto-merge. No checkout, no third-party action; job-level write permissions, restricted to `dependabot[bot]` on this repository |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `workflows/` | `ci.yml`: runs on PRs, pushes to `main`, Mondays 05:23 UTC and `workflow_dispatch`; a newer run of the same event and ref cancels the older one. `dependabot-auto-merge.yml`: runs on PRs, does nothing unless the author is `dependabot[bot]` on this repository |
| `scripts/` | Scripts that CI runs |
| `scripts/test/` | bats tests for `publish-image.sh` (`publish-image.bats`) |
| `scripts/test/bin/` | Fake `docker` (logs every call to `$CALLS`) and `git` (answers only `ls-remote <url> refs/heads/main` with `$FAKE_HEAD`), put first on PATH; any unmocked call exits 99 |

Jobs in `ci.yml`:
- `web`: `./gradlew build` (Java 25, Temurin), tars the jar's layers deterministically (sorted, fixed mtime and owner), outputs their SHA-256, uploads artifact `web-layers` (7 days on a push, else 1) and the HTML test report.
- `image` (on `ubuntu-24.04-arm`): builds `systa-web:ci` from `web/Dockerfile.pi` with `--build-arg GIT_COMMIT="$GITHUB_SHA"` (as `publish` does), Trivy scans it; HIGH or CRITICAL with a fix fails.
- `changed` (push to `main` only, `packages: read`): tag `tree-<git rev-parse --short=12 HEAD:web>`; `new=false` only when `:main` already has that digest.
- `publish` (push to `main`, `new` true, needs every other job): environment `pi`, `packages: write`, checks the artifact's SHA-256, rebuilds, runs `publish-image.sh`.
- `apple-bridge`, `names-worker`, `waiting-page`: `node --test` with Node 24, no npm install.
- `manage-access`: `bats cloudflare/test/ .github/scripts/test/ deploy/pi/test/`.

Files in `scripts/`:

| File | Description |
|------|-------------|
| `scripts/publish-image.sh` | Pushes `systa-web:ci` as `$TAG`, then `:main` last. Stops before any push unless `main` is still `$GITHUB_SHA` (`git ls-remote`), the package is not public (an anonymous `manifest inspect` of `:main` or `:bootstrap` fails), and after the login the package shows `:main` or the owner's `:bootstrap` |
| `scripts/test-summary.py` | Turns JUnit XML into a Markdown report for `$GITHUB_STEP_SUMMARY` (`test-summary.py "<title>" <xml>...`); used by `web`, the Worker jobs and the bats job |

## For AI Agents
### Working In This Directory
- Every third-party action is pinned by full commit SHA with a `# vX.Y.Z` comment. The repo allow-list accepts only GitHub's own actions plus `gradle/actions/setup-gradle`, `aquasecurity/trivy-action` and `aquasecurity/setup-trivy`. Another third-party action needs its pattern added to the allow-list first, else the run fails at its start.
- Never use `pull_request_target` and never a self-hosted runner (the Pi is not one). A job with write permission runs only on a push to `main`, except the job in `dependabot-auto-merge.yml`: no checkout, no third-party action, job-level write permissions, and runs only for `dependabot[bot]` PRs on this repository.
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
- Fakes exit 99 on a call they do not know; the fake docker logs every call to `$CALLS` as `login ...` or `anonymous ...`.
- Every job checks out with `persist-credentials: false` and has a `timeout-minutes`.

## Dependencies
### Internal
- `web/Dockerfile.pi` and `web/` (build), `cloudflare/apple-bridge`, `cloudflare/names-worker`, `cloudflare/waiting-page`, `cloudflare/test/`, `deploy/pi/test/` (tested here), `/.trivyignore`.

### External
- GitHub Actions (`actions/checkout`, `setup-java`, `setup-node`, `upload-artifact`, `download-artifact`, `gradle/actions/setup-gradle`, `aquasecurity/trivy-action`), GHCR, Dependabot, `bats`, Docker buildx, Python 3.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
