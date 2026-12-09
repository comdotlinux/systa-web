# systa-web as a container on rpi3h (Kiri)

The laptop builds the jar and an arm64 image (`web/Dockerfile.pi`, one image layer per Spring Boot layer) and pushes it
through an ssh tunnel into a registry on the Pi that listens on 127.0.0.1:5000 only. A code-only change sends only the
application layer (about 3.2 MB compressed; the first push sends about 175 MB: base about 115 MB, dependencies 56 MB).
Kiri (https://docs.runkiri.com/linux/) runs the containers from `deploy/pi/compose.yml`, copied to
`/opt/systa-web/compose.yml`. The systemd unit `systa-web` stays installed as the fallback.

**Never run both.** The controller accepts one S-Touch client. The unit must be stopped and disabled before the
container starts, and the container stopped before the unit starts. `scripts/pi-deploy-image.sh` refuses to deploy
while the unit is active.

## Caveats

- **The `kiri` group is root-equivalent** (Kiri's docs: a member "can run containers as root on this machine"). Only
  `rpi` joins it.
- **No memory limits.** The Pi boots with `cgroup_disable=memory`, so a `mem_limit` would not apply. The image keeps
  the unit's JVM flags (`-Xmx180m -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1`). To get limits, remove
  `cgroup_disable=memory` from `/boot/firmware/cmdline.txt` and reboot (not needed for this setup).
- Kiri's docs do not list `network_mode: host`, `init`, `stop_grace_period` or `env_file` for compose; step 4 checks
  them with `sudo docker compose config --quiet`.
- Use the full `kiri` package, not `kiri-lite`: lite is the engine only, for hosts that already have the docker CLI and
  compose, and the Pi has neither. The full package installs `/usr/bin/docker` (Kiri's CLI) if that path is free.

## One-time install (on the Pi, `ssh rpi3h`)

1. Install Kiri from its apt repository:

   ```sh
   sudo install -d /etc/apt/keyrings
   curl -fsSL https://download.runkiri.com/kiri-archive-key.asc | sudo tee /etc/apt/keyrings/kiri.asc >/dev/null
   echo "deb [signed-by=/etc/apt/keyrings/kiri.asc] https://download.runkiri.com stable main" | sudo tee /etc/apt/sources.list.d/kiri.list
   sudo apt update && sudo apt install kiri
   sudo kiri host-access rpi      # starts kiri.service, adds rpi to the kiri group
   ```

   Log out and in again (group), then `docker version` must show the Kiri server.

2. Directories (the app's state stays where it is):

   ```sh
   sudo chown rpi:rpi /opt/systa-web          # compose.yml and .env live here; app/ (systemd fallback) is untouched
   sudo install -d -m 755 /var/lib/systa-registry
   ```

3. From the laptop: `scp deploy/pi/compose.yml rpi3h:/opt/systa-web/compose.yml`

4. Check the compose file and start the registry:

   ```sh
   sudo docker compose -f /opt/systa-web/compose.yml config --quiet   # sudo: names.env is root-only; --quiet: never print the env
   sudo docker compose -f /opt/systa-web/compose.yml up -d registry
   curl -s http://127.0.0.1:5000/v2/                       # {} = up
   ```

5. First push, while the systemd unit still serves: on the laptop, `scripts/pi-deploy-image.sh`. It pushes, then
   stops with "The systemd unit systa-web is active". Then on the Pi `docker pull 127.0.0.1:5000/systa-web:<tag>` must
   work. If it fails with an HTTPS error, Kiri does not treat 127.0.0.1 as insecure: run
   `kiri registry insecure add 127.0.0.1:5000` (it prints which daemon.json it wrote; for the root service it should be
   under `/var/lib/kiri-daemon`) and pull again.

6. Switch over at a quiet time (`curl -s http://127.0.0.1:8095/internal/busy` says `idle`):

   ```sh
   sudo systemctl disable --now systa-web
   systemctl is-active systa-web                           # must say inactive
   # DynamicUser keeps the state in /var/lib/private/systa-web (/var/lib/systa-web is a symlink to it).
   # Hand it to the image's user systa (uid/gid 10001); systemd chowns it back if the unit starts again.
   sudo chown -R 10001:10001 /var/lib/private/systa-web
   ```

   Then on the laptop `scripts/pi-deploy-image.sh` again: the push sends nothing new, then it deploys.

7. Verify:

   ```sh
   sudo docker compose -f /opt/systa-web/compose.yml ps
   sudo docker compose -f /opt/systa-web/compose.yml logs --tail 50 systa-web    # "Started Application", no errors
   curl -s http://127.0.0.1:8095/internal/busy                              # idle or busy
   ls -ln /var/lib/systa-web/                                               # new writes owned by 10001
   ```

   Then the page through Cloudflare (login, values shown), Read now completes, and after a reboot the container comes
   back by itself (`restart: unless-stopped`, kiri.service enabled).

## Each deploy

`scripts/pi-deploy-image.sh` on the laptop. It waits until the app is idle (max 15 min), deploys tag `git-<sha>`
(`-dirty` with uncommitted changes) and rolls back to the previous tag from `/opt/systa-web/.env` when the new one does
not answer within 120 s. `docker compose ... ps` shows the running tag. After a good deploy the script keeps the running tag and the 4 newest others in the registry, removes the rest
and garbage-collects their layers (`prune_registry`; it warns above 5 GB). This needs
`REGISTRY_STORAGE_DELETE_ENABLED=true` on the registry: copy `compose.yml` to `/opt/systa-web/` and run
`sudo docker compose -f /opt/systa-web/compose.yml up -d registry` (recreates only the registry). Old images stay in
Kiri's store (a few MB each; nothing is pruned there).

## Revert to systemd

```sh
sudo docker compose -f /opt/systa-web/compose.yml stop systa-web
sudo docker compose -f /opt/systa-web/compose.yml ps                  # systa-web must not be running
sudo docker update --restart no systa-systa-web-1                # Kiri's reboot behaviour is unverified; be sure
sudo systemctl enable --now systa-web                            # DynamicUser chowns the state dir back
journalctl -u systa-web -n 30
```

With Docker, `stop` alone keeps an `unless-stopped` container down across reboots; Kiri's behaviour is not verified, hence the `update`. The registry may keep
running. To remove Kiri entirely: `sudo apt remove kiri` (keeps its data).
