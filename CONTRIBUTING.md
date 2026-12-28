# Contributing to Hy2desk

Thanks for looking. This file covers the development environment, the sign-off
rule every commit has to follow, and what a change is expected to include. The
short version: build it locally, run the same checks CI runs, sign off your
commits, and keep the app quiet, small and free of telemetry, analytics, crash
reporting and ads.

## Development environment

- JDK 17 — Gradle refuses to start without it.
- No Android SDK, no NDK. The official Hysteria 2 core binaries are fetched from
  the upstream release and pinned by SHA-256 in `core/core.properties`.
- Python 3 only for `scripts/gen-icons.py`, `scripts/gen-pac-domains.py`,
  `scripts/check-style.sh` and `scripts/check-docs.sh`.

```bash
export JAVA_HOME=/path/to/jdk17
scripts/core.sh fetch            # downloads and verifies the core for this host
./gradlew test                   # shared tests + local end-to-end proxy test
./gradlew :desktopApp:run        # start the app from source
```

`scripts/core.sh fetch --all` fetches every pinned platform (Linux, Windows,
macOS arm64 and x64). Set `HY2_GITHUB_MIRROR=https://gh-proxy.com/` if GitHub
release downloads are slow. The fetch puts binaries in
`desktopApp/src/main/resources/core/`, which is gitignored; an offline build
reuses binaries whose SHA-256 matches `core/core.properties`.

## Before you open a pull request

Run the same gates CI runs:

```bash
scripts/check-style.sh           # whitespace, import order, line width
scripts/check-docs.sh            # links, anchors, undocumented scripts, DOCS TOC
./gradlew test                   # unit tests and the end-to-end proxy test
```

`scripts/check-style.sh --fix` rewrites the mechanical violations (trailing
whitespace, missing or doubled final newline); import order and line width it
only reports. `scripts/check-dco.sh` checks the sign-off rule below.

If your change touches packaging or the system proxy, also run the packaged
smoke test for your host:

```bash
./gradlew :desktopApp:createDistributable
export HY2DESK_CONFIG_DIR="$(mktemp -d)"
# Linux:
desktopApp/build/compose/binaries/main/app/hy2desk/bin/hy2desk --self-test
# Windows (Git Bash):
desktopApp/build/compose/binaries/main/app/hy2desk/hy2desk.exe --self-test
# macOS:
desktopApp/build/compose/binaries/main/app/hy2desk.app/Contents/MacOS/hy2desk --self-test
```

The exact per-OS launcher path and `--self-test` behaviour are in
[DOCS.md](DOCS.md#building-and-tooling). CI runs `hy2desk --self-test` against
every packaged build on Windows, macOS arm64/x64 and Linux.

Keep a change small and explained: what it changes, why, and what you tested. A
change a user can see updates `DOCS.md` in the same commit; an older release
keeps the documentation it shipped with at its tag, and that copy is not
rewritten. The project site (in the
[`noelbennettz.github.io`](https://github.com/noelbennettz/noelbennettz.github.io)
repository) mirrors the user-visible parts, so a site change is a pull request
against that repository, not this one.

## Commit sign-off (DCO)

Every commit in a pull request must carry a `Signed-off-by:` line, which is how
the [Developer Certificate of Origin 1.1](https://developercertificate.org/)
is asserted: you wrote the change, or you have the right to submit it under the
project's licence (AGPL-3.0). The full text is short and worth reading;
<https://github.com/apps/dco> documents the same rule, but no GitHub App is
involved here — `.github/workflows/dco.yml` runs `scripts/check-dco.sh` on every
pull request.

Add the line with `git commit -s`, which appends it using your git identity:

```
Signed-off-by: Your Name <you@example.com>
```

Set that identity first:

```bash
git config user.name  "Your Name"
git config user.email "you@example.com"
```

The sign-off has to use the same address as the commit author, and a commit
whose author is a bot (`<name>[bot]`) is skipped by the check. To fix a missing
sign-off, amend or rebase (`git commit --amend -s`, `git rebase --signoff origin/main`)
and force-push your own branch. The check runs on the pull request, and a failing
run names the commit that is missing it.

## What this project will not accept

- TUN / VPN mode, virtual network adapters, or anything that needs administrator
  or root rights. V1 is deliberately HTTP and SOCKS5 proxy only.
- Other protocols (Hysteria 1, TUIC, VLESS, Trojan, Shadowsocks, …),
  subscriptions, a user-edited routing rule engine or config-file editor.
  Hy2desk stays a one-protocol, one-link, one-button client; its only split
  routing is the optional built-in PAC direct list (Local only, Mainland China,
  Iran, Russia).
- Telemetry, analytics, crash-reporting SDKs, ad SDKs, "phone home" update
  checks, or anything that sends data anywhere except the user's own server and
  the latency probe targets.
- Code signing or store listings that require changing the licence or adding a
  proprietary dependency. Signing, when it comes, is optional and documented.
- A change that weakens the certificate policy by default, stores a secret
  outside the app's user directory, or prints credentials into logs or the
  diagnostics export.
- Rewriting history of `main`, force-pushing a shared branch, or editing a
  published release.

## Reporting a vulnerability

Not here: see [SECURITY.md](SECURITY.md). Do not put technical detail about a
vulnerability in an issue or a pull request.
