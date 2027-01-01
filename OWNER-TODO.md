# Owner to-dos

Things only you can do: they need your accounts, devices or a decision. Claude does everything else. Tick items off here.

## Done (2026-12-06)

- [x] Apple login through the bridge (`cloudflare/apple-bridge/`, Cloudflare login method **Apple Heating**). The old direct Apple login method was deleted.
- [x] Google login (Cloudflare login method **Google Heating**).
- [x] Unknown emails get the deny page ("Freigabe durch Admin nach Anfrage / Access is granted by admin on request").
- [x] Role checks live on the Pi: viewers see, only admins operate. The home LAN without login is view only.
- [x] Local Apple key files removed from `~/.config/systa/apple/`. The only copy of the key on this setup is the bridge's Worker secret `APPLE_PRIVATE_KEY`.

## Now

1. [ ] **Test the admin flow** (about 2 min): open `https://wds3331.munich-tech.de`, press **Admin area** (**Take control** until the admin area is installed), log in again on the admin sign-in page. In the admin area, press **Take control** under the display. You should see the live controller screen. Don't tap anything on it yet.
2. [ ] **Names for the greeting** ("Hallo Anna"): the KV namespace `wds3331-heating-system-names` exists (2026-12-08); create an Access app with a Service Auth policy and service token for `wds3331-names.munich-tech.de`, deploy `cloudflare/names-worker`, put the URL and the service token in `/etc/systa-web/names.env` on the Pi (`EnvironmentFile=`, like `grafana.env`). No KV API token: those are account-wide. Optionally the `name` claim for Google and Apple and the Apple bridge deploy. Steps and how to revert each: `cloudflare/names.md`.
3. [ ] **Apple portal clean-up:** Services ID `de.munich-tech.wds3331` → Sign in with Apple → Configure → Website URLs. Remove `kulkarni.cloudflareaccess.com` and its `/cdn-cgi/access/callback` return URL. Keep `wds3331-login.munich-tech.de` and `https://wds3331-login.munich-tech.de/apple/callback`.
4. [ ] **Private image package for the Pi** (once, about 5 min). After your approval, CI publishes the Pi's image to `ghcr.io/comdotlinux/systa-web`. CI must not create that package: created from this public repo it may come out public, and a public package can never be made private again. So you create it, with a first tiny image:
   1. Open `https://github.com/settings/tokens/new?scopes=write:packages` (a classic token; only `write:packages` and `read:packages` ticked: untick `repo` if the page ticked it), expiration 7 days, generate it.
   2. On the laptop (the first command asks for a password: paste the token):
      ```
      docker login ghcr.io -u comdotlinux
      printf 'FROM scratch\nWORKDIR /bootstrap\n' | docker build -t ghcr.io/comdotlinux/systa-web:bootstrap -
      docker push ghcr.io/comdotlinux/systa-web:bootstrap
      docker logout ghcr.io
      ```
   3. Open `https://github.com/users/comdotlinux/packages/container/package/systa-web`. It must say **Private**. Then Package settings → Manage Actions access → Add repository → `systa-web` → role **Write**. Leave the visibility alone and do not connect the repository.
   4. Delete the token at `https://github.com/settings/tokens`.
   5. From then on: after a merge that changed the app, the run on `main` waits at job `publish`. Open the run → **Review deployments** → tick `pi` → **Approve and deploy**. Approve the run of `main`'s newest commit; an older one stops by itself. The job fails with a clear message when the package is missing, has no access for the repository, or is public.

   Since 2026-12-11 the Pi installs each new `:main` within about 5 minutes (item 5). Revert: delete the package in its settings (Danger Zone).
5. [x] **Let the Pi pull the image** (done 2026-12-11). The deploy script and `systa-deploy.timer` (every 5 minutes)
   run on rpi3h.
   1. [x] Create a classic token with only `read:packages`, expiry 1 year, and log in with it on the Pi into
      `/etc/systa-web/ghcr` (root only). Exact commands: `deploy/pi/README-container.md`, "Deploys from GHCR", step 1.
      Put a calendar note a week before it expires. You enter the token yourself; Claude never sees it.
      [ ] **Renew it before about 2027-12-11.** After that the timer fails to pull and the Pi keeps its image.
   2. [x] Then, together: install the script and units (timer off), the first switch at a quiet time, then the timer on
      (same section, steps 2 to 4). Each step has its revert there.
   3. Before you ever switch back to the systemd unit, first `sudo systemctl disable --now systa-deploy.timer`.
   4. Old images are never removed automatically. When the deploy log warns (below 5 GB free), prune by hand
      ("Pruning by hand" in the same file).

6. [ ] **Restart a hung app by itself** (about 5 min on the Pi): install `systa-health` and turn on its timer. It restarts the container when the app has not answered for about 2 minutes. Steps and revert: `deploy/pi/README-container.md`, "Restart when the app hangs".
7. [ ] **"Back in a minute" page instead of Cloudflare's error page**: the Worker `cloudflare/waiting-page` is deployed on the heating page's route (2026-12-12; the account is on Workers Paid, so no failure mode to set). Left: the check in a browser (step 4). Steps, checks and revert: `cloudflare/waiting-page/README.md`, "Deploy (the owner)".
8. [ ] **User management in the admin area** (2026-12-31): set up. The token and the fixed admins are set, the Worker is deployed, and the Users tab lists the people (your check, night of 2026-12-31). You accepted the look after the alignment change (2027-01-01), and you let a person in with the email field and removed one (night of 2026-12-31). Check A points 1 to 3 pass (2027-01-02). Left for you: check A point 4 (a second page with an admin login while you have control; your own second device or browser does it) and check B. Renew the token before 2027-12-31. Details: `cloudflare/people.md`, "Owner steps".
9. [ ] **Log out check** (after the deploy, about 2 min): press the log-out icon; the house's sign-in page shows. Open the site again: it asks for a login. On a second signed-in device, wait a minute and reload the page: it asks for a login (there it can be Cloudflare's own login page, because the old cookie still exists). After a new login the admin area asks for the admin login again. If Cloudflare's own page shows instead of the sign-in page, tell the agent. Also do it once on an iPhone, and once tap the icon twice quickly: both must end on the sign-in page.
   State 2027-01-01 (your word): the sign-in page showed, the site asked for a login again, and the admin area asked for the admin login again. Left: the second device, the iPhone, the quick double tap.
10. [x] **Keep the app's log across deploys** (done 2027-01-01 at 23:21, by the agent on your word): the new compose file is on the Pi and the container was recreated with it. The app now also writes its log to `/var/lib/systa-web/logs/`, about 2 GB at most and 365 days, cleaned up by itself. The old compose file is `/opt/systa-web/compose.yml.before-logfile-20270101`. Steps, check and revert: `deploy/pi/README-container.md`, "The app's log file".

## Heating history in Grafana Cloud (optional)

The app can push the heating values to your Grafana Cloud stack every minute.

**Done on `rpi3h` (2026-12-11), through Alloy, no token of the app's own:** Alloy on the Pi receives OTLP on `127.0.0.1:4318` (`otelcol.receiver.otlp`) and sends the metrics through `otelcol.exporter.prometheus` to its existing `prometheus.remote_write`. `/etc/systa-web/grafana.env` holds only `MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED=true` and `MANAGEMENT_OTLP_METRICS_EXPORT_URL=http://127.0.0.1:4318/v1/metrics`; the container reads it (`deploy/pi/compose.yml`). The metrics stop when Alloy stops. A dashboard "WDS-Heating" (uid `wds-heating`) is in the stack. Step 4 below still applies.

**The alternative, a token of the app's own** (steps 1 to 3; you enter the token yourself, Claude never handles it). Steps 2 and 3 were written for the old systemd path on `rpi0h`: on `rpi3h` use `ssh rpi3h`, and the container (not `systemctl edit`) reads `grafana.env`; the systemd unit is only the fallback. Grafana's free tier keeps 14 days; the full history stays on the Pi in `/var/lib/systa-web/readings.jsonl` (one line per reading).

1. [ ] **Grafana Cloud:** grafana.com → your stack → **OpenTelemetry** → **Configure**. Note the **OTLP endpoint** (ends in `/otlp`) and the **Instance ID**, and create a token with the `metrics:write` scope. The page also shows `OTEL_EXPORTER_OTLP_HEADERS="Authorization=Basic%20…"`: the part after `Basic%20` is the base64 of `instanceID:token` you need below.
2. [ ] **On the Pi** (`ssh rpi0h`), create the env file, readable by root only:
   ```
   sudo install -d -m 700 /etc/systa-web
   sudo install -m 600 /dev/null /etc/systa-web/grafana.env
   sudoedit /etc/systa-web/grafana.env
   ```
   with these three lines (the URL is the OTLP endpoint plus `/v1/metrics`):
   ```
   MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED=true
   MANAGEMENT_OTLP_METRICS_EXPORT_URL=https://otlp-gateway-<region>.grafana.net/otlp/v1/metrics
   MANAGEMENT_OTLP_METRICS_EXPORT_HEADERS_AUTHORIZATION=Basic <base64 of instanceID:token>
   ```
3. [ ] **Hand it to the app:** `sudo systemctl edit systa-web`, add the two lines below, save, then `sudo systemctl restart systa-web`.
   ```
   [Service]
   EnvironmentFile=/etc/systa-web/grafana.env
   ```
   After a minute, `journalctl -u systa-web --since -5min` should show no "Failed to publish metrics to OTLP receiver".
4. [ ] **Look at it:** Grafana → Explore → the stack's Prometheus data source → `systa_temperature_celsius{job="systa-web"}` (one series per `sensor`). Also `systa_flow_liters_per_minute`, `systa_energy_kilowatt_hours`, `systa_pressure_bar`, `systa_boiler_on`, `systa_boiler_operating_hours`, `systa_boiler_starts`, and `time() - systa_reading_last_seconds` for the age of the last reading. The names follow Grafana's OTLP conversion (dots become underscores, the unit is appended); if one doesn't show, search for `systa` in the metrics browser. Live values change every minute; the values from the menus change only with the reading that reads them (the fault pages every 2 h, the rest at least once a day).

## How to let people in

Once user management is set up (item 8 under "Now"), the **Users** tab in the admin area does this: approve, let someone in by email, make admin, make viewer, remove. Until then, use the steps below. The script stays as your own tool, for example while the app is down.

1. They open `https://wds3331.munich-tech.de` and log in (Apple, Google or email PIN). Cloudflare shows them the deny page.
2. From the repo root, see who tried (heating page only, last 7 days, people already in a group left out). It shows the exact email they used, including Apple relay addresses (`@privaterelay.appleid.com`), the name (from KV, else from the login provider), Cloudflare's first and last successful login (usually never), and the number and time of their denied tries, newest first, in local time. The dashboard has the same under Zero Trust → Logs → Access.
   ```
   cloudflare/manage-access.sh awaiting-approvals       # or short: ap; ap 30 = last 30 days
   ```
3. Let them in:
   ```
   cloudflare/manage-access.sh view    someone@example.com   # let them in, view only
   cloudflare/manage-access.sh view    someone@example.com "Anna"  # the same, with the name the page greets them with
   cloudflare/manage-access.sh admin   someone@example.com   # promote: may operate (Take control)
   cloudflare/manage-access.sh name    someone@example.com "Anna"  # set or change the name (cloudflare/names.md)
   cloudflare/manage-access.sh unadmin someone@example.com   # back to view only
   cloudflare/manage-access.sh remove  someone@example.com   # out completely
   cloudflare/manage-access.sh list                          # who is in which group: name, first and last login
   ```
   Admin takes effect the next time they press **Admin area** (**Take control** until the admin area is installed). Taking it away ends their admin rights within 15 min.
4. In the dashboard instead: Zero Trust → Access controls → Rule groups → **Heating viewers** / **Heating admins** → Edit → add or remove an "Emails" value.

Never use an "Everyone" rule, and enable Apple Heating and Google Heating only on the two heating apps. Your other Access apps stay on one-time PIN with their own email lists.

## Decisions still open

- [ ] **LAN without login:** view only today. Should the home WiFi operate too? Is `192.168.0.0/24` the right range, and is that WiFi for residents only?
- [ ] **Read now:** admin only today. Each reading locks the official app out for about 1 min.
- [ ] **Home-screen app (PWA) behind Cloudflare:** do you need it, or is a plain bookmark enough? If needed, the manifest and service worker need a bypass rule.
- [ ] **First real tap through the web UI:** pick a time when you can watch the controller. Claude asks before any tap.

## Housekeeping

- [ ] **Apple key backup:** keep the `.p8` (Key ID `M3WGR4N7V2`) in your password manager. If it is ever lost, create a new key in the Apple portal and update the Worker secret `APPLE_PRIVATE_KEY`.
- [ ] **Reserve the controller's IP in the wavlink:** DHCP reservation for MAC `2C:BE:97:01:0C:3A` → `192.168.10.100`. The app's `STOUCH_TARGET_IP` depends on it, and the address already changed once after a router restart.
- [ ] **Keep SSH on the Pi key-only and for you alone.** Anyone with a shell on the Pi can reach the app directly.
- [ ] **Keep `~/.config/systa/` private.** The bridge secrets live in `~/.config/systa/apple-bridge/` (mode 600), outside the repo.
