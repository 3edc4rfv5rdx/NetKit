# NetKit

**Network tools for Android in one app: your addresses at a glance, ping, traceroute, MTR, Wi‑Fi, LAN and port scans, DNS and an IP calculator.**

![Android 11+](https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

Work in progress: the home screen, ping, traceroute, MTR, the Wi‑Fi analyzer, the LAN scanner and the IP calculator work, the other tools are not built yet.

## Home screen

- **Connection**: the public IP in large type on top; on Wi‑Fi the signal (dBm
  and %), link speed, frequency and channel, standard (Wi‑Fi 4/5/6/6E/7), and
  the router's BSSID; local IPv4 with its mask, global IPv6, gateway, DNS
  servers, Private DNS when in use, the DHCP server and lease, and the phone's
  name. Read again whenever the network changes and on the refresh button. A
  long press selects an address to copy. The Wi‑Fi name and BSSID need the
  location permission (Android's rule); a button asks for it.
- **Tools**: Ping, Traceroute, MTR, Wi‑Fi analyzer, LAN scanner, port scanner,
  DNS lookup and IP calculator, as tiles two to a row under the connection.
- **Ping**: a host by name or address, until stopped or 3, 10 or 60 times, every
  1, 0.5 or 0.2 s. Sent, received, loss, jitter and min/avg/max as it goes, the
  last 60 round trips as bars (a lost one in red), and every probe with its TTL
  and time, newest on top. Runs the phone's own `ping`; leaving the screen stops
  it. The last 10 hosts that resolved drop down under the field, narrowed to
  those matching what is typed.
- **Traceroute**: the path to a host, hop by hop, up to 30. Each router's
  address, its reverse-DNS name, and its round trip and loss from three pings
  straight at it; a hop that stays silent shows as no answer, the destination
  in the accent colour. Several hops are probed at once, so a silent router
  costs one second, not one per hop. Built on the phone's `ping` with a TTL.
- **MTR**: the path found as traceroute finds it, then every hop on it pinged
  once a second until stopped: loss (red when there is any) and the last,
  average, best and worst round trip, hop by hop. A hop silent on the way stays
  silent.
- **Names**: a tick under the host field turns reverse-DNS names on or off
  for ping, traceroute and MTR at once; off, they stay numeric.
- **Wi‑Fi analyzer**: the networks around, band by band (2.4, 5, 6 GHz): a
  graph of the channels where each network is a hill as wide as its channel
  and as high as its signal, and a list, strongest first, with level, channel,
  width, security, standard and MAC; the network you are on is marked. Tap networks
  to see only them on the graph; All networks brings back the rest. The graph
  scrolls sideways so neighbouring channels stand apart, and two fingers
  stretch or squeeze it; each band keeps its stretch. Scans
  every 30 seconds while open, Android's limit; needs location access and
  location turned on.
- **LAN scanner**: the devices on your Wi‑Fi or Ethernet subnet (a subnet
  wider than /22 is cut to the /24 around the phone). Each address gets a
  ping and TCP connects to ports 80, 443, 22, 445, 8080 and 62078 at once, so
  a device that ignores ping is still found; names come from mDNS, NetBIOS and
  reverse DNS. The phone and the gateway are marked, and each device has an icon
  for what it likely is, guessed from its names, ports and ping TTL. A tap on a device opens
  ping, traceroute or MTR on it. No MAC addresses: Android keeps the ARP table
  from apps.
- **IP calculator**: an address with a prefix or a mask, worked out as you
  type: network, mask, wildcard, broadcast, first and last host, host and
  address counts, class, the kind of range (private, carrier NAT, loopback …),
  and the address and mask in binary with the network bits in colour. It opens
  on the phone's own network; /31 and /32 are counted as RFC 3021 has them.
  Under it the subnet splits into smaller ones (− and + pick the prefix): each
  part with its host range and broadcast, the one holding the address outlined.
- **Settings** (⋮ menu): theme, colour, language (English, Русский,
  Українська), and the update check at launch.

## Privacy

The public IP is asked of [ipify](https://www.ipify.org/) each time the app comes
to the front and whenever the network changes; nothing but the request itself is
sent. Location access, if granted, is used only to read the Wi‑Fi name; no
position is read. The check for a newer version goes to the home server in the local network
and can be turned off. The app's data is left out of cloud backups and device
transfers.

## Build

```bash
./00-MakeAll.sh     # signed release build, installed on the emulator and the phone
./05-Lint.sh        # Android Lint; app/lint.xml leaves out the shared modules
./06-Test.sh        # unit tests
```

Requires JDK 21 and the Android SDK (compileSdk 36). Release signing reads
`~/.my-safe/key.properties`. Without it the build still works, but the APK is unsigned.

The in-app updater and the About dialog are compiled from
`../shared/updater` and `../shared/about`. Clone the shared repository next to this one.

## License

[GNU General Public License v3.0](LICENSE).

## Note

This codebase was developed with the help of artificial intelligence tools.
