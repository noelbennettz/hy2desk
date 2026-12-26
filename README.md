# hy2desk

A simple Hysteria 2 client for Windows, macOS and Linux: paste a `hysteria2://` link, press the power button, browse.

<img src="screenshots/home.png" width="300" alt="hy2desk home screen: Not connected status card, one profile called Home, power and add buttons">

hy2desk is the desktop sibling of [Hy2droid](https://github.com/noelbennettz/Hy2droid). It keeps the same quiet, one-protocol, one-button idea and leaves out everything else:

- **One protocol**: Hysteria 2 only. A profile is just the fields of a share link.
- **One action**: connect or disconnect. There are no rules, subscriptions, routing tables or config files to edit.
- **Quiet by default**: server address, live traffic and automatic latency tests are off until you switch them on in Settings.
- **HTTP and SOCKS5 proxy only**: no TUN device, no virtual network adapter, no administrator rights. hy2desk runs the official Hysteria core as a child process with the same YAML layout Hy2droid uses, exposes a loopback HTTP proxy (default `127.0.0.1:8080`) and SOCKS5 proxy (`127.0.0.1:1080`), and points the system HTTP proxy at it while connected.
- **No account, no telemetry, no ads.** AGPL-3.0.

## Requirements

- Windows 10 or newer (x64), macOS 12 or newer (Apple Silicon or Intel), or Linux x64 with GNOME or KDE for automatic system proxy.
- A Hysteria 2 server and its share link (`hysteria2://…` or `hy2://…`).
- To build: JDK 17. The official Hysteria core binaries are pinned in `core/core.properties` and fetched by `scripts/core.sh`.

## How it works

```
browser / app ──▶ 127.0.0.1:8080 (HTTP) or :1080 (SOCKS5)   hy2desk counting relay
             ──▶ 127.0.0.1:<internal> (Hysteria core listeners)
             ──▶ Hysteria 2 over QUIC ──▶ your server
```

- hy2desk writes a session YAML (same builder as Hy2droid), starts `hysteria -c …` with `lazy: true`, and waits until the local listeners are up. The real QUIC handshake happens on the first request, so "Connected" means "the core is ready".
- The counting relay forwards raw TCP to the core's internal HTTP/SOCKS5 ports and counts bytes for the optional live-traffic display. Core output is classified into plain-language hints (wrong password, TLS failure, blocked UDP, …), with the raw log available under Diagnostics.
- On connect hy2desk snapshots the current system proxy settings into `proxy-state.json`, applies the HTTP proxy, and restores the snapshot on disconnect, core exit, app quit, or the next launch if the previous run was killed. Desktop support:
  - **Windows**: `HKCU\Software\Microsoft\Windows\CurrentVersion\Internet Settings` plus the WinINET settings-changed broadcast.
  - **macOS**: `/usr/sbin/networksetup` for every enabled network service.
  - **Linux**: GNOME `gsettings` or KDE `kioslaverc`; other desktops get the address to copy and configure manually.
- The local proxies bind loopback only and require no password, so browsers using the system proxy do not show a 407 password prompt.

### Limits worth knowing

- Only apps that honour proxy settings use the tunnel (browsers, most desktop apps). hy2desk does not take over all traffic on the machine.
- The system proxy only points at HTTP. SOCKS5 is there for apps where you set a proxy manually, and its UDP associate bypasses the counting relay (so UDP is not counted in live traffic).
- Linux desktops without GNOME/KDE proxy control: use the copy button in Settings and configure the proxy yourself.
- If the app is not signed yet, macOS Gatekeeper and Windows SmartScreen will ask you to open it manually; instructions are on the release page.

## Download and install

Releases are on the GitHub Releases page:

| Platform | File |
| --- | --- |
| Windows x64 | `hy2desk-<version>.msi` |
| macOS Apple Silicon | `hy2desk-<version>-arm64.dmg` |
| macOS Intel | `hy2desk-<version>-x64.dmg` |
| Linux x64 | `hy2desk_<version>-1_amd64.deb` |

Each release ships `SHA256SUMS.txt` and `BUILD-INFO.txt`.

## Build from source

```bash
export JAVA_HOME=/path/to/jdk17
scripts/core.sh fetch            # downloads and verifies the core for this host
./gradlew test                   # shared unit tests + local end-to-end proxy test
./gradlew :desktopApp:run        # start the app from source
./gradlew :desktopApp:packageDistributionForCurrentOS   # MSI / dmg / deb on that host
```

`scripts/core.sh fetch --all` fetches every pinned platform (Linux, Windows, macOS arm64 and x64). Set `HY2_GITHUB_MIRROR=https://gh-proxy.com/` if GitHub release downloads are slow. Use `scripts/core.sh verify` to check hashes.

Tests: `:shared:test` runs the ported pure-Kotlin tests (link parsing, YAML, diagnostics, redaction); `:desktopApp:test` runs an end-to-end test that starts a local Hysteria 2 server, connects the bundled core with `lazy: true`, sends an HTTP proxy request and a SOCKS5 request through the counting relay, and checks byte counters. The packaged app also has a headless smoke test, `hy2desk --self-test`, which checks that the bundled core runs and that system proxy capture/apply/restore leaves the host settings unchanged. CI runs the tests on Windows, macOS (arm64 and x64) and Linux, and runs `--self-test` on every packaged build.

## Project layout

```
shared/       Pure Kotlin data layer shared with Hy2droid's ideas:
              Profile, HysteriaUri, HysteriaConfigBuilder, CoreDiagnosis, Redact, …
desktopApp/   Compose Multiplatform desktop app:
              UI, core process, counting relay, latency probe, system proxy,
              tray, autostart, deep links, single instance, storage, i18n
core/         core.properties — pinned Hysteria core version and SHA-256 hashes
scripts/      core.sh — fetch / verify the pinned core binaries
```

Data lives in the per-user config directory (`%APPDATA%\hy2desk`, `~/Library/Application Support/hy2desk`, `~/.config/hy2desk`): `profiles.json`, `settings.json`, `proxy-state.json` and `logs/`. Profile passwords are stored in plain text in that user-only directory, the same trust model as Hy2droid. Session YAMLs are written with mode 0600 in the cache directory, deleted on disconnect, and stale ones are removed on the next run.

## Credits and licence

hy2desk is free software under the GNU Affero General Public License v3.0; see [LICENSE](LICENSE) and [NOTICE](NOTICE). The local proxy layer is built on the official [Hysteria 2](https://github.com/apernet/hysteria) core (MIT). The profile model and config builder were ported from [Hy2droid](https://github.com/noelbennettz/Hy2droid).
