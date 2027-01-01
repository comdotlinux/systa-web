# systa-web as a container on rpi3h (Kiri)

The laptop builds the jar and an arm64 image (`web/Dockerfile.pi`, one image layer per Spring Boot layer) and pushes it
through an ssh tunnel into a registry on the Pi that listens on 127.0.0.1:5000 only. A code-only change sends only the
application layer (about 3.2 MB compressed; the first push sends about 175 MB: base about 115 MB, dependencies 56 MB).
Kiri (https://docs.runkiri.com/linux/) runs the containers from `deploy/pi/compose.yml`, copied to
`/opt/systa-web/compose.yml`. The systemd unit `systa-web` stays installed as the fallback.

**Never run both.** The controller accepts one S-Touch client. The unit must be stopped and disabled before the
container starts, and the container stopped before the unit starts. `systa-deploy` (below) refuses to deploy while
the unit is active.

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

Two ways, one script: `deploy/pi/systa-deploy.sh`, installed as `/usr/local/bin/systa-deploy` (next section). It waits
until the app is idle (max 15 min; no wait when the app does not answer), writes `SYSTA_WEB_IMAGE=<image>` to
`/opt/systa-web/.env`, runs `docker compose up -d systa-web` and goes back to the image the container ran before when
within 120 s the container does not run the new image or `/internal/busy` does not answer `busy` or `idle`. When the
container already runs the new image (power lost during a health check), it goes back to the last other image with
`ok` in `deploys.log`. Known limit: a laptop tag pushed again with new content (`git-<hash>-dirty`) goes back to the
last other good image, not to that tag's earlier build. Every attempt adds a line to `/var/lib/systa-deploy/deploys.log` (time,
image, `ok` / `rolled back to <image>` / `failed`). Below 5 GB free on `/` it warns; it never removes anything.

- **From GHCR (on rpi3h since 2026-12-11):** after a merge that changed the app, approve the run's job `publish` in GitHub.
  Within about 5 minutes `systa-deploy.timer` sees the new `:main` and installs it by its digest. A failed deploy is
  tried once more on the next run; after the second failure that digest counts as handled
  (`/var/lib/systa-deploy/main-seen`, the count in `attempts`), and only the next publish is tried. A manual deploy or
  rollback stays until the next publish. While the systemd unit `systa-web` is active the timer does nothing. It
  never starts a container that is not there: with no container it only logs and fails.
- **From the laptop** (an unmerged build): `scripts/pi-deploy-image.sh`. It pushes tag `git-<sha>` (`-dirty` with
  uncommitted changes) to the Pi's registry and runs `sudo systa-deploy 127.0.0.1:5000/systa-web:<tag>`. After a good
  deploy it keeps the running tag and the 4 newest others in the registry, removes the rest and garbage-collects their
  layers (`prune_registry`; it warns above 5 GB). This needs `REGISTRY_STORAGE_DELETE_ENABLED=true` on the registry.

`sudo docker compose -f /opt/systa-web/compose.yml ps` shows the running image.

## Deploys from GHCR (on rpi3h since 2026-12-11)

The Pi pulls `ghcr.io/comdotlinux/systa-web:main` every 5 minutes with a read-only token. Steps 1 to 4 were done on
2026-12-11; they stay here for a reinstall, each with its revert.

- The token (classic, `read:packages`) is in `/etc/systa-web/ghcr` and expires about 2027-12-11. After that the timer
  fails to pull and the Pi keeps its image: repeat step 1.
- First switch, 2026-12-11 01:09-01:16: the pull of about 100 MB took 2 min. Kiri needed about 4.5 min to create the
  container from the new image (as on 2026-12-09); `compose up -d` blocks meanwhile, so the 120 s health wait starts
  only after it. The app started in 37.6 s. The app was down about 5.5 min. The container runs
  `ghcr.io/comdotlinux/systa-web@sha256:0476337120e5...` (`tree-adf738a2f9ba`).
- Seen on the Pi: `DOCKER_CONFIG` works in the unit; the digest is there after a pull; a pass with nothing new takes
  under 2 s and leaves the container alone; `compose up -d` with an unchanged image reference does not restart it.
- Still open: whether a publish after the deterministic layers tar makes later pulls small. The installed image was
  built before that change, so the next publish sends the layers once more.
- The laptop script works again with `/usr/local/bin/systa-deploy` installed (not run since).

### 1. The read-only token (the owner only; agents never see it)

1. Open `https://github.com/settings/tokens/new?scopes=read:packages`. A classic token, only `read:packages` ticked,
   expiry 1 year (put a calendar note a week before), note "rpi3h systa pull". Generate.
2. On the Pi:

   ```sh
   sudo install -d -m 700 -o root -g root /etc/systa-web/ghcr
   sudo DOCKER_CONFIG=/etc/systa-web/ghcr docker login ghcr.io -u comdotlinux   # paste the token at the prompt
   sudo chmod 600 /etc/systa-web/ghcr/config.json
   sudo DOCKER_CONFIG=/etc/systa-web/ghcr docker pull ghcr.io/comdotlinux/systa-web:main   # downloads, starts nothing
   ```

   Never `cat` the config file. Check:
   `sudo docker image inspect --format '{{json .RepoDigests}}' ghcr.io/comdotlinux/systa-web:main` shows a
   `ghcr.io/...@sha256:` entry.

   `systa-deploy` uses this folder whenever `DOCKER_CONFIG` is unset, also through `sudo`. If the pull says
   "unauthorized", Kiri's CLI may ignore `DOCKER_CONFIG` (not verified). Then log in for root instead
   (`sudo docker login ghcr.io -u comdotlinux`, writes `/root/.docker/config.json`).

Revert: delete the token at `https://github.com/settings/tokens`, then
`sudo DOCKER_CONFIG=/etc/systa-web/ghcr docker logout ghcr.io`. The downloaded image stays (harmless).

When the token expires, the pull fails every 5 minutes and the app runs on (`systemctl status systa-deploy`). Repeat
step 1.

### 2. Install the script and the units (timer still off)

1. From the laptop, copy to the home directory (never the Pi's `/tmp`, it is RAM):
   `scp deploy/pi/systa-deploy.sh deploy/pi/systa-deploy.service deploy/pi/systa-deploy.timer deploy/pi/compose.yml rpi3h:`
2. On the Pi:

   ```sh
   sudo install -m 755 ~/systa-deploy.sh /usr/local/bin/systa-deploy
   sudo install -m 644 ~/systa-deploy.service ~/systa-deploy.timer /etc/systemd/system/
   sudo systemctl daemon-reload                     # do not enable the timer yet
   ```

3. Keep the old files, then switch compose to `SYSTA_WEB_IMAGE` with the image that runs now, so nothing changes:

   ```sh
   cd /opt/systa-web
   cp compose.yml compose.yml.pre-pull-20261211 && cp .env .env.pre-pull-20261211
   sudo docker inspect --format '{{.Config.Image}}' systa-systa-web-1 > ~/systa-image-pre-pull-20261211
   cp ~/compose.yml compose.yml
   echo "SYSTA_WEB_IMAGE=$(cat ~/systa-image-pre-pull-20261211)" > .env
   sudo docker compose -f /opt/systa-web/compose.yml config --quiet
   sudo docker compose -f /opt/systa-web/compose.yml up -d systa-web   # must say up to date, not recreated
   ```

   `docker ps` must show the same container with the same uptime; `systemctl list-timers` shows no `systa-deploy`.

Revert: `sudo cp compose.yml.pre-pull-20261211 compose.yml && sudo cp .env.pre-pull-20261211 .env` in `/opt/systa-web`
(sudo: `systa-deploy` runs as root and leaves `.env` owned by root). The
script and the units can stay unused. Note: the laptop script needs the installed script from this step on.

### 3. First switch to GHCR (the owner present, at a quiet time)

```sh
curl -s http://127.0.0.1:8095/internal/busy        # idle
sudo systemctl start systa-deploy.service
journalctl -u systa-deploy -n 50
sudo tail -n 3 /var/lib/systa-deploy/deploys.log  # ... ok
```

`docker ps` shows `ghcr.io/comdotlinux/systa-web@sha256:...`. Then the page through Cloudflare shows values and Read
now completes.

Revert: `sudo systa-deploy "$(cat ~/systa-image-pre-pull-20261211)"` (the image from step 2; it is still in Kiri's
store and the local registry).

### 4. Turn on the timer

`sudo systemctl enable --now systa-deploy.timer`. After the next approved publish, `deploys.log` gets a new `ok`
line within about 5 minutes (plus any busy wait).

Revert: `sudo systemctl disable --now systa-deploy.timer`. The app keeps running the last image.

### Manual rollback

```sh
sudo tail /var/lib/systa-deploy/deploys.log
sudo systa-deploy ghcr.io/comdotlinux/systa-web@sha256:<earlier digest>
```

It uses the copy already on the Pi when the pull needs a login. It stays until the next publish.

### Pause

`sudo systemctl disable --now systa-deploy.timer`; resume with `sudo systemctl enable --now systa-deploy.timer`.

### Pruning by hand (the owner only)

Nothing removes old images automatically. When the deploy warns (below 5 GB free):

```sh
sudo docker image ls --digests
sudo docker image rm <ref>      # only images not in the last 3 lines of deploys.log and not running
```

Never `docker image prune -a`: it removes the rollback targets.

### Remove the whole pull deploy

```sh
sudo systemctl disable --now systa-deploy.timer
cd /opt/systa-web && sudo cp compose.yml.pre-pull-20261211 compose.yml && sudo cp .env.pre-pull-20261211 .env
```

Then deploy from the laptop with the previous `scripts/pi-deploy-image.sh` (git history). The unit files, the script,
`/var/lib/systa-deploy/` and the token directory may stay; delete the token on GitHub.

## Container names for Grafana (on rpi3h since 2026-12-11)

Alloy's cAdvisor sees Kiri's containers by cgroup id only. A root timer writes an Alloy module with the labels `name`
and `image` per running container; Alloy imports it. Alloy itself gets no access to Kiri's socket.

1. `scp deploy/pi/systa-container-names.sh deploy/pi/systa-container-names.service deploy/pi/systa-container-names.timer rpi3h:`
2. On the Pi:
   ```
   sudo install -m 755 ~/systa-container-names.sh /usr/local/bin/systa-container-names
   sudo install -m 644 ~/systa-container-names.service ~/systa-container-names.timer /etc/systemd/system/
   sudo /usr/local/bin/systa-container-names
   sudo alloy fmt /etc/alloy/container-names.alloy > /dev/null
   ```
   The last line prints nothing when the module is valid. Do not go on when it prints an error.
3. In `/etc/alloy/config.alloy` (back it up first), let the container scrape forward to the module:
   ```
   prometheus.scrape "containers" {
     ...
     forward_to = [names.container_names.containers.receiver]
   }

   import.file "names" {
     filename = "/etc/alloy/container-names.alloy"
   }

   names.container_names "containers" {
     forward_to = [prometheus.remote_write.cloud.receiver]
   }
   ```
4. `sudo systemctl daemon-reload`, `sudo systemctl enable --now systa-container-names.timer`, `sudo systemctl restart alloy`.
5. Check: `sudo journalctl -u alloy --since -1min | grep -c level=error` prints 0, and after two minutes Grafana has
   `container_memory_usage_bytes{instance="rpi-3",name!=""}`.

Revert: put the config's backup back (`/etc/alloy/config.alloy.before-names-2026-12-11` holds the state before),
`sudo systemctl restart alloy`, `sudo systemctl disable --now systa-container-names.timer`.

## Restart when the app hangs (added 2026-12-12, not yet on rpi3h)

Compose's restart policy acts only when the process ends. When the app hangs with the container still "Up" (out of
memory on 2026-12-12, an hour offline), nothing restarted it, and Docker does not restart an "unhealthy" container.
So a root timer on the host asks `http://127.0.0.1:8095/` every 30 seconds. Any HTTP answer counts as alive (403 is the
normal answer without a Cloudflare identity). After 4 checks in a row without an answer within 10 s (about 2 minutes)
it runs `docker restart -t 30 systa-systa-web-1` and adds a line to `/var/lib/systa-deploy/restarts.log`. It does
nothing while a deploy runs (it takes the deploy's lock), in the first 90 s after the container started, while the
container is stopped (it never starts one) and while the systemd unit `systa-web` is active. The failure count is in
`/var/lib/systa-deploy/health-fails`. No tool in the image is needed: the host's `curl` reaches the app on the host
network.

1. `scp deploy/pi/systa-health.sh deploy/pi/systa-health.service deploy/pi/systa-health.timer rpi3h:`
2. On the Pi:

   ```sh
   sudo install -m 755 ~/systa-health.sh /usr/local/bin/systa-health
   sudo install -m 644 ~/systa-health.service ~/systa-health.timer /etc/systemd/system/
   sudo systemctl daemon-reload
   sudo systemctl start systa-health.service        # one check by hand: prints nothing while the app answers
   sudo systemctl enable --now systa-health.timer
   ```

3. Check: `systemctl list-timers systa-health.timer` shows the next run within 30 s, and
   `journalctl -u systa-health -n 20` shows no error. A restart prints "restarting systa-systa-web-1" in the journal;
   `sudo cat /var/lib/systa-deploy/restarts.log` lists them all with their time.

Revert: `sudo systemctl disable --now systa-health.timer`. The script and the unit files may stay.

## The app's log file (on rpi3h since 2027-01-01)

A deploy replaces the container, and Kiri deletes a container's own log with it (seen 2027-01-01: the log lines of the
night before were gone after a deploy). So the compose file lets the app write its log also to
`/var/lib/systa-web/logs/systa-web.log`, on the data volume. Nothing is built for this: the five `LOGGING_` settings in
`compose.yml` are Spring Boot's own, and logback does the rolling, the size limit and the cleanup.

- The file rolls at midnight and when it has passed 5 MB. Rolled files are gzipped: `systa-web.log.<date>.<n>.gz`.
- logback deletes the oldest rolled files when all of them together pass 2 GB, or when they are older than 365 days.
  At about 0.6 MB of log a day (2027-01-01) the 365 days come first.
- The console output stays as it is: `docker compose logs` works as before, and Kiri limits that log by itself.
- The log names people's email addresses (admin logins, changes in the Users tab). It stays on the Pi: Grafana gets
  the Pi's journal and the app's metrics, not this file. `/var/lib/systa-web` lies under `/var/lib/private`, which only
  root can enter (checked 2027-01-01), so reading the files needs `sudo`.

Installed on rpi3h on 2027-01-01 at 23:21 by the agent on the owner's word (the steps below, with the new file copied
under a new name first and `up -d` under the deploy's lock). The steps stay here for a later change (the owner; the app
restarts once, so pick a moment when nobody has control). For a later change give the kept copy a new name in step 1
and in the revert:

1. From the laptop, keep the old file and copy the new one:

   ```sh
   ssh rpi3h 'cp /opt/systa-web/compose.yml /opt/systa-web/compose.yml.before-logfile-20270101'
   scp deploy/pi/compose.yml rpi3h:/opt/systa-web/compose.yml
   ```

2. On the Pi:

   ```sh
   curl -sf --max-time 5 http://127.0.0.1:8095/internal/busy; echo    # must print idle: no reading runs, nobody has control
   sudo docker compose -f /opt/systa-web/compose.yml config --quiet
   sudo docker compose -f /opt/systa-web/compose.yml up -d systa-web   # recreates the container: its settings changed
   ```

3. Check: `sudo ls -l /var/lib/systa-web/logs/` lists `systa-web.log`, and
   `sudo tail -n 3 /var/lib/systa-web/logs/systa-web.log` shows the app's newest lines.

Read it: `sudo grep -F 'asked for' /var/lib/systa-web/logs/systa-web.log` finds the changes made in the Users tab;
`sudo sh -c "zgrep -F 'asked for' /var/lib/systa-web/logs/*.gz"` finds those in the rolled files (the `sh -c` is needed:
only root can list the folder, so only root's shell can expand the `*`).

Revert: `cp /opt/systa-web/compose.yml.before-logfile-20270101 /opt/systa-web/compose.yml` on the Pi, then all
of step 2 again (the idle check, `config --quiet`, `up -d systa-web`). The files under `logs/` stay where they are.

## Revert to systemd

First stop the pull deploy and the restart check, so neither touches the container beside the unit:
`sudo systemctl disable --now systa-deploy.timer systa-health.timer` (if installed). Turn them on again only after
the container runs again.

```sh
sudo docker compose -f /opt/systa-web/compose.yml stop systa-web
sudo docker compose -f /opt/systa-web/compose.yml ps                  # systa-web must not be running
sudo docker update --restart no systa-systa-web-1                # Kiri's reboot behaviour is unverified; be sure
sudo systemctl enable --now systa-web                            # DynamicUser chowns the state dir back
journalctl -u systa-web -n 30
```

With Docker, `stop` alone keeps an `unless-stopped` container down across reboots; Kiri's behaviour is not verified, hence the `update`. The registry may keep
running. To remove Kiri entirely: `sudo apt remove kiri` (keeps its data).

## Heap dumps

When the app runs out of memory it writes a heap dump to `/var/lib/systa-web/heapdumps/` and exits; compose starts it again. At each start the app keeps at most 3 GB of dumps and deletes the oldest first. A dump holds the app's secrets: leave it on the Pi and read it there, or copy it only to the owner's own machine.
