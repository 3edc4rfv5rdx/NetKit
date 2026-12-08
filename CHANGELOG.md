# CHANGELOG
> Newest entries on top.
> N=new feature, E=error fix, F=fine-tune, R=refactor, I=infrastructure

## Unreleased
## v0.1.30 (2026-12-08)
- I: README rewritten short, covering every tool.
- F: LAN scanner: device icon colours lifted on the dark theme so indigo and brown stay visible.
- N: LAN scanner: found devices are asked for their model over UPnP or their web page, more ports are tried on them, and NAS and camera kinds are told apart.
- N: HTTP/SSL check: each redirect with status, time and server, and the final host's certificate with its dates and trust.
- N: Whois beside DNS lookup on the DNS/Whois screen: referrals followed from IANA, main fields above the full reply.
- N: Wake-on-LAN: a magic packet to a MAC on the local network; machines sent to are kept for a tap.
- F: LAN scanner: a device can be handed to DNS lookup for its name.
- I: The full build prints the time it finished.
- F: Text fields: the X leaves the cursor in the field, and a tool opens with the cursor in its field, keyboard down.
- N: DNS lookup: every record type of a domain or the PTR of an address, from the network's resolver, 1.1.1.1 or 8.8.8.8.
- F: Leaving ping, traceroute, MTR or the port scanner clears its results; the LAN scanner keeps its list.
- N: Port scanner: common ports, 1–1024, all or a typed list, with open ports named by service; the LAN scanner hands a device to it.
- F: LAN scanner: device icons in a colour per kind; Android shown as the robot.
- F: Ping: jitter on its own full-width line instead of wrapping into three.
- F: LAN scanner: back from a tool returns to the same place in the list.
- F: LAN scanner: the device menu is tinted with the accent.
- F: LAN scanner: each device shows an icon for what it likely is (Windows, Linux, Mac, iPhone, Android, printer, TV, router).
- F: LAN scanner: percent scanned beside the progress bar.
- N: LAN scanner: devices on the subnet by ping and TCP, named by mDNS, NetBIOS and reverse DNS; a tap opens ping, traceroute or MTR on one.
- F: Wi‑Fi analyzer: a dashed line marks the middle of each network's channel on the graph.
- F: Wi‑Fi analyzer: two fingers stretch the channel graph sideways, remembered per band.
- F: Wi‑Fi analyzer: tapped networks alone on the graph, an All networks button, channels drawn wide with sideways scroll.
- N: Wi‑Fi analyzer: networks by band on a channel graph and in a list with signal, channel, width, security and standard.
- I: CLAUDE.md gathers the project map and the rules from the other projects; AGENTS.md gains the criticism and README-with-the-feature rules.
- F: No grey text: secondary lines, labels and hints are black or white.
- N: A tick for reverse-DNS names in ping, traceroute and MTR, shared by the three; ping shows the target's name beside its address.
- N: MTR: every hop on the path pinged once a second, with loss and last, average, best and worst round trip.
- R: Ping, traceroute and MTR read ping through one cancellable stream, and traceroute and MTR find the path with one shared routine.
- N: Connection block: public IP in large type; Wi‑Fi signal, speed, frequency and channel, standard, BSSID and name (with location access), DHCP server and lease, device name.
- N: Traceroute: every hop with its address, name, round trip and loss, probed several at a time.
- F: An X at the end of the host and calculator fields empties them.
- F: All text a step larger; the tool tiles are two to a row, each name on one line under its icon.
- F: The public IP is the first line of the connection block.
- N: Ping: the last 10 hosts in a drop-down that narrows as you type, count (∞ by default, 3, 10, 60) and interval on accent-filled buttons, live loss, jitter and min/avg/max, a bar chart of the last round trips, and every probe listed.
- F: Result rows give the value the rest of the line, so each part of a split shows its host count and range and its broadcast alike, label left and value right.
- F: Darker light-theme background, so the cards stand out.
- F: Round −/+ in the accent colour for the split; the launcher icon is all white.
- N: IP calculator splits the subnet into smaller ones and lists every part with its hosts and broadcast.
- N: IP calculator: network, mask, wildcard, broadcast, host range and count, class, kind of range, and binary form, opening on the phone's own network.
- N: Home screen: the current connection (network, Wi‑Fi link, local and public IP, mask, gateway, DNS) over tiles for the eight tools.
- I: The project is set up from the template: build scripts, updater and About, settings, and the launcher icon.
