# Own sign-in page instead of the Cloudflare Access login (branch `login-redirect-test`, 2026-12-07)

Goal: people without an Access session land on our own page `/anmelden` (served by the app on the Pi) with three buttons: Apple, Google, email code. Each button is a path protected by its own small Access app with one login method and instant auth, so Cloudflare skips its own login page (email still shows Cloudflare's small email form for the code). Cloudflare Access stays the gate: it talks to Google and Apple, checks the viewer policy and issues the token the app verifies.

Zone `munich-tech.de` = `3ccf8bfeb5dd45f8ee857712d57968f9`. All commands use the `cf` CLI.

## State before (what "revert" restores)

- **Redirect rules:** none. `cf rulesets entrypoint get http_request_dynamic_redirect --zone <zone>` answered `404 [10003] could not find entrypoint ruleset`.
- **Access apps** for `wds3331.munich-tech.de` (unchanged unless listed below):
  - `149db318-23e5-4cb5-9d7e-9a7f101a56d8` "systa-web (heating)", whole host, IdPs email/Apple/Google, policy `systa-web viewers` (`b1e1aeef-…`). **Not changed.**
  - `843a87fb-68e7-4bae-bbf4-286d2e5ac90a` admin login `/elevate`. **Not changed.**
  - `66dc1554-3e4d-4ab7-975c-64fb3bcf9855` "systa-web PWA files (public)", bypass policy `50f732ef-…` (everyone), destinations `wds3331.munich-tech.de/manifest.webmanifest` and `wds3331.munich-tech.de/icons/*`. **Changed, see step 2.**
- IdPs, policies, groups and the tunnel: **not changed.**

## Steps done

1. **Test (done, then replaced in step 4):** a redirect rule for `/redirect-test` only. Result: a Single Redirect rule runs **before** Access (without a cookie, `/redirect-test` got our redirect instead of the Access login).
2. **`/anmelden` public:** added destination `wds3331.munich-tech.de/anmelden` to the bypass app `66dc1554-…` (`cf zero-trust access applications update 66dc1554-… --body @pwa-app-new.json`, the app as before plus that destination). Until the app on the Pi serves the page, `/anmelden` answers 403 from the app.
3. **Three sign-in apps** (`cf zero-trust access applications create --body @signin-<n>.json`), each: type `self_hosted`, one destination, one IdP, `auto_redirect_to_identity: true` (instant auth), policy `systa-web viewers` (`b1e1aeef-8841-4e1d-9bf2-a2bbd0b895a3`, the same reusable policy as the main app), session 24h, HttpOnly, SameSite lax, not in the app launcher:

   | App id | Name | Path | IdP |
   |---|---|---|---|
   | `ad4a37f6-e449-4f41-80b9-0c51ede7d295` | Heizung · Apple | `/signin/apple` | Apple bridge `5bf7d9d4-…` |
   | `b26f6cce-7867-4680-ab93-93b66dc4d0c3` | Heizung · Google | `/signin/google` | Google `b3f7d938-…` |
   | `0115272c-6ae4-4f8c-a1fd-41693db13893` | Heizung · E-Mail | `/signin/email` | one-time PIN `770d408d-…` |

   Checked in a browser (no login): `/signin/google` lands on `accounts.google.com`, `/signin/apple` on `appleid.apple.com`, `/signin/email` on Cloudflare's email form "Log in to Heizung · E-Mail". The name is shown there, hence "Heizung · …".
4. **Redirect rules** (ruleset `8b8f465a60e744c6ad6ba587cfee5276`, version 2, replaces the test rule), both 302 to `https://wds3331.munich-tech.de/`:
   - `/signin/*` **with** a `CF_Authorization` cookie (after the login): the app on the Pi never serves `/signin/*`.
   - `/anmelden` **with** a `CF_Authorization` cookie: signed-in people skip the page.

   Rules take about 20 s to apply.
5. **App deployed to the Pi** from this branch (uncommitted working tree, 217 tests green): `GET /anmelden` (`SignInPage`, `anmelden.html`) without a token. Still 403 through Cloudflare, because the **tunnel** itself checks Access: tunnel `systa-web-pi` (`1b7f27a3-b5df-4322-9d7d-ed8bdb67bbe6`) has a first ingress rule without the Access check only for `^/(manifest\.webmanifest|icons/[A-Za-z0-9-]+\.png)$`; every other path requires an Access token (`originRequest.access.required`, audTags main + admin app).
6. **Tunnel ingress** (config version 4): the public rule's path became `^/(manifest\.webmanifest|icons/[A-Za-z0-9-]+\.png|anmelden)$` (`cf tunnels config update <tunnel> --body @tunnel-new.json`, the whole config with only that path changed; the config before is saved next to this file as `tunnel-config-before.json`). Then `/anmelden` answers 200 publicly; `/`, `/elevate`, `/anmelden/x` stay protected.

7. **`/login` = the same page** (owner's wish after the first Apple login worked): app `SignInPage.ALIAS`; bypass app destination `wds3331.munich-tech.de/login` added; tunnel public path regex `^/(manifest\.webmanifest|icons/[A-Za-z0-9-]+\.png|anmelden|login)$` (config version 5); redirect rule 2 now matches `http.request.uri.path in {"/anmelden" "/login"}` with the cookie (ruleset version 3).

8. **Catch-all rule** (owner: "add the catch-all redirect rule too", after a working Apple login; ruleset version 4, all three rules saved next to this file as `redirect-rules.json`): host `wds3331.munich-tech.de`, no `CF_Authorization` cookie, path not `/anmelden`, `/login`, `/manifest.webmanifest`, not starting with `/signin/`, `/icons/`, `/cdn-cgi/` → 302 to `/anmelden`. Checked: a fresh browser opening `/` lands on `/anmelden`; with a cookie, `/` and `/elevate` go to Access as before.

9. **Admin login without Cloudflare's page** (owner, after "Log in as admin" still showed the Cloudflare picker: the admin app `843a87fb-…` has three IdPs and no instant auth, and the owner is already signed in, so the redirect trick can't apply). Three Access apps, admin policy `systa-web admins` (`81690cfb-62bb-4d92-aba8-99b5eb4b5eb6`), one IdP each, instant auth, session 15m like the admin app:

   | App id | Name | Path | AUD |
   |---|---|---|---|
   | `49299e21-e26e-48c1-b95e-3ad3c77b9f04` | Heizung Admin · Apple | `/elevate/apple` | `6b75f94cf2f83c1f13f34b96ddf4537dc410599b9dc5bb0bbaca999a881ec1a7` |
   | `ad7a490a-363d-43d9-a5ca-f0faf8b270cd` | Heizung Admin · Google | `/elevate/google` | `8dce679fd0f1d7e75327c7760fcc66e6f2e7492dd6fe759318a3a8de3ca0182e` |
   | `2277779c-7168-4f84-a962-afbc84d0f60a` | Heizung Admin · E-Mail | `/elevate/email` | `150bbe787ab599499bfd58ef23019f15217d17e90acdb3089bdd95751e21bdb9` |

   Tunnel (config version 6, saved as `tunnel-config-now.json`): the three AUDs added to the Access check of the main ingress rule (`audTag`, now 5). The app accepts them as admin tokens only on `/elevate/{apple,google,email}` (`systa.access.admin-aud`, a list), and "Log in as admin" opens our page at `/admin` (the same page, its buttons go to `/elevate/*`). `/admin` needs no Cloudflare change: the main app covers it, so the viewer's own token reaches the app. The three apps then got the old admin app's deny URL `https://wds3331.munich-tech.de/?admin=denied` and deny message (`cf zero-trust access applications update <id> --body @<app with custom_deny_url>`), so a refused admin sees our dialog, not Cloudflare's deny page.

## Known limits

- Someone whose `CF_Authorization` cookie is still there but no longer valid gets Cloudflare's login page from `/` (the rule only sees whether the cookie exists).
- The home LAN (`http://192.168.0.108:8095`) does not go through Cloudflare and is unchanged.
- Not yet verified with a real login: after `/signin/google`, `/` opens without a second login (Apple was tried by the owner and worked).

## Revert (back to the state before, in this order)

```sh
Z=3ccf8bfeb5dd45f8ee857712d57968f9
# 1. no redirect rules (or, to undo only the catch-all: keep the first two rules of redirect-rules.json)
cf rulesets entrypoint update http_request_dynamic_redirect --zone $Z --rules '[]'
# 2. the three sign-in apps
cf zero-trust access applications delete ad4a37f6-e449-4f41-80b9-0c51ede7d295
cf zero-trust access applications delete b26f6cce-7867-4680-ab93-93b66dc4d0c3
cf zero-trust access applications delete 0115272c-6ae4-4f8c-a1fd-41693db13893
cf zero-trust access applications delete 49299e21-e26e-48c1-b95e-3ad3c77b9f04   # admin apple
cf zero-trust access applications delete ad7a490a-363d-43d9-a5ca-f0faf8b270cd   # admin google
cf zero-trust access applications delete 2277779c-7168-4f84-a962-afbc84d0f60a   # admin email
# 3. /anmelden no longer public: the bypass app as it was (saved next to this file)
cf zero-trust access applications update 66dc1554-3e4d-4ab7-975c-64fb3bcf9855 --body @cloudflare/login-page/pwa-app-before.json
# 4. tunnel: the public path rule without /anmelden (saved next to this file)
cf tunnels config update 1b7f27a3-b5df-4322-9d7d-ed8bdb67bbe6 --body @cloudflare/login-page/tunnel-config-before.json
# 5. code: git switch main (the branch login-redirect-test holds the page), redeploy main
```

Check afterwards: `curl -sI https://wds3331.munich-tech.de/` answers `302` to `kulkarni.cloudflareaccess.com/cdn-cgi/access/login/…`, and `/anmelden` does the same.
