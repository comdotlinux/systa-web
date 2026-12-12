# The Raspberry Pi that runs the app

Moved here from the root `AGENTS.md` on 2026-12-11, restructured on 2026-12-11, facts unchanged. Paths are from the repository root.

## Rules

- Reach the Pi with `ssh rpi3h`, never a hand-built `rpi@<ip>`.
- Never run the container and the systemd unit together.
- Never run both Pis (`rpi3h` and `rpi0h`).
- Never copy to the Pi's `/tmp`: it is a tmpfs in RAM (208 MB on `rpi0h`), and filling it starved the app (swap full).

## The Pi in use: `rpi3h` (since 2026-12-08)

Raspberry Pi since 2026-12-08.

### The machine

| Item | Value |
|---|---|
| Name | `rpi3h` |
| Reached with | `ssh rpi3h` (alias; also in rsync targets as `rpi3h:`), never a hand-built `rpi@<ip>` |
| Model | Pi 3 |
| OS | Raspberry Pi OS Lite trixie |
| RAM | 1 GB |
| SSH | port 2222, user `rpi` |
| Root file system | on a USB stick |
| SD card | holds `/boot/firmware` and a weekly mirror |

### The network

| Interface | Address | Role |
|---|---|---|
| `eth0` | `192.168.10.1/24` (NetworkManager profile `systa-lan`) | The controller hangs on its **cable** here |
| `wlan1` (USB dongle) | `192.168.0.12` | Home WiFi, preferred, default route |
| `wlan0` (built-in) | `192.168.0.14` | Home WiFi |

- dnsmasq on `eth0` gives the controller `192.168.10.100` (fixed by MAC).
- dnsmasq is the controller's DNS and router.
- The wavlink is off.
- A USB stick can stop seeing the AP until its driver is reloaded.
- `health-watch` reloads the driver after 5 min.
- nftables allows 8095 only from the home LAN (a rule of the host, so it holds for the container and for the unit).

### The app

The container path runs now. The systemd unit `systa-web` is disabled and stays as the fallback.

**Container path** (running on rpi3h since 2026-12-09 15:33):

- Runs with Kiri's `docker compose` (`deploy/pi/compose.yml` in `/opt/systa-web/`).
- Host network.
- Image user uid 10001.
- Compose runs with `sudo`, because `/etc/systa-web/names.env` is root-only.
- The container sets `TZ=Europe/Berlin`, because the dashboard formats times with the system zone.
- Install and revert: `deploy/pi/README-container.md`.
- Never run the container and the systemd unit together.
- A hung app (container "Up", no answer): `systa-health.timer` (root, every 30 s; `deploy/pi/systa-health.sh`) restarts the container after 4 checks in a row without an answer and logs it in `/var/lib/systa-deploy/restarts.log`. Written 2026-12-12, not yet installed.

**Systemd unit `systa-web`** (disabled, the fallback):

- The same as on rpi0h below, with these differences:
  - Java from the `temurin-25-jre` apt package (`/usr/lib/jvm/temurin-25-jre-arm64/bin/java`).
  - `STOUCH_TARGET_IP=192.168.10.100`.
  - A drop-in `listen-all.conf` with `SERVER_ADDRESS=0.0.0.0`, so either WiFi serves it.

### cloudflared

- Unit `cloudflared-systa`.
- It reaches the app at `http://127.0.0.1:8095`.
- Both public hostname routes of the tunnel use that address.

### Alloy

Grafana Alloy runs on the Pi (set up 2026-12-11; its config is `/etc/alloy/config.alloy`, outside the repo).

- `otelcol.receiver.otlp` on `127.0.0.1:4318`: the app's `systa.*` metrics, through `otelcol.exporter.prometheus` to the existing `prometheus.remote_write` (see `docs/readings.md`, "Metrics and OTLP export"). The series have `job="systa-web"`.
- `prometheus.exporter.cadvisor` (job `integrations/docker`, instance `rpi-3`): cAdvisor itself sees the containers by cgroup id only (`id="/system.slice/kiri.service/kiri/<container id>"`). Kiri 0.3.2 ignores `cgroup_parent`, and cAdvisor does not recognise Kiri's cgroup layout. Giving Alloy the socket (group `kiri`) was tried and taken back: it gave no names.
- Container names: `systa-container-names.timer` (root, every minute; `deploy/pi/systa-container-names.sh`) writes the Alloy module `/etc/alloy/container-names.alloy` with one rule per running container, and the config imports it (`import.file "names"`). So the series carry `name` and `image`, which Grafana's Docker dashboards select on. Alloy reloads the module when the file changes; a new container has its name after about two minutes.
- Backups of the config before the changes: `/etc/alloy/config.alloy.before-cadvisor-2026-12-11`, `/etc/alloy/config.alloy.before-otlp-2026-12-11`, `/etc/alloy/config.alloy.before-names-2026-12-11`.

### Deploying

**Systemd unit:** deploy as for `rpi0h` below, with `rpi3h` in place of `rpi0h`.

**Container path**, with `scripts/pi-deploy-image.sh` on the laptop:

1. It builds the jar on the laptop.
2. It builds an arm64 image from `web/Dockerfile.pi`. One image layer per Spring Boot layer, so a code change pushes about 3 MB.
3. It pushes the image through an ssh tunnel to a registry on the Pi's 127.0.0.1:5000.
4. It waits for `/internal/busy` to say idle.
5. It runs the image with Kiri's `docker compose`.
6. It rolls back to the previous tag when the app does not answer in 120 s.

**`systa-deploy`:** the deploy sequence itself lives once, in `deploy/pi/systa-deploy.sh` (`/usr/local/bin/systa-deploy`, root).

1. Refuse while the unit is active.
2. Wait for idle.
3. Set `SYSTA_WEB_IMAGE=<full image ref>` in `/opt/systa-web/.env`.
4. Run `compose up -d systa-web`.
5. Run a 120 s health check.
6. On failure, roll back to the running container's previous image.

- The laptop script calls it over ssh.
- It was installed on rpi3h 2026-12-11, so the laptop script works again.
- The laptop script has not run since.

Setup, rollback and backups are outside the repo.

### Things measured

- The first container from a new image waited about 4 min before Kiri created it (2026-12-09). The likely cause is unpacking the image on the USB stick.
- Later containers from the same image start in under 1 s.
- First reading over the cable, 2026-12-08:
  - Font upload 12 s (was up to 50 s over WiFi).
  - It stopped at step 31, "Tank", "the screen did not settle" (27 changes in 15 s, no text change).
  - The retry 1 min later from "Tank" completed the reading.

## History: the old Pi `rpi0h` (before 2026-12-08, powered off)

> This section is history. `rpi0h` is powered off with `systa-web` and `cloudflared-systa` disabled; never run both Pis.

### The machine

| Item | Value |
|---|---|
| Name | `rpi0h` (`ssh rpi0h`) |
| Model | Pi Zero 2W |
| OS | Debian 13 |
| RAM | 415 MB |
| Java | Temurin JRE 25 in `/opt/jre25` (trixie ships only 21) |

### The network

| Interface | Address | Role |
|---|---|---|
| `wlan0` | 192.168.0.108 | Home WiFi, default route |
| `wlan1` (the rtw89 dongle) | | On `CONTROLLER-WIFI_5G` |

- `wlan1` uses profile `wavlink-5g`, priority 10.
- `wavlink-24g` is kept as fallback.
- Both profiles have `ipv4.never-default yes`.

### The unit

The app runs as systemd unit `systa-web` from the extracted jar in `/opt/systa-web/app/`.

| Setting | Value |
|---|---|
| User | `DynamicUser` |
| JVM flags | `-Xmx180m -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1` |
| Listen address | `SERVER_ADDRESS=192.168.0.108` |
| Port | `SERVER_PORT=8095` |
| Values file | `STOUCH_VALUES_FILE=/var/lib/systa-web/values.json` with `StateDirectory=systa-web` |
| Stop | SIGTERM on stop |
| Our code | `systa-web-1.0-SNAPSHOT.jar` (~3 MB) |
| Dependencies | `lib/` |
| Start time | ~22 s |

- Opening `http://192.168.0.108:8095` from the home LAN starts a reading when one is due.

### Deploying

From `web/`:

1. `./gradlew build`
2. `java -Djarmode=tools -jar build/libs/systa-web-1.0-SNAPSHOT.jar extract --destination build/extracted-N`
3. `rsync -a build/extracted-N/ rpi0h:/opt/systa-web/app/` (usually only the app jar is sent, under a second)
4. `ssh rpi0h sudo systemctl restart systa-web`

### Masked services

| Unit | Why | How to restore |
|---|---|---|
| `wayvnc`, `wayvnc-control` | Masked 2026-12-06 to free memory (about 90 MB) | `sudo systemctl unmask <unit>` |
| `colord` | Same | `sudo systemctl unmask <unit>` |
| `cups` (+ `.socket`, `.path`), `cups-browsed` | Same | `sudo systemctl unmask <unit>` |
| `exim4` | Same | `sudo systemctl unmask <unit>` |
| User units `powerline-daemon`, `xdg-permission-store` | Same | `systemctl --user unmask` |
| `snapclient` | Audio masked too (2026-12-06, for more viewers) | Unmask all audio units to get multiroom audio back |
| User units `pipewire`, `pipewire-pulse` (+ their `.socket`), `wireplumber`, `filter-chain` | Audio masked too (2026-12-06, for more viewers) | Unmask all audio units to get multiroom audio back |

- `vm.swappiness = 10` in `/etc/sysctl.d/99-systa-web.conf` (was 60) keeps the app in RAM.

### Limits that were hit

**`TasksMax`:** the unit's `TasksMax=218` was hit by viewers (2026-12-06). Since then:

- Requests run on virtual threads (`spring.threads.virtual.enabled`).
- Atmosphere's push pools are capped at 10 + 10 threads.
  - They are init parameters on the Vaadin servlet, `Application.atmosphereThreadLimits`.
  - Atmosphere ignores application properties and servlet context parameters for them.
- Only the lock holder is sent the live screen.
- Load numbers in `loadtest/README.md`.

**`/tmp`:** never copy to the Pi's `/tmp`. It is a 208 MB tmpfs in RAM, and filling it starved the app (swap full).
