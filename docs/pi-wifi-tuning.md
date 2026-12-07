# Pi WiFi tuning (controller link on wlan1)

Changes made on the Raspberry Pi (`rpi0h`) to the controller link only. `wlan0` (home WiFi, ssh, the app) was not touched.

## Readings on 2026-12-07, about 23:40, before any change

| Item | Value |
|---|---|
| Driver | `rtw89_8851bu` (USB) |
| Link | channel 36 (5180 MHz), 80 MHz wide, txpower 23 dBm |
| Signal | **-84 dBm** (NetworkManager: 36 %), rx bitrate 6 Mbit/s, tx bitrate 51.6 Mbit/s |
| Beacon loss counter | **10630** in 123554 s connected (about 34 h) |
| rx drop misc | 6941 |
| tx retries / tx failed | 0 / 0 |
| Power save | **on** (profile `wavlink-5g`: `802-11-wireless.powersave 0 (default)`, no global NetworkManager override) |
| Kernel log today | no `wlan1`, `rtw89`, beacon or deauth lines |
| Load / memory | load 0.00; 415 MB RAM, 82 MB free, 129 MB available; swap 180 of 407 MB used |

## Changes

| When | Change | Revert |
|---|---|---|
| 2026-12-07 ~23:40 | WiFi power saving off in the profile: `sudo nmcli connection modify wavlink-5g 802-11-wireless.powersave 2` (was `0`, the default, which left it on) | `sudo nmcli connection modify wavlink-5g 802-11-wireless.powersave 0` |
| 2026-12-07 ~23:40 | Power saving off on the running link: `sudo /usr/sbin/iw dev wlan1 set power_save off` (was `on`). Lost at the next reconnect, where the profile setting above applies | `sudo /usr/sbin/iw dev wlan1 set power_save on` |

Checked after the change: `iw dev wlan1 get power_save` shows `off`, wlan1 and wlan0 both stay connected. No reconnect, no reboot, no driver reload, `systa-web` not restarted.

`iw` is in `/usr/sbin`, not on the normal user's `PATH`.
