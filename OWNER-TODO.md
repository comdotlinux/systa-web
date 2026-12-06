# Owner to-dos

Things only you can do: they need your accounts, devices or a decision. Claude does everything else. Tick items off here.

## Done (2026-12-06)

- [x] Apple login through the bridge (`cloudflare/apple-bridge/`, Cloudflare login method **Apple Heating**). The old direct Apple login method was deleted.
- [x] Google login (Cloudflare login method **Google Heating**).
- [x] Unknown emails get the deny page ("Freigabe durch Admin nach Anfrage / Access is granted by admin on request").
- [x] Role checks live on the Pi: viewers see, only admins operate. The home LAN without login is view only.
- [x] Local Apple key files removed from `~/.config/systa/apple/`. The only copy of the key on this setup is the bridge's Worker secret `APPLE_PRIVATE_KEY`.

## Now

1. [ ] **Test the admin flow** (about 2 min): open `https://wds3331.munich-tech.de`, press **Take control**, log in again on the `/elevate` page. You should land on the live controller screen. Don't tap anything on it yet.
2. [ ] **Apple portal clean-up:** Services ID `de.munich-tech.wds3331` → Sign in with Apple → Configure → Website URLs. Remove `kulkarni.cloudflareaccess.com` and its `/cdn-cgi/access/callback` return URL. Keep `wds3331-login.munich-tech.de` and `https://wds3331-login.munich-tech.de/apple/callback`.

## How to let people in

1. They open `https://wds3331.munich-tech.de` and log in (Apple, Google or email PIN). Cloudflare shows them the deny page.
2. From the repo root, see who tried (heating page only, last 7 days, people already in a group left out). It shows the exact email they used, including Apple relay addresses (`@privaterelay.appleid.com`). The dashboard has the same under Zero Trust → Logs → Access.
   ```
   cloudflare/manage-access.sh awaiting-approvals       # or: awaiting-approvals 30  (days)
   ```
3. Let them in:
   ```
   cloudflare/manage-access.sh view    someone@example.com   # let them in, view only
   cloudflare/manage-access.sh admin   someone@example.com   # promote: may operate (Take control)
   cloudflare/manage-access.sh unadmin someone@example.com   # back to view only
   cloudflare/manage-access.sh remove  someone@example.com   # out completely
   cloudflare/manage-access.sh list                          # who is in which group
   ```
   Admin takes effect the next time they press Take control. Taking it away ends their admin rights within 15 min.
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
