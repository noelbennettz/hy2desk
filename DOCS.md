# Hy2desk documentation

Hy2desk is a Hysteria 2 desktop client for Windows, macOS and Linux. It is
deliberately small: one protocol, one share link per profile, one power button,
and local HTTP and SOCKS5 proxies instead of a TUN device. This file covers
everything the README leaves out. A release keeps the documentation it shipped
with at its tag.

## Contents

- [Features in detail](#features-in-detail)
- [Settings](#settings)
- [Profile fields](#profile-fields)
- [Languages](#languages)
- [How it works](#how-it-works)
- [Repository layout](#repository-layout)
- [Building and tooling](#building-and-tooling)
- [Bundled core](#bundled-core)
- [Scripts](#scripts)
- [Continuous integration and releases](#continuous-integration-and-releases)
- [Release procedure](#release-procedure)
- [Security notes](#security-notes)
- [Troubleshooting and diagnostics](#troubleshooting-and-diagnostics)
- [FAQ](#faq)
- [Credits and licences](#credits-and-licences)

## Features in detail

**Profiles.** A profile is a Hysteria 2 server plus its share-link fields:
name, host, port, password, SNI, obfuscation password, certificate policy,
Brutal bandwidth hints and QUIC fast open. Multiple profiles are supported;
re-importing the same node updates the existing entry instead of adding a
duplicate (the same `ProfileMerge` rules as Hy2droid). The profile carrying an
active session (connecting, connected or disconnecting) cannot be deleted;
disconnect first, then delete it. While disconnected any profile, including the
selected one, can be deleted after confirmation and the selection moves on.

**Adding a profile.** Four ways, all leading to the same dialog:

- paste a `hysteria2://` (or `hy2://`) link into the link box; the dialog also
  fills itself from the clipboard when the clipboard already holds a link;
- paste from the clipboard (`Paste from clipboard`); a whole chat message is
  scanned for the first link;
- open a link from the browser or another app (`hysteria2://` / `hy2://` are
  registered URL schemes);
- enter the fields manually in the editor.

Links that ask for something the app cannot honour — another obfuscation type,
`pinSHA256`, ECH — are rejected rather than imported with that part silently
dropped. QR scanning is not in V1: desktop camera capture brings extra
cross-platform problems and is left out until there is a good solution.

**Sharing a profile.** Each profile's ⋮ menu has *Share*: it opens a dialog like
Hy2droid's share dialog with the profile's canonical `hysteria2://` link rendered
as a scannable QR code (240 dp, ZXing core, error correction M), the link text
selectable below it, and *Copy* / *Close* buttons. *Copy* puts the link on the
clipboard and closes the dialog with the *Link copied* notice. The QR code and
link carry the profile password, so treat the dialog as a secret.

**Compact mode by default.** The home screen shows the connection state, the
active profile name, the profile list and the power / add buttons. Server
address, live traffic and latency numbers are hidden until you turn on the
matching switch under Settings → Display or run a latency test. When *Show
server address* is on, the address appears both on the connected status card and
under the profile name in the profile list; live traffic adds its speed row to
the status card, and a measured latency adds a latency metric. With all of them
off, the connected card shows only the state and active profile name. Nothing
else moves or pops up on its own. The power button is dim while idle and lights
up in the accent colour while connecting or connected, matching Hy2droid.

**Connection.** Pressing the power button starts the bundled Hysteria core with
a generated YAML (`lazy: true`, same layout as Hy2droid), waits for its local
listeners, marks the app Connected and points the system HTTP proxy at the
counting relay. On a normal launch, with *Connect automatically on launch*
enabled (on by default), Hy2desk starts that same sequence for the last selected
profile immediately; opening a `hysteria2://` / `hy2://` link skips auto-connect
and opens the Add a server dialog instead. With *Start minimized to tray* on (the
default), any launch stays in the tray without opening the window; when that
setting is off, the tray is unavailable, there are no profiles yet, or a link
launched the app, the window is shown instead. The QUIC handshake itself happens on the first request, so
"Connected" means "the core is ready". Core output is watched while connected:

- `connected to server` clears any earlier hint;
- recognised error lines (bad password, TLS failure, name resolution, timeout,
  wrong port, obfuscation mismatch) become a plain-language hint under the
  status card without dropping the connection — the core retries on the next
  request, just as a lazy Hysteria client normally does;
- clicking another profile while connected switches to it: the current session
  is torn down and a new one is built for the clicked profile (the same
  behaviour as Hy2droid);
- a background connection (login start, or the reconnect after a core exit)
  treats a failed start as transient: it stays in Connecting, emits no
  notification and retries after 2 s, 5 s, 10 s and then every 30 s until
  connected or the user disconnects; a manual connect from the power button
  reports the failure after one immediate second try;
- if the core exits unexpectedly, the system proxy is restored and the app
  reconnects in the background with the same growing delays; when no profile is
  left to reconnect to, it moves to a connection error and shows a
  notification instead; selecting a different profile clears that error back to
  idle.

**Local proxies.**

| Listener | Default address | Notes |
| --- | --- | --- |
| HTTP proxy | `127.0.0.1:8080` | Used by the system proxy; supports plain HTTP and CONNECT |
| SOCKS5 | `127.0.0.1:1080` | For apps where you set a proxy manually; TCP and UDP associate |

- Both prefer the default ports and move to the next free port (8080 → 8081 …,
  1080 → 1081 …) when one is taken. Settings shows the ports actually in use and
  has a copy button for each address.
- Listeners bind `127.0.0.1` only. They require **no username or password**: a
  browser following the system proxy cannot answer a 407 prompt, and the
  Hy2droid rule of per-session credentials would make the three-step promise
  fail. Any local process that can reach loopback can use the tunnel while it is
  connected; see [Security notes](#security-notes).
- The advertised ports belong to Hy2desk's counting TCP relay, which forwards
  raw bytes to the core's internal HTTP and SOCKS5 listeners on random loopback
  ports. Forwarding raw TCP leaves both protocols untouched and gives exact
  upload / download byte counts for the optional Live traffic display. SOCKS5
  UDP associate is answered by the core with its own address and bypasses the
  relay, so UDP is not counted.

**System proxy.** While connected, with *Set system proxy automatically* on
(and the desktop supported), Hy2desk snapshots the current system proxy settings
to `proxy-state.json`, points the HTTP (and HTTPS) proxy at `127.0.0.1:<http
port>` and leaves everything else alone. The snapshot is restored on disconnect,
on core exit, when the app quits, and on the next launch if the previous run was
killed before it could restore (a crash, a power cut, a force quit). A failed
apply rolls back immediately and is retried at 2 s, 5 s, 10 s and 30 s while
still connected; after the last attempt a non-blocking hint shows the address to
set manually. If a restore fails, `proxy-state.json` is kept and Settings shows
a *Reset system proxy* row that retries restoring only the values captured before
Hy2desk changed anything.

With *Split traffic with a PAC script* also on, the system proxy is set to an
auto-config URL served on loopback (`http://127.0.0.1:<ephemeral>/proxy.pac`)
instead of a manual HTTP proxy. The PAC always returns `DIRECT` for `localhost`,
private/single-label/local-suffix hosts, and returns `PROXY
127.0.0.1:<http-port>` for everything else unless the destination matches the
chosen *Direct list*: Local only (the default, no country list), China mainland
(v2fly/domain-list-community `cn`, about 9,200 suffixes and TLDs), Iran
(`category-ir`, about 380) or Russia (`category-ru`, about 2,500), generated by
`scripts/gen-pac-domains.py`. The PAC server lives only for the connected
session and is stopped with the proxy restore. Switching the option or list
while connected restores the previous snapshot and re-applies in the new mode.
Apps that ignore the system proxy still bypass both modes.

- **Windows**: `HKCU\Software\Microsoft\Windows\CurrentVersion\Internet
  Settings`, values `ProxyEnable`, `ProxyServer`, `ProxyOverride`, `AutoConfigURL`
  (the existing bypass list is preserved; `<local>;localhost;127.*` is used when
  none exists), followed by the WinINET settings-changed broadcast. PAC mode sets
  `AutoConfigURL` and turns `ProxyEnable` off; restore puts saved values back and
  deletes keys that were absent. No administrator rights are needed.
- **macOS**: `/usr/sbin/networksetup` for every enabled network service; web and
  secure web proxy settings plus the auto-proxy URL/state are captured per
  service and restored exactly, including services that had no proxy before
  (their address is cleared again before the switch is turned off). PAC mode
  sets the auto-proxy URL and state and turns the manual proxies off.
- **Linux**: GNOME (`gsettings`, schema `org.gnome.system.proxy`, HTTP and HTTPS
  hosts/ports, `autoconfig-url`, authentication switched off, mode `manual` or
  `auto`) or KDE (`kwriteconfig6`/`kioslaverc` `Proxy Settings` group:
  `ProxyType` 1 manual / 2 PAC, `httpProxy`, `httpsProxy`, `ftpProxy`,
  `Proxy Config Script`). Other desktops are reported as unsupported: the app
  still runs the local proxies and Settings shows the address to copy.

**Tray, window and desktop integration.**

- A tray icon shows three states on the UI's power-symbol tile: off (grey
  glyph and badge), connected (blue tile, accent glyph, green badge) and
  connecting / error (amber glyph and badge). The tray menu is built from the
  same tree on all platforms: a status header (`Connected · Home`), Connect /
  Disconnect, a Switch profile submenu with a check mark on the profile in use,
  Open window, Settings… and Quit. Windows and macOS use AWT's native menus; on
  Linux the tree is rendered by a real GTK3 menu (Adwaita look) through JNA,
  falling back to AWT `PopupMenu` when GTK is unavailable. The Linux menu opens
  at the pointer on right click; a left click toggles the main window and a
  double click brings it forward. macOS shows the menu when the menu bar icon is
  clicked.
- Closing the window hides it to the tray (*Close window to tray*, on by
  default; the AWT window is hidden explicitly so the close button also works
  after a hidden-to-tray start). The main window starts at 430×640, is resizable, and remembers its
  last size and position (`window` in `settings.json`); bounds saved on a screen
  that is no longer attached are clamped back onto the current desktop. On
  Wayland the compositor chooses top-level positions, so only the size is
  restored and `positionSaved` is stored as false. The title bar is the native
  one, titled `Hy2desk`. On GNOME, startup checks for an enabled
  AppIndicator/status-notifier extension; when none is present the app treats
  the tray as unavailable, disables *Close window to tray* and quits when the
  window closes instead of hiding with no way back. Where a tray is available,
  launching the app again also brings a hidden window back.
- Only one instance runs. A second launch hands its `hysteria2://` argument to
  the first instance through `pending-link.txt` and exits; opening a link while
  the window is hidden brings it back with the Add a server dialog prefilled.
  A second launch without a link asks the first instance to show its window.
- On Linux, the first launch from the packaged app also writes a per-user
  `.desktop` entry (`~/.local/share/applications/hy2desk.desktop`) with the app
  icon and `StartupWMClass` so GNOME assigns the window its icon, and registers
  the `hysteria2` / `hy2` URL schemes. macOS declares the schemes in Info.plist
  and receives them through the AWT open-URI handler (Apple Event), both when
  the app is already running and when the link launches it.
- Opening a link imports nothing until you press **Import** in the dialog.
- *Start on login* writes a per-user entry: Windows `HKCU\...\Run`, a macOS
  LaunchAgent (`us.leaf3stones.hy2desk.plist`), or an XDG autostart file on
  Linux. It is only available from the packaged app, and the entries are
  rewritten on launch so format changes reach existing installs. Entries pass no
  extra arguments; whether a launch opens hidden in the tray is controlled by
  *Start minimized to tray* for manual and login launches alike.
- Notifications appear only for a manual connection failure or a core exit with
  no profile left to reconnect to, never for a successful connection or for a
  transient background failure being retried. Windows and macOS use the tray
  notification (a click
  opens the main window). Linux uses `notify-send` when libnotify is installed:
  newer builds run it with `--wait --action=default=…` so selecting the action
  opens the main window, while older builds fall back to a plain notification;
  without notify-send the tray balloon is used.

**Latency testing.** *Test latency* on a profile's ⋮ menu starts a throwaway
core (`lazy: true`, reserved loopback ports), sends a `generate_204` request through
its local HTTP proxy and reports the time to the first response byte; the
hostname is resolved by the server. The temporary core is killed and its config
deleted afterwards. *Test latency on launch* does the same for profiles without
a result at startup and sorts the list fastest first.

**Diagnostics.** The Diagnostics screen shows the redacted raw output of the
current or last core run, the current plain-language problem hint, and an
**Export logs** button. Export writes a zip under the user config directory
(`exports/hy2desk-logs-<timestamp>.zip`) containing `app.log`, up to five recent
core logs, the redacted session YAML when a session exists, and `environment.txt`
(version, OS, core platform, Java version, system-proxy support, settings). The
app log is rotated at 2 MB.

## Settings

Compact mode is the default, matching Hy2droid: every detail switch starts off.

| Group | Setting | Default | Meaning |
| --- | --- | --- | --- |
| Display | Show server address | Off | Show host and port on the status card and under the profile name in the profile list |
| Display | Live traffic | Off | Show upload / download speed on the status card (from the counting relay) |
| Display | Test latency on launch | Off | Measure profiles without a result when the app opens and sort fastest first |
| Display | Theme | Follow system | Follow system / Light / Dark |
| Display | Language | System default | Follow the system locale, or pick one of the seven UI languages |
| System proxy | Set system proxy automatically | On | Snapshot, apply and restore the system proxy as described above |
| System proxy | Split traffic with a PAC script | Off | Use the loopback PAC URL: local hosts and the chosen direct list go direct, the rest through the proxy |
| System proxy | Direct list | Local only | Country/region list for PAC direct routing: Local only, Mainland China, Iran, Russia (shown when PAC is on) |
| System proxy | HTTP proxy | `127.0.0.1:8080` | Actual port in use + copy button; read-only |
| System proxy | SOCKS5 | `127.0.0.1:1080` | Actual port in use + copy button; read-only |
| General | Connect automatically on launch | On | Connect to the last selected profile when the app opens; skipped when launched with a share link |
| General | Start on login | Off | Per-user login item (packaged app only) |
| General | Start minimized to tray | On | Launches stay in the tray with no window (disabled without a tray; falls back to showing the window without profiles or with a link) |
| General | Close window to tray | On | Hide to tray instead of quitting (disabled when there is no tray) |
| General | Core diagnostics and log export | — | Opens the Diagnostics screen |
| General | About Hy2desk | — | Version, source and Releases links, plain-text storage note, third-party licences |

Latency display: the manual latency result always appears on the profile row
after a test; *Test latency on launch* only controls automatic measurement and
sorting. Neither shows the server address — that stays behind *Show server
address*.

Settings and the remembered window bounds are saved in `settings.json` in the
user config directory. On desktops where automatic system proxy is unsupported,
the switch is disabled and the manual address stays available; a failed snapshot
restore adds *Reset system proxy* to the system-proxy group. The About screen
links to the Releases page and notes that profiles and passwords are stored in
plain text in the user config folder.

## Profile fields

| Field | Share-link parameter | Notes |
| --- | --- | --- |
| Name | fragment (`#name`) | Defaults to the host for a new link; blank names fall back to the host in the editor |
| Server | host | IPv4, IPv6 (with or without brackets) or hostname; normalised before saving |
| Port | port | 1–65535, default 443 |
| Auth / password | userinfo | The Hysteria 2 password |
| SNI | `sni` | Blank lets the core derive it from the server |
| Obfuscation password | `obfs=salamander` + `obfs-password` | Blank means no obfuscation; other `obfs` types are rejected |
| Allow insecure certificate | `insecure=1` (also `true`) | Skips TLS verification; shows a warning in the editor and on the connected status card |
| Brutal congestion control | `up` / `upmbps`, `down` / `downmbps` (third-party links) | Explicit switch plus upload/download Mbps; use about 80% of measured speed |
| QUIC fast open | — | On by default; accepts each connection without waiting for the server to confirm the destination |

Links using `pinSHA256` or `ech` are rejected with "Not a valid hysteria2
link" instead of being partially imported. Sharing a profile shows the
canonical `hysteria2://` link built by the same codec (auth and name
percent-encoded, `+` kept literal) as a QR code and selectable text; *Copy* copies
it to the clipboard.

`profiles.json` stores these fields in plain JSON in the user config directory;
passwords are not encrypted (see [Security notes](#security-notes)).

## Languages

The UI ships seven languages, aligned with Hy2droid: English (base), 繁體中文
(zh-TW), 简体中文 (zh-CN), Français, Español, العربية (right-to-left layout) and
Русский. The base strings and both Chinese catalogues are complete. The French,
Spanish, Arabic and Russian catalogues reuse Hy2droid's translations for shared
strings; desktop-only strings fall back to English until translated. Language
files live in `desktopApp/src/main/resources/i18n/<locale>.json`.

## How it works

```
UI (Compose for Desktop, Material 3)
 │  StateFlow: profiles, settings, tunnel state, stats, latency, logs
 ├─ LocalProxy (counting relay)
 │    127.0.0.1:8080 ─┬─ raw TCP ─▶ core HTTP listener (random loopback port)
 │    127.0.0.1:1080 ─┴─ raw TCP ─▶ core SOCKS5 listener (random loopback port)
 ├─ PacServer: loopback http://127.0.0.1:<port>/proxy.pac (split-routing mode)
 │    └─ PacScript: private/local hosts + chosen v2fly country list direct, rest proxy
 ├─ CoreProcess: session YAML ─▶ hysteria -c <file> ─▶ read merged stdout/stderr
 ├─ LatencyProbe: throwaway core + generate_204 via its local HTTP proxy
 ├─ SystemProxyManager: snapshot → apply → restore, proxy-state.json
 ├─ platform: tray, autostart, deep links, single instance
 └─ data: profiles.json, settings.json, proxy-state.json, logs/, exports/
```

**State machine.** `Idle → Connecting → Connected → Disconnecting → Idle`, with
`Error(message)` when the core cannot be started, never listens, or exits
unexpectedly. While `Connected`, core problems are non-blocking hints rather than
state changes. Pressing the power button in `Error` retries the connection.

**Connect sequence.** Pick the selected profile → reserve two loopback ports →
write `session.yaml` (mode 0600 on POSIX) in the cache directory → release the
ports immediately before starting the core → wait up to 10 seconds for both
internal HTTP and SOCKS5 listeners to accept TCP and for the core to stay alive
after a 200 ms settle check (if a port was lost to another process the core
exits on bind failure and the whole attempt is retried once with fresh ports) →
bind the counting relay on preferred ports 8080 / 1080 → mark `Connected` →
apply the system proxy when enabled.

**Disconnect sequence.** Restore the system proxy if applied → stop the relay →
SIGTERM the core, wait 3 seconds, SIGKILL if needed → delete the session YAML →
clear the active profile and hints.

**Data directories.**

| Platform | Config (`profiles.json`, `settings.json`, `proxy-state.json`, `logs/`, `exports/`) | Cache (`session/`, `bin/`) |
| --- | --- | --- |
| Windows | `%APPDATA%\hy2desk\` | `%LOCALAPPDATA%\hy2desk\` |
| macOS | `~/Library/Application Support/hy2desk/` | `~/Library/Caches/hy2desk/` |
| Linux | `$XDG_CONFIG_HOME/hy2desk/` (default `~/.config/hy2desk/`) | `$XDG_CACHE_HOME/hy2desk/` (default `~/.cache/hy2desk/`) |

`HY2DESK_CONFIG_DIR` and `HY2DESK_CACHE_DIR` override both for development and
tests. JSON writes are atomic (temporary file then rename).

## Repository layout

| Path | Contents |
| --- | --- |
| `shared/` | Pure Kotlin data layer ported from Hy2droid: `Profile`, `HysteriaUri`, `HysteriaConfigBuilder`, `ProxyCredentials`, `CoreDiagnosis`, `Redact`, `ProfileMerge`, `ProfileOrdering`, plus their JVM unit tests |
| `desktopApp/` | Compose Multiplatform desktop app: UI, core process, counting relay, latency probe, system proxy, desktop integration, storage, i18n (7 locales), icons, licence text |
| `desktopApp/src/main/kotlin/.../platform/` | `SystemProxy` (Windows / macOS / Linux), `Autostart`, `DeepLink`, `SingleInstance`, `TrayMenu`, `TraySupport`, `Notifier` |
| `desktopApp/src/main/kotlin/.../ui/` | Compose screens, theme, icons, `QrCode` (ZXing matrix), `ShareDialog` (QR + link + copy) |
| `desktopApp/src/test/` | End-to-end proxy test, opt-in system-proxy test, store/font/menu/port/QR tests, test-only certificate |
| `core/core.properties` | Pinned Hysteria 2 release and SHA-256 for Linux, Windows, macOS arm64 and x64 |
| `scripts/` | `core.sh`, `gen-icons.py`, `gen-pac-domains.py`, `patch-deb-desktop.sh`, `check-style.sh`, `check-docs.sh`, `check-dco.sh`, `prune-runs.sh` |
| `.github/workflows/` | `build.yml`, `dco.yml`, `release.yml`, `update-core.yml` |
| `screenshots/` | README screenshots |
| `DOCS.md`, `CONTRIBUTING.md`, `SECURITY.md` | This file, contribution rules, security policy |
| `LICENSE`, `NOTICE` | AGPL-3.0 and third-party notices |

## Building and tooling

Requirements: JDK 17, network access for Gradle dependencies and the pinned
Hysteria core, and Python 3 for the check scripts, icon generator and PAC
domain-list generator. Native
installers are built with the JDK's `jpackage`, so each OS must be packaged on
that OS (or in its GitHub Actions runner).

```bash
export JAVA_HOME=/path/to/jdk17
scripts/core.sh fetch                       # host core -> desktopApp/src/main/resources/core/
./gradlew test                              # unit tests + local end-to-end proxy test
./gradlew :desktopApp:run                   # run from source
./gradlew :desktopApp:createDistributable   # unpacked app image
./gradlew :desktopApp:packageDistributionForCurrentOS   # MSI / DMG / DEB on this host
```

On Linux, `packageDeb` is finalized by `scripts/patch-deb-desktop.sh`: it rewrites
the packaged desktop entry to `hy2desk.desktop` with
`StartupWMClass=us-leaf3stones-hy2desk-MainKt`, the `hysteria2`/`hy2` scheme
handlers, the bundled icon and a postinst `update-desktop-database` call, so a
freshly installed package gets its dock icon and URL handlers before the first
launch.

App version: `appVersion` in `desktopApp/build.gradle.kts` and `AppInfo.VERSION`
in `desktopApp/src/main/kotlin/.../AppViewModel.kt` (currently `0.1.1`). macOS packages use `macPackageVersion`
(`1.0.1` for release 0.1.1): `jpackage` on macOS rejects a leading zero in
`--app-version`. CI renames the DMG with the marketing version and architecture
(`hy2desk-0.1.1-arm64.dmg`, `hy2desk-0.1.1-x64.dmg`).

**Headless smoke test.** The packaged launcher supports:

```bash
hy2desk --version
hy2desk --self-test
```

`--self-test` checks that the bundled core resource exists and runs
(`hysteria version`), and, where the desktop is supported, exercises the system
proxy: capture the current settings, apply `127.0.0.1:18099`, confirm the state
changed, restore the snapshot, confirm the settings match the original exactly,
then start the loopback PAC server, fetch and verify its script, apply the PAC
auto-config URL, confirm the change, restore the snapshot and confirm the
settings match again. On desktops without system-proxy support it prints `SKIP`.
CI runs it against every packaged build:
`desktopApp/build/compose/binaries/main/app/` contains
`hy2desk.app/Contents/MacOS/hy2desk` (macOS), `hy2desk/hy2desk.exe` (Windows),
or `hy2desk/bin/hy2desk` (Linux).

**Icon generation.** `scripts/gen-icons.py` draws the app icon (the Hysteria "H"
mark shared with Hy2droid: dark rounded plate, white bars, amber crossbar) and
the three tray states as power-symbol tiles matching the UI, and packs
`icon.png`, `icon.ico` and `icon.icns` for the installers. Generated files are
committed under `desktopApp/src/main/resources/icons/`. The UI font stack follows
the design draft (Noto Sans TC → Noto Sans CJK TC → PingFang TC → Microsoft
JhengHei → Segoe UI → Noto Sans → DejaVu Sans); at runtime the chosen family is
checked for actual glyph coverage of the current UI language, then falls through
locale-specific families (Noto Sans Arabic, Microsoft YaHei, WenQuanYi, …) and
finally any installed family that covers the sample text. The resolved families
are written to `logs/app.log`.

## Bundled core

Hy2desk runs the official Hysteria 2 core as a child process — the same
architecture as Hy2droid. `core/core.properties` pins:

- `HYSTERIA_REPO=apernet/hysteria`
- `HYSTERIA_VERSION=v2.14.1`
- SHA-256 for the Linux amd64, Windows amd64, macOS arm64 and macOS amd64
  binaries.

Binaries are downloaded from the upstream release by `scripts/core.sh` into
`desktopApp/src/main/resources/core/`, which is gitignored; the Gradle build
packages that directory into the app jar. At runtime `AppPaths.coreBinary()`
extracts the binary for the current platform to the cache directory's `bin/`
folder, marks it executable, and starts it with `-c <session.yaml>`. The app
never downloads or updates the core at runtime. Its licence text is bundled at
`desktopApp/src/main/resources/licenses/hysteria-LICENSE.txt`.

Fetching is checksum-verified:

```bash
scripts/core.sh verify            # verify every downloaded platform
scripts/core.sh fetch --all       # fetch linux-amd64, windows-amd64, darwin-arm64, darwin-amd64
scripts/core.sh pin v2.15.0       # download all four assets and rewrite the version + SHA-256 pins
HY2_GITHUB_MIRROR=https://gh-proxy.com/ scripts/core.sh fetch   # mirror prefix when GitHub is slow
```

`update-core.yml` checks the latest `apernet/hysteria` release every Monday
(and can be run manually with a specific tag). When the version changes a
read-only job runs `scripts/core.sh pin`, fetches and verifies all four
binaries, runs style/docs checks and tests; a separate write-token job then
commits only the rewritten `core/core.properties` to a
`chore/update-core-<version>` branch, opens a PR and dispatches `build.yml` on
that branch. It never merges automatically.

## Scripts

| Script | What it does |
| --- | --- |
| `scripts/core.sh` | `fetch [platform…]` / `fetch --all` downloads and SHA-256-verifies core binaries into `desktopApp/src/main/resources/core/`; `verify` checks the downloads; `pin <version>` downloads the four upstream assets and rewrites `core/core.properties`; `version` prints the pin. `HY2_GITHUB_MIRROR` adds a download mirror prefix |
| `scripts/gen-icons.py` | Regenerates `app-icon.png`, `icon.png`, `icon.ico`, `icon.icns` and the three tray icons from the shared vector definition |
| `scripts/gen-pac-domains.py` | Expands the v2fly/domain-list-community lists `cn`, `category-ir` and `category-ru` into `desktopApp/src/main/resources/pac/direct-domains-{china,iran,russia}.txt` (`--data-dir` uses a local checkout, otherwise downloads current main) |
| `scripts/patch-deb-desktop.sh` | Rewrites the Linux desktop entry inside the packaged `.deb` with `StartupWMClass`, URL schemes, icon and `update-desktop-database` postinst hook |
| `scripts/check-style.sh` | Enforces `.editorconfig` whitespace, UTF-8/LF, a single final newline, no tabs, Kotlin line length ≤120 and Kotlin import order (`--fix` fixes whitespace mechanically) |
| `scripts/check-docs.sh` | Checks relative Markdown links and anchors, ensures every script and workflow is mentioned in the docs, and that the `DOCS.md` contents list matches its `##` headings |
| `scripts/check-dco.sh` | Checks `Signed-off-by` on every commit in a pull-request range (used by `.github/workflows/dco.yml`) |
| `scripts/prune-runs.sh` | Keeps only the newest few runs of the calling workflow so Actions history and artifact storage stay small |

## Continuous integration and releases

Workflows live in `.github/workflows/`:

- **`build.yml`** — runs on pushes to `main`, pull requests and manual dispatch.
  - `checks`: style and documentation checks on Ubuntu.
  - `test`: matrix on `ubuntu-latest`, `windows-latest`, `macos-15` (arm64)
    and `macos-15-intel` (x64). Each runner fetches its pinned core with
    `scripts/core.sh fetch` and runs `./gradlew test`, which includes the local
    end-to-end proxy test against a real Hysteria 2 server.
  - `package`: matrix producing the Windows MSI, Linux DEB, macOS arm64 DMG and
    macOS x64 DMG. After packaging, each job runs `hy2desk --version` and
    `hy2desk --self-test` from the unpacked app image (including the real system
    proxy and PAC auto-config apply/restore checks on Windows, macOS and GNOME),
    renames DMGs with the
    marketing version and architecture, writes `SHA256SUMS.txt`, and uploads the
    artifacts.
  - `prune`: runs after the others and keeps only the newest three runs of
    `build.yml` with `scripts/prune-runs.sh`.
- **`dco.yml`** — runs `scripts/check-dco.sh` on every pull request; no GitHub App
  is involved. A separate prune job (same-repository pull requests only, running
  the script checked out from the default branch) keeps the newest runs with
  `scripts/prune-runs.sh`.
- **`update-core.yml`** — scheduled weekly and manual dispatch: resolves the
  latest upstream Hysteria release, re-pins `core/core.properties` with
  `scripts/core.sh pin`, verifies all four binaries, runs the local checks/tests
  and opens a review PR (dispatching `build.yml` on the branch). No change means
  no PR; the newest three runs are pruned.
- **`release.yml`** — triggered by a `v*` tag: builds all four packages, runs the
  packaged self-test, generates `SHA256SUMS.txt` and `BUILD-INFO.txt` (tag,
  commit, core version), and creates the GitHub Release with those assets. Its
  final step prunes older release runs with `scripts/prune-runs.sh`.

Every workflow keeps only the newest three runs of itself (and their logs and
artifacts); older runs are deleted by `scripts/prune-runs.sh`. Workflow tokens
are read-only by default; `actions: write` is granted only to prune jobs (which
do not run on pull requests in `build.yml`) and `contents: write` only to the
release publish job.

Artifact names: `hy2desk-0.1.1.msi`, `hy2desk-0.1.1-arm64.dmg`,
`hy2desk-0.1.1-x64.dmg`, `hy2desk_0.1.1-1_amd64.deb`. Builds are not code-signed
yet; there is no attestation step.

## Release procedure

1. Decide the version (currently `0.1.1`). Update `appVersion` in
   `desktopApp/build.gradle.kts` and `AppInfo.VERSION` in `AppViewModel.kt`; keep
   `macPackageVersion` at a value macOS accepts (`1.0.1` for release 0.1.1:
   same major.minor stream, non-zero leading component).
2. Update `README.md` / `DOCS.md` when behaviour or filenames change; run
   `scripts/check-style.sh`, `scripts/check-docs.sh` and `./gradlew test`.
3. Commit with `git commit -s`, then tag and push:

   ```bash
   git tag v0.1.1
   git push origin v0.1.1
   ```

4. `.github/workflows/release.yml` builds the four packages, runs the packaged
   `--self-test`, and creates the GitHub Release with the packages,
   `SHA256SUMS.txt` and `BUILD-INFO.txt`. Check the release notes: this is alpha
   software and the unsigned-build instructions on the release page matter.
5. Do not edit a published tag or release: bump the version and tag again
   instead.

## Security notes

- **No telemetry.** Hy2desk sends nothing anywhere by itself. Network traffic
  happens only when you connect (to your Hysteria 2 server) or run a latency
  test (through that server to a `generate_204` endpoint) or open the source link
  in About.
- **Secrets at rest.** `profiles.json` (including passwords and obfuscation
  passwords) is stored in plain text in the user's config directory, the same
  trust model as Hy2droid. On POSIX the config, cache, log and session
  directories are 0700; `profiles.json`, settings, `proxy-state.json`, pending
  links, session and latency-probe YAMLs, app/core logs and exported zips are
  0600. Session and probe YAMLs are deleted on disconnect/finish, and stale
  session files are removed on the next launch. `proxy-state.json` stores the
  system proxy snapshot: on macOS only the enabled/server/port fields needed to
  restore are persisted, never the proxy's own username or password. Core logs
  stop growing at 1 MB per session.
- **Local proxy has no password.** The HTTP and SOCKS5 listeners are bound to
  `127.0.0.1` without authentication so system-proxy users are not asked for a
  password. Any process or local user able to connect to loopback while Hy2desk
  is connected can use the tunnel. Hy2droid instead generates per-session
  credentials because Android's loopback is shared by every app; on a desktop the
  system proxy's 407 prompt would break the one-button flow. This is a deliberate
  trade-off; if you need an authenticated local proxy, use SOCKS5 over a
  different client or wait for a future option.
- **System proxy rollback.** The snapshot is written before apply; apply failure
  restores immediately; disconnect, core exit, quit and the next launch repair a
  stale snapshot. If a proxy edit by another app happened while Hy2desk was
  connected, restoring overwrites it with the snapshot taken at connect time;
  this is the same trade-off every proxy client makes.
- **PAC server.** The PAC auto-config server binds `127.0.0.1` only and serves
  just the generated script; the script contains the local proxy port and public
  domain suffixes, never profile credentials. Any local process can fetch it,
  which reveals only that port and the selected direct list.
- **Share QR code.** The QR code and the selectable link in the Share dialog
  contain the profile password, like the copied link itself. Treat the dialog as
  a secret; the app does not clear the clipboard after copying.
- **Logs and exports are redacted.** Core output is passed through `Redact`
  before being stored or shown; `auth`, `username`, `password` YAML scalars and
  `hysteria2://` URIs are masked, and the exported session YAML is redacted with
  `Redact.config`. `environment.txt` includes settings but not profiles or
  passwords. Review an export before posting it, since core log lines may still
  contain server addresses or destinations.
- **Core binary.** Official upstream binaries only, pinned by SHA-256 in
  `core/core.properties` and extracted from the app's own resources into the
  user's cache directory before each run. Updating the pin is a deliberate
  commit, not an automatic download.
- **Not signed yet.** Windows and macOS builds are unsigned; verify downloads
  with `SHA256SUMS.txt` and treat any other copy with suspicion. There is no
  auto-update.
- **Not defended against.** A compromised user account, malware with the user's
  rights reading `profiles.json`, or a modified build of the app. TUN is not
  used, so applications that ignore proxy settings are simply not proxied.

## Troubleshooting and diagnostics

**Start here:** Settings → Core diagnostics and log export. The screen shows the
plain-language hint for the last failure, the redacted raw core output, and the
export button. The logs on disk are `logs/app.log` and `logs/core-*.log` in the
config directory (see [How it works](#how-it-works) for per-platform paths).
`hy2desk --self-test` from a terminal or packaged app checks the bundled core and
system proxy without opening the window.

**"Connected" but pages do not load.** Check the hint under the status card
first — a bad password, TLS mismatch or blocked UDP shows up here after the
first request (the core is lazy). Then check that the app you are testing honours
the system proxy (browsers do; some CLI tools and games do not). On Linux desktops
other than GNOME/KDE, the system proxy cannot be set automatically: copy the HTTP
address from Settings and configure the app manually. `curl -x
http://127.0.0.1:8080 http://www.gstatic.com/generate_204` (or `--socks5-hostname
127.0.0.1:1080`) tests the local proxy directly while connected.

**"Could not set the system proxy".** The notification under the status card
includes the address to configure manually. The snapshot is rolled back on
failure so nothing is left half-applied. On macOS, `networksetup` must be
allowed to change network services; on Windows the current user's registry key is
used and no elevation is needed.

**My system proxy is stuck after a crash.** On the next launch Hy2desk restores
`proxy-state.json` automatically; if that restore fails, Settings keeps a
*Reset system proxy* row that retries using the saved snapshot. If the app cannot
start, delete
`proxy-state.json` after restoring the proxy by hand: Windows Settings → Network
& Internet → Proxy (turn off "Use a proxy server"); macOS System Settings →
Network → the service → Details → Proxies; GNOME `gsettings set
org.gnome.system.proxy mode 'none'`; KDE System Settings → Network → Proxy. The
snapshot itself is plain JSON in the config directory and lists the original
values.

**The core does not start or keeps stopping.** Run `hy2desk --self-test`; if the
bundled core is missing the build was incomplete (usually `scripts/core.sh
fetch` was not run before packaging). If the core starts but exits immediately,
the Diagnostics log has its last lines — a port conflict, a bad YAML value from
a hand-edited profile, or a missing binary are the common causes.

**Ports 8080 or 1080 are taken.** Hy2desk moves to the next free port and shows
the actual address in Settings (and uses it for the system proxy). Nothing needs
to be configured.

**No tray icon on Linux.** Ubuntu's GNOME shows the tray icon through its
AppIndicator extension. Hy2desk checks for an enabled AppIndicator / tray
extension at startup and, when none is found, disables *Close window to tray*
and quits when the window closes. On a desktop where the extension state could
not be determined, launching Hy2desk again brings the hidden window back, or
turn off *Close window to tray* in Settings.

**Where are my profiles and settings?** In the per-user config directory listed
in [How it works](#how-it-works): `profiles.json`, `settings.json`,
`proxy-state.json`, `logs/`, `exports/`. To move to another machine copy
`profiles.json` and `settings.json`; passwords are included, so treat them as
secrets. There is no cloud sync or account.

### Installing an unsigned build

- **Windows**: run the MSI. If SmartScreen appears, choose *More info → Run
  anyway*. The installer is per-user and does not need an administrator unless
  Windows asks; uninstall from *Installed apps*.
- **macOS**: open the DMG and drag Hy2desk to Applications. The first launch of
  an unsigned app is blocked by Gatekeeper: right-click (or Control-click) the
  app → *Open* → *Open*, or allow it under System Settings → Privacy & Security.
  If macOS says the app is damaged after download, remove the quarantine flag:
  `xattr -dr com.apple.quarantine /Applications/hy2desk.app`.
- **Linux**: `sudo apt install ./hy2desk_<version>-1_amd64.deb` (or `dpkg -i`
  after installing dependencies). The package installs `/opt/hy2desk` and a
  desktop entry; uninstall with `sudo apt remove hy2desk`.

## FAQ

### Is Hy2desk free, and why is it alpha?

Yes, free software under AGPL-3.0, no account, no ads, no telemetry. It is alpha
because the latest release (v0.1.1) is still being tested across the three
platforms; expect rough edges and report them.

### Which systems are supported?

Windows 10+ x64, macOS 12+ on Apple Silicon or Intel, and Linux x64 with GNOME or
KDE for automatic system proxy. There are no 32-bit builds and no Linux arm64
package yet.

### Does it support Hysteria 1, TUIC, VLESS, subscriptions or rule-based routing?

No. Hy2desk is Hysteria 2 only, one `hysteria2://` link per profile, no
subscriptions, no user-edited rules and no per-app routing. Its only split
routing is the optional built-in PAC direct list (Local only, Mainland China,
Iran or Russia) under System proxy; there is no rule editor or TUN. That is the
point: it is the Hy2droid idea on the desktop.

### Why not TUN, so every app is proxied?

TUN needs a virtual network adapter and different privileged plumbing on each OS
(Wintun on Windows, Network Extension on macOS, `/dev/net/tun` or root on
Linux). V1 deliberately provides HTTP and SOCKS5 proxies instead: no admin
rights, no kernel driver, no network-stack bugs. The trade-off is that apps which
ignore proxy settings are not proxied.

### Why is the local proxy not password protected?

Because browsers using the system proxy cannot answer a 407 proxy-authentication
prompt in the automatic flow. The listeners bind loopback only; see
[Security notes](#security-notes).

### Why does "Connected" appear before anything has reached the server?

The core runs with `lazy: true`, the same as Hy2droid: the QUIC session is
established on the first proxied request. Errors such as a wrong password or a
blocked UDP port therefore appear as a hint after the first request, not at
power-on.

### Why is the macOS app version 1.0.1 when the release is 0.1.1?

`jpackage` on macOS refuses an `--app-version` whose first component is zero.
The app bundle and DMG use 1.0.1 internally; CI renames the downloaded DMG to the
marketing version and architecture (`hy2desk-0.1.1-arm64.dmg` /
`hy2desk-0.1.1-x64.dmg`).

### Does the app collect anything or check for updates?

No telemetry, no crash reporting, no automatic update check. Network traffic
goes only to your Hysteria server (and through it to the latency-probe
`generate_204` endpoints when you test latency). Updates are a manual download
from Releases; the About screen links to the Releases page.

### How do I move my profiles to another computer?

Copy `profiles.json` (and `settings.json`) from the config directory to the same
directory on the other machine. Secrets are stored there in plain text; transfer
them carefully.

### What does "Live traffic" count?

The bytes forwarded by the counting TCP relay for HTTP proxy and SOCKS5 TCP
connections. Bytes that go through SOCKS5 UDP associate bypass the relay and are
not counted. It is off by default.

### Why does the latency test fail while the connection works?

The probe tries two `generate_204` endpoints through a throwaway core; if the
server's egress or the network blocks them the probe reports *Failed* while
normal browsing still works. A *Failed* label is not a connection error.

## Credits and licences

Hy2desk is free software under the GNU Affero General Public License v3.0; see
`LICENSE`. The bundled Hysteria 2 core is MIT-licensed (Copyright 2023 Toby,
https://github.com/apernet/hysteria). The shared data layer was ported from
Hy2droid (AGPL-3.0); parts of Hy2droid derive from the MIT-licensed work of
lry127. The PAC split-routing domain lists are derived from
https://github.com/v2fly/domain-list-community (`data/cn`, `data/category-ir`,
`data/category-ru`), Copyright (c) 2018-2019 V2Ray, MIT-licensed. Share QR codes
are generated with ZXing core (Apache-2.0, Copyright 2008 ZXing authors).
Kotlin, Compose Multiplatform, kotlinx.coroutines
and kotlinx.serialization are Apache-2.0; JNA is Apache-2.0 or LGPL-2.1; JUnit 4
is test-only under EPL-1.0.
The full notices and licence texts are in `NOTICE` and
`desktopApp/src/main/resources/licenses/`; the Licences screen in the app
summarises them.
The app icon uses the same slanting "H" mark as Hy2droid's launcher icon.
