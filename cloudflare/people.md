# People: user management in the admin area (2026-12-31)

Status on 2027-01-02: merged (pull requests 67 and 68; the table's alignment and the log-out icon followed in 71 and 72). The app with the admin area is published and runs on the Pi. The names Worker runs version `50fc8bf1` from `main` with both secrets set, so user management is set up. Owner steps 1 to 6 are done. The owner accepted the look (2027-01-01). By his word he let a person in with the email field and removed one in the night of 2026-12-31; Cloudflare's record has the viewers group last changed on 2027-01-01 at 01:41:19 local. Check A points 1, 2 and 3 pass (2027-01-02). Open: check A point 4 and check B.

## What an admin can do in the Users tab

The page's **Admin area** button opens two tabs: **Controller** and **Users**. Opening the area takes no control. **Take control** is one more click under the display. Selecting **Users** releases control.

| Row | Who | Actions |
|---|---|---|
| fixed admin | in the admins group and in the fixed list | none |
| admin | in the admins group | Make viewer, Remove |
| viewer | in the viewers group only | Make admin, Remove |
| pending | tried to log in during the last 7 days, in no group | Approve, Reject |

- The admin's own row has no actions.
- Every action asks once and shows the full email.
- Approve lets the person view. Make admin lets them operate and manage people.
- Reject hides a pending person until they try to log in again.
- Remove signs the person out everywhere. The stored name stays.
- A field above the table lets a person in by email address, as a viewer.
- Only Apple or Google logins show as pending. An email-code address never does: Cloudflare sends a code only to addresses already let in (unconfirmed on this account). Let such a person in with the field.
- The area closes when the admin login ends, at the latest 15 minutes after that login. The loaded people are dropped.

## How a change reaches Cloudflare

```mermaid
flowchart LR
    B["Browser<br/>(an admin's page)"]
    A["Pi (app)<br/>Vaadin, People"]
    X["Cloudflare<br/>Access app"]
    W["names Worker<br/>/people<br/>KV NAMES, PENDING"]
    C["Cloudflare API<br/>Access groups, users,<br/>login log, revoke"]

    B -- "Vaadin" --> A
    A -- "HTTPS, service token,<br/>the admin's Access JWT" --> X
    X --> W
    W -- "API token<br/>(Worker secret)" --> C
```

- The browser never talks to the Worker or to Cloudflare's API.
- `People` checks on every call that the request has ROLE_ADMIN and an Access JWT. Without both, no request leaves the Pi.
- The Worker lets in only the Pi's service token, as for `/names`.
- The acting admin is proven, not claimed. The app forwards that admin's own Access JWT in `X-Systa-Actor-Jwt`. The Worker checks its signature, issuer, expiry and audience (`ACTOR_AUDS`: the viewer app and the four admin apps). It takes the email from it and reads the admins group fresh on every request.
- The routes, verbs and status codes are in `names-worker/README.md`. A failed Cloudflare call answers 502 with the body `<step> <status>`.

## Why the token is a Worker secret

A Cloudflare API token for Access groups is account-wide. It cannot be limited to the two heating groups. The documented permission also covers the Zero Trust organization and the login methods. So the token stays out of the Pi. It exists as the Worker secret `CF_API_TOKEN`, which cannot be read back.

## The Worker's rules

- **Fixed admins** come from the secret `FIXED_ADMINS`. The Worker never changes one: it answers 409, writes no group and revokes nothing. The list is a secret because the repo is public and keeps emails out of code.
- **The email rule** holds for the target and for every entry of `FIXED_ADMINS`. A malformed entry means "not set up" (503). It does not leave an admin silently unprotected.
- **Nobody changes their own row** (422).
- **A group write** reads the group right before it and changes only the target email. It never empties a group.
- **Remove** looks the person up in the Access users and revokes their sessions. A revoke answered with `result: false` counts as failed, and nothing is written. Then it takes the person out of the admins group and out of the viewers group. Then it reads the Access users again and revokes once more, for a login made in those seconds (also a first login), and writes a rejection key (best effort). If that last lookup or revoke fails, the answer is 502 with `users <status>` or `revoke <status>` and the page says that Cloudflare did not confirm the change. The person is then out of both groups and cannot log in again, but a session opened in those seconds may live on until it expires: the owner can end it in the Zero Trust dashboard's user list (Revoke).
- **Make viewer** (demotion) revokes nothing. The person is refused in user management at once. Their right to take control ends within 15 minutes.
- **Pending** people come from denied logins on the heating host. Cloudflare's Free plan keeps Access login logs for 24 hours. So a cron trigger reads the log every 3 hours, and every list reads it too. The KV namespace `wds3331-heating-system-pending` (binding `PENDING`) keeps each entry for 7 days. A rejection is its own key. At most 100 are listed and 100 stored per run.
- **Optional for the list:** the login log, the users list and the pending store. The members show either way.
- **Time limits:** 5 s per Cloudflare call, 3 s per KV call, and no new Cloudflare call 25 s after the request began. The app waits 15 s for the list and 35 s for a change. Only the last sign-out of a removal may start later; in a very slow removal it goes on after the app stopped waiting, and the page then says that the change was not confirmed.
- A group write that timed out (`group-write 0`) may still be applied by Cloudflare later. The page loads the list again. Look at it before you repeat the action.
- **No logging** in the Worker. Its config switches Cloudflare's request logging off (`observability`): those logs would hold emails and the admin's JWT. The app logs one line per change with the admin and the target. That line is in the container's log: it goes with the container at the next deploy, and it does not reach Grafana (seen 2027-01-01: the Pi sends its journal and the app's metrics there, no app log). Since 2027-01-01 at 23:21 the line is also in the app's log file on the Pi, which outlives a deploy (`deploy/pi/README-container.md`, "The app's log file"). Cloudflare's audit log should show a group change; it was not read.

## Left out on purpose

- Adding a person as an admin in one step. Let them in first, then make them admin.
- Changing or deleting a person's name in the table.
- A read-back after each group write.
- An audit trail beyond the app's log lines.
- Ending a demoted admin's control at once.
- Freeing seats. A person takes one of the 50 free seats at their first login. A removed person still holds it until the owner removes the user in the dashboard.

## Residual risks

- The API token is account-wide. A fault in the Worker, or someone who can change the Worker in the Cloudflare account, can use all of its rights.
- A leaked service token alone reads and writes single names, as before. For `/people` it also needs a valid Access JWT of a current admin.
- Someone who takes over the Pi sees an admin's JWT whenever an admin visits. It is valid for up to 24 hours. With it they can add any email as admin and remove anyone who is not fixed. Cloudflare's audit log shows group changes.
- Cloudflare's groups have no version check. A change by `manage-access.sh` or the dashboard at the same moment can be lost.
- A permanent admin who is missing in `FIXED_ADMINS` can be demoted or removed in the app. A well-formed but wrong entry is not detected: check B looks at the locks.
- A stranger can show as pending after a login with Apple or Google. Reject them. The entry expires after 7 days.
- If Cloudflare applies a group change with a delay (not confirmed), a person who logs in right after the Worker's last revoke keeps that session until it expires. The owner can end it in the Zero Trust dashboard's user list (Revoke).

If an admin loses access by mistake, use the dashboard's rule groups or `manage-access.sh` from the laptop.

## Owner steps

Do them in this order. An app without the new Worker says that user management is not set up. So does a Worker with placeholder secrets (`SYSTA_NOT_SET`): it answers 503 on `/people` and serves `/names` as before. `cf deploy` refuses to deploy while a declared secret is unset ("The following required secrets have not been set").

1. [x] **KV namespace for pending people**, done 2026-12-31: `wds3331-heating-system-pending`, id `5e70930f89a942948c46df117c3473cf` (not secret), created with `cf` on the owner's word. The id is in `cloudflare/names-worker/cloudflare.config.ts`.
   **Check:** the namespace shows in the dashboard under Workers KV.
   **Revert:** delete the namespace, only while no deployed Worker binds it.
2. [x] **Before anything is deployed**, done 2026-12-31 by the agent on the owner's word:
   1. The output of `cloudflare/manage-access.sh list` is saved privately in `~/.config/systa/access-list-20261231-222950.txt` (mode 600). It is the state to go back to.
   2. Request logs are off for the Worker `wds3331-names`: the deployed config switches them off. The dashboard was not looked at.

   **Revert:** none needed.
3. [x] **API token**, done 2026-12-31 by the agent on the owner's word (the owner sent the command). A user API token named "systa names worker people 2026-12-31", id `3eab655062615a9c3f6a6b2a7bbf3589` (not a secret), limited to this account, expires 2027-12-31. Permission groups:
   - "Access: Groups Write"
   - "Access: Groups Read"
   - "Access: Users Read"
   - "Access: Audit Logs Read"
   - "Access: Organizations Revoke"

   Confirmed with the real API: the token is active, both groups can be read, the users list and the login log answer 200, and `revoke_user` accepts "Access: Organizations Revoke" (`success: true, result: true` for an address that does not exist).
   Cloudflare's own record shows that the viewers group was changed after the token was set (2026-12-31, about 23:15). The group's last change (`updated_at`, read once on 2027-01-01 on the owner's word, times and counts only) is 2027-01-01 01:41:19 local. That night the owner let a person in with the email field and removed one (his word), and the group holds 4 addresses, as many as before. That fits writes through the Worker with "Access: Groups Write". Not shown by this: how many writes there were and who made them. Cloudflare's audit log was not read, and no log line of that night is kept (see "No logging" above). If a later change logs `group-write 403`, use "Access: Organizations, Identity Providers, and Groups Write".

   The value was never shown and never written to disk. Nobody has a copy. To change it, roll the token in the dashboard and deploy with the new value (step 5). Set a calendar note before 2027-12-31.
   **Check:** the token list shows the token with these permissions and the expiry date.
   **Revert:** delete the token in the dashboard.
4. [x] **The real values**, set 2026-12-31. `FIXED_ADMINS` holds the three admins who were in the admins group at that moment.

   For a later change there are two secrets: `CF_API_TOKEN` (the token of step 3) and `FIXED_ADMINS` (the emails of the permanent admins, comma separated). They need no file: step 5 pipes them in. No agent reads them.
   ```json
   {"CF_API_TOKEN": "<the token of step 3>", "FIXED_ADMINS": "anna@example.com,bob@example.com"}
   ```
   The token is shown only once. If you keep a file for later changes, put it outside the repo (folder mode 700, file mode 600).
   **Check:** the JSON has exactly these two keys.
   **Revert:** step 3.
5. [x] **Deploy the Worker with the real values**, done 2026-12-31 (version `50fc8bf1`). The token went from the create call to the Worker through stdin. For a later change, from `cloudflare/names-worker/`. `npm ci` comes first: the lockfile pins `cf` 1.4.0. The first line waits without showing anything: paste the JSON as one line and press Enter.
   ```sh
   mise x node@26 -- npm ci
   read -rs SECRETS
   printf '%s' "$SECRETS" | mise x node@26 -- npx cf deploy --secrets-file /dev/stdin
   unset SECRETS
   ```
   A later deploy needs no `--secrets-file`: the secrets stay set.
   **Check:** the Users tab lists the people. `curl -s -o /dev/null -w '%{http_code}\n' https://wds3331-names.munich-tech.de/people` gives 401 without a login, never 200. The greeting still shows the name. Request logs are still off. The Worker's settings show the cron trigger `0 */3 * * *`.
   **Revert:** delete the token (step 3). That switches user management off.

6. [x] **App:** done 2026-12-31. The owner approved the publish of the image of `f99c2f1` (pull requests 67 and 68). On the Pi it runs since 22:28:37: at 23:13, 0 errors, 0 restarts, a menu reading completed at 23:06:07, the admin login used 3 times by one person, 0 refused.
   **Check:** check A below. Point 1 passes: on 2027-01-02 at 00:13 the agent opened the page from the home network, without a login, and the dashboard showed the values (live values of that minute, the last reading of 23:23). Point 2 passes: a reading completed at 23:06 local on 2026-12-31, on the new image. Point 3 passes by the owner's word (2027-01-02): when he took control on 2027-01-01 at 13:44 the live screen showed, and after the release at 13:46 the note was back and nobody had control. Point 4 is open on the real site; two browser sessions on the laptop showed the expected behaviour on 2027-01-02 (`docs/status.md`).
   **Revert:** revert the merge in a new pull request and approve that publish.

**Check A, after the deploy, with no tap on the controller:**

1. A viewer's page shows the values. Pass: the dashboard as before.
2. One reading completes. Pass: the page's log shows a complete reading after the deploy time.
3. As admin: Admin area, Take control. Pass: the live screen shows. Release control. Pass: the note is back and nobody has control.
4. A second admin's page while the first has control. A second device or browser with the same admin's login does it too: the lock belongs to the page, not to the person. Pass: Take control is disabled.

**Check B, the trial, with a throwaway Apple or Google account** (an email-code address never shows as pending):

1. Log in with it. Pass: Cloudflare's deny page.
2. Users tab. Pass: the address shows as pending after a reload, and every permanent admin's row shows the lock.
3. Approve, Make admin, Make viewer. Pass: after each, `cloudflare/manage-access.sh list` agrees with the table.
4. As a viewer, the account presses Admin area. Pass: the admin login refuses it.
5. Remove while the account's page is open. Pass: `list` no longer has it, and its page is signed out within a minute.
6. Pass: the container log has one line per change, and no line with a token. Count only, for example with `grep -c eyJ`, which must print `0`. Read it before the next deploy: the log goes with the container.

## Kill switch and upkeep

- **Turn user management off at once:** delete the API token in the dashboard. `/people` then answers 502 and the Users tab says that the list could not be loaded. The names keep working.
- **A new permanent admin:** first make them admin (Users tab or `manage-access.sh admin`). Then deploy with the new `FIXED_ADMINS` (step 5). Give both values. Unconfirmed: whether a JSON with one key keeps the other secret.
- **Token renewal:** before 2027-12-31, roll the token in the dashboard (same permissions, new expiry) and deploy with the new value through stdin (step 5).
- **Seats:** free a removed person's seat in the dashboard when needed.
