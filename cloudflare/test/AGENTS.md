<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# test

## Purpose
bats tests for `../manage-access.sh` against a fake `mise`/`cf`. Nothing here reaches Cloudflare: the fake `mise` is first on `PATH`, logs every `cf` call and answers from fixtures; an unknown call exits 99.

## Key Files
| File | Description |
|------|-------------|
| `manage-access.bats` | The tests: usage and unknown command, `list` (KV name before provider name, names in no group, cf notices skipped, "x ago" times, more than one page of users), `ap` / `awaiting-approvals` (only denied logins to the heating app of people in no group, days argument), `view`, `admin`, `name`, `unname`, `unadmin`, `remove` (refusing to empty a group), email and name validation (no leading `-`, 40 code points, control and bidi characters), and a check that the fake refuses unknown calls |
| `helpers.bash` | `setup_sandbox` (copies fixtures to a temp dir, puts `bin/` first on `PATH` and checks it, unsets `CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_API_KEY`, `CLOUDFLARE_EMAIL`, sets `FX`, `CALLS`, `TZ=UTC`, `FAKE_NOW` (2026-12-08 10:00 UTC), `SYSTA_NAMES_NAMESPACE=testns`), `run_script`, assertions `has`, `hasnt`, `called`, `no_calls`, `update_emails` |

## Subdirectories
| Directory | Purpose |
|-----------|---------|
| `bin/` | Fakes put first on `PATH`: `mise` (stands in for `mise x npm:cf@1.0.0-rc.7 -- cf ...`, logs calls to `$CALLS`) and `date` (`date +%s` answers `FAKE_NOW`, so "(x days ago)" is stable) |
| `fixtures/` | JSON answers the fake `cf` returns: `group-<id>.json` (the two Access groups), `users-1.json` (page 1 of Access users; a missing page answers `[]`), `logs.json` (access-request log, also with allowed logins and another app), `kv-keys.json`, `kv-values.json`. People use `example.com` addresses; tests overwrite fixture copies in `$FX` for special cases |

## For AI Agents
### Working In This Directory
- Never point a test at the real `cf` or real account, and never remove the "fake mise is first on PATH" guard in `setup_sandbox`. Do not run `../manage-access.sh` directly.
- Fixtures hold fictional data only: no real emails, names or ids beyond the two group ids the script itself contains (they must match `VIEWERS` / `ADMINS` in `helpers.bash` and the script).
- When `manage-access.sh` makes a new `cf` call, add a matching `case` in `bin/mise` (and a fixture if it returns data), else the test fails with 99 by design.

### Testing Requirements
From the repo root: `bats cloudflare/test/`. Needs `bats`, `jq` and `column` (`bsdextrautils` on Ubuntu). Part of the bats CI job.

### Common Patterns
- A regression test carries a comment saying what once broke.
- Assert on the logged `cf` calls (`called`, `update_emails`) as well as on output.

## Dependencies
### Internal
- `../manage-access.sh`, `../names.md`.

### External
- bats, jq, bash.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
