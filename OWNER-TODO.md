# Owner to-dos

Things only you can do: they need your accounts, devices or a decision. Claude does everything else. Tick items off here.

## Now

0. [ ] **Apple portal: add the bridge URLs** (2 min, after Claude deploys the Apple bridge in `cloudflare/apple-bridge/`). Cloudflare can't talk to Apple directly: it forces a `profile` scope that Apple rejects. So a small Worker sits in between.
   - Services ID `de.munich-tech.wds3331` → Sign in with Apple → Configure → Website URLs
   - Add domain `wds3331-login.munich-tech.de`
   - Add return URL `https://wds3331-login.munich-tech.de/apple/callback`
   - Save
1. [ ] **Test the Apple login** (about 2 min, after step 0)
   1. Open `https://wds3331.munich-tech.de` in a private window and pick **Apple**.
   2. Log in. If Apple asks, pick **Share My Email**. "Hide My Email" gives a `@privaterelay.appleid.com` address, and that address would have to go on the allowlist instead.
   3. What you see tells you the result:
      - **Heating page:** Apple works.
      - **Cloudflare "access denied":** the Apple login worked, but the email is not on the allowlist. Tell Claude which email to allow.
      - **Error page:** send a screenshot. Suspects: the `profile` scope Cloudflare added, or Apple's `form_post` response.
2. [ ] **Create the Google login client** (about 10 min, GCP console; Google has no CLI for this)
   1. Create a project. Under Google Auth Platform → Audience, set **External**, then publish it ("In production").
   2. Clients → Create client → **Web application**:
      - JavaScript origin `https://kulkarni.cloudflareaccess.com`
      - Redirect URI `https://kulkarni.cloudflareaccess.com/cdn-cgi/access/callback`
   3. Download the JSON to `~/.config/systa/google-oauth.json`. Don't paste the secret into chat.
3. [x] **Admin model** (set up 2026-12-06):
   - Groups **Heating viewers** and **Heating admins** (only you so far). The heating app allows both.
   - The Access app on `/elevate` allows only admins, with a 1 h session.
   - The app code for `/elevate` is still to be written.

## After the Apple bridge login works live

- [ ] Apple portal → Services ID `de.munich-tech.wds3331` → Website URLs: remove `kulkarni.cloudflareaccess.com` and its `/cdn-cgi/access/callback` return URL. They belonged to the direct Apple login, which can't work.
- [ ] Remove `~/.config/systa/apple/client-secret.jwt` (the direct login's secret, no longer used).
- [x] Remove `cloudflare/apple-bridge/.dev.vars` (throwaway test keys, gitignored). Done 2026-12-06.

## How to let people in (once the app checks roles)

1. They open `https://wds3331.munich-tech.de` and log in (Apple, Google or email PIN). Cloudflare shows them "access denied".
2. Find their attempt under Zero Trust → Logs → Access. It shows the exact email they used, including Apple relay addresses.
3. **View only:** Zero Trust → Access → Groups → **Heating viewers** → add the email.
4. **Admin (may operate):** also add the email to **Heating admins**. It takes effect the next time they press Take control.
5. **Take admin away:** remove the email from Heating admins. It ends when their admin session ends, at most 1 h. To block someone completely, remove them from both groups.

## Rules until the app checks roles

- [ ] **Add nobody else to the Access policy yet.** The app has no admin check today, so everyone who gets past Cloudflare can operate the heating.
- [ ] When enabling Google or Apple, **enable them only on the heating app**. Your other Access apps stay on one-time PIN with their own email lists. Never use an "Everyone" rule.

## Decisions still open

- [ ] **LAN without login:** view only (proposed), or may the home WiFi operate too? Is `192.168.0.0/24` the right range, and is that WiFi for residents only?
- [ ] **Read now:** admin only (proposed)? Each reading locks the official app out for about 1 min.
- [ ] **Home-screen app (PWA) behind Cloudflare:** you need it, or a plain bookmark is enough? If needed, the manifest and service worker need a bypass rule.
- [ ] **First real tap through the web UI:** pick a time when you can watch the controller. Claude asks before any tap.

## Housekeeping

- [ ] **Apple client secret:** the bridge signs a fresh one for every login, so nothing needs renewing. The old `~/.config/systa/apple/client-secret.jwt` (expires 2027-06-04) only matters while the direct `Apple` login method still exists in Cloudflare.
- [ ] **Reserve the controller's IP in the wavlink:** DHCP reservation for MAC `2C:BE:97:01:0C:3A` → `192.168.10.100`. The app's `STOUCH_TARGET_IP` depends on it, and the address already changed once after a router restart.
- [ ] **Keep SSH on the Pi key-only and for you alone.** Anyone with a shell on the Pi can reach the app directly.
- [ ] **Keep `~/.config/systa/` private.** The Apple key and secrets live there, outside the repo (mode 600). Back up the `.p8`: Apple lets you download it only once.
