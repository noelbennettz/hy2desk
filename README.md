# Hy2desk (alpha)

[![Release](https://img.shields.io/github/v/release/noelbennettz/hy2desk?label=release&logo=github)](https://github.com/noelbennettz/hy2desk/releases)
[![License](https://img.shields.io/github/license/noelbennettz/hy2desk?label=license&logo=gnu)](https://github.com/noelbennettz/hy2desk/blob/main/LICENSE)
[![Hysteria core](https://img.shields.io/badge/Hysteria%20core-2.14.1-blue?logo=go&logoColor=white)](core/core.properties)

**Status: alpha.** Hy2desk is under active development; the latest release is v0.1.1. Expect rough edges, changing details and bugs; please report what you find.

Hy2desk is a simple Hysteria 2 client for Windows, macOS and Linux: paste a `hysteria2://` link, press the power button, browse.

<p>
  <img src="screenshots/home.png" width="300" alt="Hy2desk connected home screen: Connected status card naming the profile Home, profile list with Home marked In use, power and add buttons">
  <img src="screenshots/settings.png" width="300" alt="Hy2desk settings screen: Display switches for server address, live traffic and launch latency test, theme, language and system proxy section">
</p>

Hy2desk is the desktop sibling of [Hy2droid](https://github.com/noelbennettz/Hy2droid). It keeps the same quiet, one-protocol, one-button idea and leaves out everything else:

- **One protocol**: Hysteria 2 only. A profile is just the fields of a share link.
- **One action**: connect or disconnect. There are no subscriptions, user-edited rule tables or config files to edit; PAC split routing is an optional built-in list.
- **Compact mode by default**: server address, live traffic and automatic latency tests are hidden until you switch them on under Settings → Display.
- **HTTP and SOCKS5 proxy only**: no TUN device, no virtual network adapter, no administrator rights. Hy2desk runs the official Hysteria core as a child process with the same YAML layout Hy2droid uses, exposes a loopback HTTP proxy (default `127.0.0.1:8080`) and SOCKS5 proxy (`127.0.0.1:1080`), and points the system HTTP proxy at it while connected. An optional PAC mode (off by default under Settings → System proxy) sends local hosts and a chosen direct list (Local only, Mainland China, Iran or Russia) direct and everything else through the proxy.
- **No account, no telemetry, no ads.** AGPL-3.0.

## Requirements

- Windows 10 or newer (x64), macOS 12 or newer (Apple Silicon or Intel), or Linux x64 with GNOME or KDE for automatic system proxy.
- A Hysteria 2 server and its share link (`hysteria2://…` or `hy2://…`).
- To build: JDK 17. The official Hysteria core binaries are pinned in `core/core.properties` and fetched by `scripts/core.sh`.

## How it works

```
browser / app ──▶ 127.0.0.1:8080 (HTTP) or :1080 (SOCKS5)   Hy2desk counting relay
             ──▶ 127.0.0.1:<internal> (Hysteria core listeners)
             ──▶ Hysteria 2 over QUIC ──▶ your server
```

- Hy2desk writes a session YAML (same builder as Hy2droid), starts `hysteria -c …` with `lazy: true`, and waits until the local listeners are up. The real QUIC handshake happens on the first request, so "Connected" means "the core is ready". On a normal launch the last selected profile connects automatically (turn off *Connect automatically on launch* under Settings → General to start disconnected). Launches start hidden in the tray (*Start minimized to tray*, on by default); a failed background connect is retried silently with a growing delay (2 s → 30 s), and a core crash reconnects the same way.
- The counting relay forwards raw TCP to the core's internal HTTP/SOCKS5 ports and counts bytes for the optional live-traffic display. Core output is classified into plain-language hints (wrong password, TLS failure, blocked UDP, …), with the raw log available under Diagnostics.
- On connect Hy2desk snapshots the current system proxy settings into `proxy-state.json`, applies the HTTP proxy, and restores the snapshot on disconnect, core exit, app quit, or the next launch if the previous run was killed. Desktop support:
  - **Windows**: `HKCU\Software\Microsoft\Windows\CurrentVersion\Internet Settings` plus the WinINET settings-changed broadcast.
  - **macOS**: `/usr/sbin/networksetup` for every enabled network service.
  - **Linux**: GNOME `gsettings` or KDE `kioslaverc`; other desktops get the address to copy and configure manually.
- The local proxies bind loopback only and require no password, so browsers using the system proxy do not show a 407 password prompt.

### Limits worth knowing

- Only apps that honour proxy settings use the tunnel (browsers, most desktop apps). Hy2desk does not take over all traffic on the machine.
- The system proxy only points at HTTP. SOCKS5 is there for apps where you set a proxy manually, and its UDP associate bypasses the counting relay (so UDP is not counted in live traffic).
- Linux desktops without GNOME/KDE proxy control: use the copy button in Settings and configure the proxy yourself.
- The builds are not code-signed yet. macOS Gatekeeper and Windows SmartScreen will ask you to open the app manually; see [DOCS > Installing an unsigned build](DOCS.md#installing-an-unsigned-build).

## Download and install

Alpha builds are on the GitHub Releases page once tagged. The package names are:

| Platform | File |
| --- | --- |
| Windows x64 | `hy2desk-<version>.msi` |
| macOS Apple Silicon | `hy2desk-<version>-arm64.dmg` |
| macOS Intel | `hy2desk-<version>-x64.dmg` |
| Linux x64 | `hy2desk_<version>-1_amd64.deb` |

Each release ships `SHA256SUMS.txt` and `BUILD-INFO.txt`. There is no code signing yet, so no certificate fingerprint to compare.

## Verify your download

Every release includes `SHA256SUMS.txt` next to the packages:

```bash
sha256sum -c SHA256SUMS.txt --ignore-missing    # only the files you downloaded
```

On macOS use `shasum -a 256 -c SHA256SUMS.txt --ignore-missing`; on PowerShell use `Get-FileHash <file> -Algorithm SHA256` and compare with the line in `SHA256SUMS.txt`.

## Build from source

```bash
export JAVA_HOME=/path/to/jdk17
scripts/core.sh fetch            # downloads and verifies the core for this host
./gradlew test                   # shared unit tests + local end-to-end proxy test
./gradlew :desktopApp:run        # start the app from source
./gradlew :desktopApp:packageDistributionForCurrentOS   # MSI / dmg / deb on that host
```

`scripts/core.sh fetch --all` fetches every pinned platform (Linux, Windows, macOS arm64 and x64). Set `HY2_GITHUB_MIRROR=https://gh-proxy.com/` if GitHub release downloads are slow. Use `scripts/core.sh verify` to check hashes.

Tests: `:shared:test` runs the ported pure-Kotlin tests (link parsing, YAML, diagnostics, redaction); `:desktopApp:test` runs an end-to-end test that starts a local Hysteria 2 server, connects the bundled core with `lazy: true`, sends an HTTP proxy request and a SOCKS5 request through the counting relay, and checks byte counters, plus PAC script/server checks, QR round-trip decoding, string and store tests. The packaged app also has a headless smoke test, `hy2desk --self-test`, which checks that the bundled core runs and that system proxy capture/apply/restore (manual proxy and PAC auto-config) leaves the host settings unchanged. CI runs the tests on Windows, macOS (arm64 and x64) and Linux, and runs `--self-test` on every packaged build.

## Documentation

| Document | Covers |
| --- | --- |
| [DOCS.md](DOCS.md) | Features, settings, profile fields, languages, internals, repository layout, build and core scripts, CI and releases, security notes, troubleshooting, FAQ |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Development setup, the checks to run before a pull request, the DCO sign-off every commit needs, and what the project will not accept |
| [SECURITY.md](SECURITY.md) | In-scope and out-of-scope reports, how to report a vulnerability privately |
| [NOTICE](NOTICE) | Third-party notices (Hysteria core, Hy2droid-derived data layer, Kotlin/Compose, JNA) |
| [LICENSE](LICENSE) | GNU Affero General Public License v3.0 |

## Security

Report a vulnerability through GitHub's **Security → Report a vulnerability** form on this repository, never in a public issue. See [SECURITY.md](SECURITY.md) for what is in scope and [DOCS.md](DOCS.md#security-notes) for how secrets are stored and what the app does not protect against.

## Licence

Hy2desk is free software under the GNU Affero General Public License v3.0; see [LICENSE](LICENSE) and [NOTICE](NOTICE). The local proxy layer is built on the official [Hysteria 2](https://github.com/apernet/hysteria) core (MIT). The profile model and config builder were ported from [Hy2droid](https://github.com/noelbennettz/Hy2droid).
