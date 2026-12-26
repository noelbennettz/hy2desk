# Security policy

hy2desk is a Hysteria 2 client: it sends the traffic of proxy-aware applications
through a server the user supplies, and it holds the passwords that open that
server. A bug in it can expose either. This file says what is in scope, how to
report it, and what to expect. [DOCS.md](DOCS.md#security-notes) describes how
the app stores secrets and what it deliberately does not protect against; the
two files are meant to be read together and must not contradict each other.

## Supported versions

| Version | Supported |
| --- | --- |
| The newest alpha or release on the [Releases](https://github.com/noelbennettz/hy2desk/releases) page | Yes |
| `main` (the tip of the default branch) | Yes |
| Any older build | No — update first, then report if it still applies |

There are no long-term support branches and no backports: a fix ships in the next
build from `main`.

## Reporting a vulnerability

Use GitHub's private reporting form: **Security → Report a vulnerability** on
<https://github.com/noelbennettz/hy2desk>. It creates a private advisory that
only the maintainers can see, which is the place for technical detail, proof of
concept and affected versions.

If that button is unavailable, open a normal issue titled exactly
`Security contact request` with **no technical detail in it at all** — no stack
trace, no sample link, no server address, no log excerpt. Say only that you have
a report and would like a private channel; the maintainer will open one in the
advisory and you can send the details there.

There is no security email address. Please do not send reports to any address
you may find elsewhere in the project's history, and do not put a report in a
public issue, a discussion or a pull request.

No response time is promised. This is a volunteer project; reports are read when
someone is available, and fixes ship when they are ready.

## In scope

- The app itself: profiles, the profile editor, share-link import
  (`hysteria2://` parsing), the profile store and the settings store.
- The local proxy path: the loopback-only HTTP and SOCKS5 listeners, the counting
  TCP relay in front of the core, port selection and the no-authentication
  policy, and anything that could expose the proxy beyond `127.0.0.1`.
- System proxy handling: what is snapshotted into `proxy-state.json`, whether
  apply/restore can leave the user's machine worse off, whether a crash or stale
  snapshot is repaired on the next launch, and whether non-hy2desk settings are
  preserved on Windows, macOS (per network service), GNOME and KDE.
- Certificate policy handling, in particular whether `insecure=1` /
  *Allow insecure certificate* can be set, kept or applied in a way the user did
  not choose, or can leak into a profile that did not ask for it.
- Where secrets end up: the session YAML handed to the core, the diagnostics
  export, notifications, `logs/`, `profiles.json`, the clipboard, and anything
  that prints credentials or a `hysteria2://` URI.
- Starting and supervising the Hysteria core: how the bundled binary is located
  and extracted, how its exit is detected, and whether a leftover process or
  stale proxy snapshot can survive an abnormal termination.
- The build and release chain: the pinned core hashes in `core/core.properties`,
  the published artefacts and `SHA256SUMS.txt`, and anything that would let a
  third party publish a build that installs over a genuine one.

## Out of scope

- **Bugs in the upstream Hysteria core.** The bundled `hysteria` binary is an
  unmodified build of [apernet/hysteria](https://github.com/apernet/hysteria);
  protocol-level findings belong there, through its own security process
  (<https://github.com/apernet/hysteria/security>). Report it upstream; this
  project only picks up the fixed version.
- **Other local processes reaching the loopback proxy.** hy2desk deliberately
  runs its local HTTP and SOCKS5 listeners without a password so the system
  proxy works without a 407 prompt (see [DOCS > Security notes](DOCS.md#security-notes)).
  Any process or user that can connect to `127.0.0.1` while hy2desk is connected
  can use the tunnel. That is a documented trade-off, not a vulnerability.
- **Configurations the user chose on purpose.** A profile with *Allow insecure
  certificate* on accepts any certificate; a share link pasted from an untrusted
  source carries whatever it carries. None of that is a vulnerability in the app.
- **The server side.** The Hysteria 2 server, its configuration, its TLS
  certificate and its host are not part of this project.
- **Desktop environments hy2desk does not manage.** On Linux desktops other
  than GNOME and KDE, hy2desk only offers the proxy address to copy; the way that
  desktop stores proxy settings is out of scope.
- **Unsigned-binary warnings that are already documented.** Gatekeeper and
  SmartScreen warnings, and the documented right-click / open instructions in
  the README and DOCS, are expected for builds that are not yet signed.
- **Anything that needs an already-compromised machine.** A local attacker who
  can read the user's files can read `profiles.json` (passwords are stored in
  plain text in the user's config directory by design, like Hy2droid); a
  malicious process with the user's rights can do anything the user can. See
  [DOCS > Security notes](DOCS.md#security-notes).
- Reports produced only by a scanner, with no explanation of what an attacker
  could do and how.
