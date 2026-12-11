<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# login-page

## Purpose
Records and saved state for the heating page's own sign-in, not code that runs from here. Two approaches live side by side. The one in use: people without a `CF_Authorization` cookie are redirected (Cloudflare redirect rules, which run before Access) to `/anmelden`, served by the app on the Pi (`SignInPage`, `anmelden.html` in `web/`); its buttons go to per-method Access apps with instant auth (`/signin/*` for viewers, `/elevate/*` for admins). The other, unused: `login.html`, a Cloudflare Access custom login page (HTML + Liquid, no JavaScript), which needs a Zero Trust plan the account does not have (the API answered 403 on 2026-12-07).

## Key Files
| File | Description |
|------|-------------|
| `redirect-rule.md` | The record of the redirect approach (2026-12-07): state before, steps 1-9 (bypass destinations `/anmelden` and `/login`, three viewer sign-in apps, redirect rules, tunnel path regex, three admin apps at `/elevate/*` with the deny URL `/?admin=denied`), known limits, and the ordered revert commands. Its revert step 5 still names the old branch `login-redirect-test` |
| `redirect-rules.json` | The three redirect rules as set (after-sign-in `/signin/*` to `/`, signed-in `/anmelden` and `/login` to `/`, catch-all to `/anmelden`) |
| `pwa-app-before.json` | The public-files (bypass) Access app before `/anmelden` and `/login` were added (only the manifest and `/icons/*`); revert step 3 reapplies it |
| `tunnel-config-before.json` | Tunnel config before step 6 (public path regex only manifest and icons, two audience tags); revert step 4 reapplies it |
| `tunnel-config-now.json` | Tunnel config version 6 after step 9 (public path regex incl. `anmelden` and `login`, five audience tags on the main rule). A snapshot: its `service` address is the app's address on the Pi of that time, while `docs/raspberry-pi.md` says cloudflared now reaches the app on loopback, so do not reapply it unchecked |
| `login.html` | Custom Access login page for the unused plan-gated approach: HTML, CSS and Liquid, Access's `<cf-access-authbox>`, icons from the public `/icons/`; carries an SPDX header |
| `README.md` | How `login.html` would be installed with `cf zero-trust access custom-pages ...`, the plan limit (Pay-as-you-go or Enterprise), and the renamed `Apple` / `Google` login methods |

## For AI Agents
### Working In This Directory
- Do not run any `cf rulesets`, `cf tunnels`, `cf zero-trust access ...` command from `redirect-rule.md` or the JSON files; do not edit the Cloudflare dashboard. The owner applies and reverts. An agent edits the notes and JSON only to record what the owner did.
- The JSON files are snapshots used by the revert commands: do not "tidy" `pwa-app-before.json` or `tunnel-config-before.json`, they must stay what the state was.
- A new public path (for example another page served without a token) needs two things: a destination on the Access bypass app AND the tunnel's public ingress path regex (the tunnel checks Access itself). Add the path to the catch-all redirect rule's exclusions too. Record it as a numbered step with its revert.
- Admin AUDs elevate only on `/elevate/{apple,google,email}` (`systa.access.admin-aud` in the app); adding an admin method means a new Access app, its AUD in the tunnel's `audTag` list and in the app config.
- Keep ids out of new prose unless the revert needs them; no WiFi names, people's names, emails or secrets.

### Testing Requirements
No automated tests. After a change the owner checks with `curl -sI https://<host>/` (a 302 to `/anmelden` without a cookie) and in a private browser window, phone included. Rules take about 20 s to apply.

### Common Patterns
- Every change is dated, numbered, and paired with a revert in the order the revert must run.
- Known limits are listed (a stale cookie still reaches Cloudflare's login; the home LAN does not go through Cloudflare).

## Dependencies
### Internal
- `web/` (`SignInPage`, `anmelden.html`, `CloudflareAccessFilter`), `../../docs/auth-cloudflare.md`.

### External
- Cloudflare redirect rules, Access apps, Tunnel; `cf` CLI.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
