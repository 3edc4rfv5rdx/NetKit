# NetKit

**Network tools for Android in one app: your connection at a glance, ping, traceroute, MTR, Wi‑Fi analyzer, LAN and port scanners, DNS/Whois, HTTP/SSL check, Wake-on-LAN and an IP calculator.**

![Android 11+](https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

No root, no ads, no account. Everything that probes a host runs the phone's own `ping` or plain sockets.

## Tools

- **Connection** (home screen): public IP in large type; Wi‑Fi signal, speed, channel and standard; local IPv4 and IPv6, gateway, DNS, DHCP lease.
- **Ping**: count and interval to pick, loss, jitter, min/avg/max and a chart of the last round trips.
- **Traceroute** and **MTR**: the path hop by hop, with names, round trips and loss.
- **Wi‑Fi analyzer**: networks by band on a channel graph and in a list.
- **LAN scanner**: devices on the subnet by ping and TCP, named by mDNS, NetBIOS, DNS and UPnP, with model and kind (phone, PC, printer, TV, NAS, camera …). A tap hands a device to ping, traceroute, MTR, the port scanner or DNS.
- **Port scanner**: common ports, 1–1024, all or a typed list; open ports named by service.
- **DNS/Whois**: every record type of a domain or the PTR of an address, from the network's resolver, 1.1.1.1 or 8.8.8.8; Whois with its referrals followed.
- **HTTP/SSL**: the redirect chain with status and time, and the certificate with its issuer, dates and trust.
- **Wake-on-LAN**: a magic packet to a MAC; machines are kept for one tap.
- **IP calculator**: subnet details, binary form and splitting into smaller subnets.

Host fields remember the last 10 hosts for every tool. English, Русский, Українська.

## Privacy

Nothing leaves the phone except what a tool is asked to do: the public IP comes from [ipify](https://www.ipify.org/), Whois goes to whois.iana.org and the servers it refers to, DNS to the server picked. The LAN scanner sends one UPnP search to the local network. Location access, if granted, is used only for the Wi‑Fi name. The update check goes to the home server and can be turned off.

## Build

```bash
./00-MakeAll.sh     # signed release build, installed on the emulator and the phone
./05-Lint.sh        # Android Lint
./06-Test.sh        # unit tests
```

Requires JDK 21 and the Android SDK (compileSdk 36). The updater and About dialog come from `../shared`; clone it next to this repository.

## License

[GNU General Public License v3.0](LICENSE).

## Note

This codebase was developed with the help of artificial intelligence tools.
