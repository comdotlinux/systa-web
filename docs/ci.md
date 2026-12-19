# CI and repo settings (2026-12-10)

Moved here from the root `AGENTS.md` on 2026-12-11, restructured on 2026-12-11, facts unchanged. Paths are from the repository root.

## Rules

Each rule is also in its section below.

- CI must never create the package `ghcr.io/comdotlinux/systa-web`. See [Why CI never creates the package](#why-ci-never-creates-the-package).
- When `main` has moved on, approve the newest run instead, so `:main` never moves back. See [Publishing the image](#publishing-the-image).
- Never `pull_request_target`. See [Repo settings](#repo-settings-not-in-the-repo).
- Never a self-hosted runner (the Pi is not one). See [Repo settings](#repo-settings-not-in-the-repo).
- The environment `pi` must exist before a job names it. See [Repo settings](#repo-settings-not-in-the-repo).
- The approval is the owner's click. An agent never approves, rejects or bypasses a pending deployment (no `pending_deployments` call).
- An agent never pushes to the package itself.

## When CI runs

`.github/workflows/ci.yml` runs:

- on every pull request,
- on every push to `main`,
- on a manual `workflow_dispatch` of `main`, which also publishes like a push (only in this repository, never from a fork),
- on Mondays 05:23 UTC.

## The jobs

| Job | What it does | Token can write? |
|---|---|---|
| `web` | Gradle build with tests | No |
| the three Worker test suites | Tests of the Workers | No |
| the bats tests | bats tests; also runs the publish script's tests | No |
| `image` | Builds the Pi's arm64 image, then Trivy scans it | No |
| `changed` | After a push to `main`: compares `:main` with this commit's image tag | No |
| `publish` | After the owner's approval: pushes the image | Yes, packages only |

- No job has a stored secret.
- Only `publish` has a token that can write, plus the Dependabot auto-merge job below (contents and pull requests only, on this repository's Dependabot PRs).

## The image build and scan

- `image` builds the Pi's arm64 image from `web/Dockerfile.pi` on `ubuntu-24.04-arm`.
- The jar's layers come from the `web` job as one tar, because an artifact drops the empty `snapshot-dependencies/`.
- Trivy then scans the image: the base image's OS packages and every jar.
- A HIGH or CRITICAL vulnerability that has a fix fails the job, and so blocks the merge.
- The usual fix is the Dependabot pull request for the base image or the version.

### `.trivyignore`

- When the base image has no build with the fix yet, the finding goes into `.trivyignore`.
- Each entry has its reason and an end date (`exp:`).
- After the end date, the scan reports the finding again.
- First entry 2026-12-10: glibc CVE-2026-136270 until 2026-12-24, removed on 2026-12-19 when the Pi image moved to UBI 10 minimal (the Ubuntu base's `/usr/bin/pebble` had 6 HIGH Go CVEs and the Ubuntu base is no longer used).

## Dependabot

`.github/dependabot.yml` opens weekly update pull requests for:

- Actions,
- the Gradle catalog and wrapper,
- the Workers' npm packages,
- the Docker base images (not Java's major version).

Auto-merge: `.github/workflows/dependabot-auto-merge.yml` runs `gh pr merge --auto --merge` on each Dependabot PR, so GitHub merges it once the required checks are green (the repo setting **Allow auto-merge** must be on). It checks out nothing, uses no third-party action and has no stored secret. Only `dependabot[bot]` PRs in `comdotlinux/systa-web` match; fork PRs get a read-only token and fail the actor check. Job-level `contents: write` and `pull-requests: write` stay inside that job.

## Publishing the image

Since 2026-12-10. Since 2026-12-11 the Pi installs each new `:main` within about 5 min, see `docs/status.md`.

### From the push to `:main`

1. A push to `main` happens, or the owner dispatches `ci.yml` on `main` (`gh workflow run ci.yml --ref main`).
2. Job `changed` compares `:main` in the registry with this commit's image tag, `tree-<git's hash of web/>`.
3. When `:main` already is that image (a merge that left `web/` alone), nothing is published and nobody is asked.
4. Otherwise job `publish` waits, once every other job is green, for the owner's approval.
   - Its environment `pi` has the owner as required reviewer and accepts only `main`.
   - The owner approves on the run page: run page → Review deployments → Approve and deploy.
5. `publish` checks the layers artifact against the SHA-256 the `web` job reported as its output.
   - Reason: any job of a run can replace an artifact (also the scanner's action), but not another job's output.
6. `publish` builds the image again, by the same command, from the same layers and Dockerfile as the scanned one.
7. `.github/scripts/publish-image.sh` pushes the image to the private package `ghcr.io/comdotlinux/systa-web` as `tree-<hash>`.
8. It moves `:main` last.

### The commit in the image

Since 2026-12-20.

- Both builds (`image` and `publish`) pass `--build-arg GIT_COMMIT="$GITHUB_SHA"`; the two commands stay identical.
- `web/Dockerfile.pi` sets the labels `org.opencontainers.image.revision` (the commit) and `org.opencontainers.image.source`.
- Reason: before, the revision label was inherited from the base image, Red Hat's UBI commit, not ours.
- The image also has `ENV GIT_COMMIT`. The app sends it to Grafana as the OTLP resource attribute `service.version` (`docs/readings.md`).
- The publish is skipped when `web/` is unchanged (tag `tree-<hash>`). Then `:main` stays the older image, and its commit names the run that last published it, not the newest commit on `main`.
- `scripts/pi-deploy-image.sh` passes `git rev-parse HEAD`, with `-dirty` when tracked files have uncommitted changes.
- Without the build arg the value is `unknown`.

About `publish`:

- It is the only job whose token can write (packages only).
- It runs no third-party action.

### When the script stops before any push

- When `main` has moved on. Approve the newest run instead, so `:main` never moves back.
- When the package is public.
- When the package does not exist.

### Why CI never creates the package

- CI must never create the package.
- GitHub's docs disagree on whether a workflow of a public repo creates it public.
- A public package cannot be made private again.
- So the owner creates it once, privately (`OWNER-TODO.md`).

### Approving a later run

- A push's layers artifact is kept 7 days.
- For a later approval, use Re-run all jobs on the run of `main`'s newest commit.
- Re-running an older run cancels the newest one's and then stops itself.

## The script's tests

- Command: `bats .github/scripts/test/` (a fake docker and git).
- They are part of the bats job.

## Repo settings, not in the repo

Set with `gh api` as the owner. Before, after and revert are in `PLANS.local.md`.

- **Pull requests:** only collaborators and Dependabot can open them.
- **`main`:** it changes only through a pull request with every CI job green. The owner can bypass. Required checks go by job name: rename a job there first.
- **Actions:** only GitHub's own plus `gradle/actions/setup-gradle`, `aquasecurity/trivy-action` and `aquasecurity/setup-trivy`, each pinned by full commit SHA (enforced). Another third-party action needs its pattern in the allow-list first, else the run fails at its start.
- **Triggers and runners:** never `pull_request_target` and never a self-hosted runner (the Pi is not one). Reason: either lets a pull request run code with secrets or on the Pi. A job with write permission runs only on a push to `main` (or a manual dispatch of `main` for `publish`, guarded by `github.repository` and the `pi` environment), except the job in `dependabot-auto-merge.yml` (no checkout, no third-party action, job-level write permissions, restricted to `dependabot[bot]` PRs in this repository; see [Dependabot](#dependabot)).
- **Auto-merge:** Allow auto-merge is on, required by `dependabot-auto-merge.yml`.
- **Environment `pi`:** required reviewer: the owner; deployments only from `main`. It must exist before a job names it. Reason: GitHub creates a missing environment without any rule, and the job then runs without approval. To take the gate away, remove the job first.
- **Approval:** the approval is the owner's click. An agent never approves, rejects or bypasses a pending deployment (no `pending_deployments` call), and never pushes to the package itself.
- **Security features on:** Dependabot alerts and security updates, secret scanning with push protection, private vulnerability reporting.
