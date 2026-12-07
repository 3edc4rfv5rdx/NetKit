# CLAUDE.md

Guidance for Claude Code in this repository. `AGENTS.md` holds the build set and
the general working rules; read it too. This file adds what is particular to
NetKit, and the rules the user has given in other projects, so they need
not be learned again here.

## What this is

Network tools for Android in one app: the current connection on the home
screen (public IP large on top, Wi‑Fi details, addresses, DHCP), then ping,
traceroute, MTR, Wi‑Fi analyzer, LAN scanner, port scanner, DNS lookup and IP
calculator as tiles. Kotlin + Compose, minSdk 30, no Play Services. Updater
and About come from `../shared`. Backlog: `ADD/todo.md` (not tracked).

No raw sockets and no root: everything that probes a host runs the system's
`/system/bin/ping` (iputils-s20121221 on the user's phone and the emulator).
The emulator answers every TTL-limited probe with "Destination Host
Unreachable" from 10.0.2.2, so traceroute and MTR can only be seen on a phone.

## Where things are

- `Net.kt` — Android-free helpers (masks, IP literals, Wi‑Fi band/channel,
  durations); `IpCalc.kt`, `Ping.kt`, `Trace.kt` — the tools' pure logic, all
  covered by JVM tests.
- `SystemPing.kt` — the one way to run ping: `pingLines` (cancellable stream),
  `runPingToEnd`, `probeHops` (path discovery shared by traceroute and MTR),
  `resolveHost`, `reverseName`. Do not start ping any other way.
- `Connection.kt` + `ConnectionViewModel` — the home screen's block.
- `ui/Common.kt` — theme, `InfoRow`, `ClearButton`, `accentSegmentedColors`,
  dialogs. `ui/HostField.kt` — `HostField`, `HostRow`, `ResolveNamesRow`,
  `hostNote`. Look here before writing any new widget.
- View models write state only on the main thread inside the run's own job;
  stopping a run is cancelling that job.

## UI rules the user set

- Large type everywhere (theme scaled 1.15; result rows `bodyLarge`). No grey
  text: only black or white, accent and error colours.
- Buttons must be seen: the picked choice filled with the accent; the main
  action a round accent button. A status differs by a filled shape, not by
  the hue of a thin outline.
- Every text field has an X that clears it (`ClearButton`).
- Host fields offer the last 10 hosts that resolved, filtered as one types —
  one history for all tools.
- Leaving a tool's screen stops its run.
- Launcher icon: white foreground on the shared `#013895` plate.

## Rules from the user's other projects

Working:
- A question is answered, not acted on. A remark stating a fact is not a
  change request; if a message reads two ways, ask in one line before editing.
- Take the wording literally. Change only what was described: no side
  decisions about persistence, scrolling, resets or layout. When a new
  decision replaces an old rule, drop the old rule entirely.
- Diagnose first and say the diagnosis; an edit is not the first move.
- Finish the whole behaviour: cancel, stop, retry, offline and error paths.
- Before writing shared behaviour, read the files above and `../shared`;
  an empty grep is a claim to check with a second tool.
- Never swallow an exception in a user-facing flow: show or log its cause.
- Pure logic stays out of composables, so the JVM tests reach it.
- Experiments go on the emulator, never on the user's phone, unless asked.
- The user builds and installs release builds only; never build, install or
  run Gradle, and do not ask for a build after every change — "not built" in
  a word is enough.

Reporting:
- Short: the outcome in a few sentences, no lists of mechanics or files. When
  a feature is done, say so and ask whether to commit.
- Commit messages: one short subject line.

Text:
- UI strings short; every one in en, ru and uk at once; no punctuation in
  string resources (it is added in code). Menu labels never read as variants
  of each other.
- Everything in the repository is English, CHANGELOG lines one short sentence.
