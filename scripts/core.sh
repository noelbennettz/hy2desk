#!/usr/bin/env bash
#
# Manage the Hysteria 2 core binaries bundled with hy2desk.
#
#   scripts/core.sh fetch [platform...]   download missing/mismatched cores (default: this host)
#   scripts/core.sh fetch --all           download every pinned platform
#   scripts/core.sh verify                verify every downloaded binary
#   scripts/core.sh pin <version>         download upstream assets, rewrite version and sha256 pins
#   scripts/core.sh version               print the pinned core version
#
# Binaries come from the official release and are pinned by sha256 in
# core/core.properties. They are NOT committed to git; Gradle/CoreProcess
# expects them in desktopApp/src/main/resources/core/.
#
# Env:
#   HY2_GITHUB_MIRROR   optional URL prefix, e.g. https://gh-proxy.com/ (must end with /)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PROPS="$ROOT/core/core.properties"
DEST="$ROOT/desktopApp/src/main/resources/core"
REPO="apernet/hysteria"
MIRROR="${HY2_GITHUB_MIRROR:-}"
PIN_TMP=""

prop() { sed -n "s/^$1=//p" "$PROPS" | head -n1; }
VERSION="$(prop HYSTERIA_VERSION)"
[ -n "$VERSION" ] || { echo "no HYSTERIA_VERSION in $PROPS" >&2; exit 1; }

# platform key -> upstream asset suffix
asset_name() {
  case "$1" in
    linux-amd64)    echo "hysteria-linux-amd64" ;;
    windows-amd64)  echo "hysteria-windows-amd64.exe" ;;
    darwin-arm64)   echo "hysteria-darwin-arm64" ;;
    darwin-amd64)   echo "hysteria-darwin-amd64" ;;
    *) echo "unsupported core platform: $1" >&2; return 1 ;;
  esac
}

host_platform() {
  local os arch
  os="$(uname -s)"
  arch="$(uname -m)"
  case "$os:$arch" in
    Linux:x86_64|Linux:amd64) echo linux-amd64 ;;
    Darwin:arm64)  echo darwin-arm64 ;;
    Darwin:x86_64) echo darwin-amd64 ;;
    MINGW*:x86_64|MSYS*:x86_64|CYGWIN*:x86_64) echo windows-amd64 ;;
    *) echo "unsupported host: $os/$arch" >&2; return 1 ;;
  esac
}

sha_of() { sha256sum "$1" | cut -d' ' -f1; }

fetch_one() {
  local platform="$1" want got asset url tmp
  want="$(prop "sha256.$platform")"
  [ -n "$want" ] || { echo "no sha256 pin for $platform" >&2; return 1; }
  asset="$(asset_name "$platform")"
  local out="$DEST/$asset"
  if [ -f "$out" ] && [ "$(sha_of "$out")" = "$want" ]; then
    echo "ok $platform ($asset)"
    return 0
  fi
  mkdir -p "$DEST"
  url="${MIRROR}https://github.com/$REPO/releases/download/app/$VERSION/$asset"
  tmp="$out.part"
  echo "fetching $platform ($asset) from $url"
  curl -fsSL --retry 3 --connect-timeout 20 -o "$tmp" "$url"
  got="$(sha_of "$tmp")"
  if [ "$got" != "$want" ]; then
    rm -f "$tmp"
    echo "sha256 mismatch for $platform: want $want got $got" >&2
    return 1
  fi
  mv "$tmp" "$out"
  chmod +x "$out"
  echo "installed $platform ($asset)"
}

verify_one() {
  local platform="$1" want got asset out
  want="$(prop "sha256.$platform")"
  asset="$(asset_name "$platform")"
  out="$DEST/$asset"
  [ -f "$out" ] || { echo "missing $platform ($asset)" >&2; return 1; }
  got="$(sha_of "$out")"
  [ "$got" = "$want" ] || { echo "bad $platform ($asset): want $want got $got" >&2; return 1; }
  echo "ok $platform"
}

pin_version() {
  local raw="${1:-}" version tmp p asset url declared
  local sha_linux_amd64 sha_windows_amd64 sha_darwin_arm64 sha_darwin_amd64
  [ -n "$raw" ] || { echo "usage: $0 pin <version>" >&2; return 1; }
  version="${raw#app/}"
  case "$version" in v*) ;; *) version="v$version" ;; esac
  [[ "$version" =~ ^v[0-9A-Za-z._-]+$ ]] || { echo "invalid version: $raw" >&2; return 1; }
  PIN_TMP="$(mktemp -d)"
  trap 'rm -rf "$PIN_TMP"' EXIT
  declared=""
  for p in linux-amd64 windows-amd64 darwin-arm64 darwin-amd64; do
    asset="$(asset_name "$p")"
    url="${MIRROR}https://github.com/$REPO/releases/download/app/$version/$asset"
    echo "fetching $p ($asset) $version"
    curl -fsSL --retry 3 --connect-timeout 20 -o "$PIN_TMP/$asset" "$url"
    declared="$declared $(sha_of "$PIN_TMP/$asset")"
  done
  read -r sha_linux_amd64 sha_windows_amd64 sha_darwin_arm64 sha_darwin_amd64 <<< "$declared"
  tmp="$PROPS.tmp"
  cat > "$tmp" <<EOF
# Managed by scripts/core.sh — DO NOT hand-edit the sha256 values.
# Check integrity with: scripts/core.sh verify
HYSTERIA_REPO=$REPO
HYSTERIA_VERSION=$version
sha256.linux-amd64=$sha_linux_amd64
sha256.windows-amd64=$sha_windows_amd64
sha256.darwin-arm64=$sha_darwin_arm64
sha256.darwin-amd64=$sha_darwin_amd64
EOF
  mv "$tmp" "$PROPS"
  rm -rf "$PIN_TMP"
  PIN_TMP=""
  trap - EXIT
  echo "pinned $version in $PROPS"
}

cmd="${1:-fetch}"; shift || true
case "$cmd" in
  version) echo "$VERSION" ;;
  fetch)
    if [ "${1:-}" = "--all" ] || [ $# -eq 0 ]; then
      if [ "${1:-}" = "--all" ]; then
        platforms=(linux-amd64 windows-amd64 darwin-arm64 darwin-amd64)
      else
        platforms=("$(host_platform)")
      fi
    else
      platforms=("$@")
    fi
    for p in "${platforms[@]}"; do fetch_one "$p"; done
    ;;
  verify)
    for p in linux-amd64 windows-amd64 darwin-arm64 darwin-amd64; do verify_one "$p"; done
    ;;
  pin)
    pin_version "${1:-}"
    ;;
  *) echo "usage: $0 {fetch [--all|platform...]|verify|pin <version>|version}" >&2; exit 2 ;;
esac
