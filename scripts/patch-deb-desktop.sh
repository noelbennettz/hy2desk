#!/usr/bin/env bash
#
# Fix the Linux desktop entry inside the jpackage-built .deb.
#
# jpackage's generated entry has no StartupWMClass and no URL schemes, so GNOME
# cannot match the running window to its dock icon before the app has written a
# user entry. This script rewrites the entry to hy2desk.desktop with the
# WM_CLASS Compose actually uses, the hysteria2/hy2 scheme handlers and the
# packaged icon, renames it in the package scripts, updates the desktop
# database in postinst, and repacks the same file.
#
# Usage: scripts/patch-deb-desktop.sh [deb-dir-or-file]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TARGET="${1:-$ROOT/desktopApp/build/compose/binaries/main/deb}"

if [ -f "$TARGET" ]; then
  debs=("$TARGET")
elif [ -d "$TARGET" ]; then
  mapfile -t debs < <(find "$TARGET" -maxdepth 1 -type f -name '*.deb' | sort)
else
  echo "no .deb path at $TARGET" >&2
  exit 1
fi
[ "${#debs[@]}" -gt 0 ] || { echo "no .deb files in $TARGET" >&2; exit 1; }

for deb in "${debs[@]}"; do
  work="$(mktemp -d)"
  trap 'rm -rf "$work"' EXIT
  dpkg-deb -R "$deb" "$work/pkg"
  lib="$work/pkg/opt/hy2desk/lib"
  old="$lib/hy2desk-hy2desk.desktop"
  new="$lib/hy2desk.desktop"
  cat > "$new" <<'EOF'
[Desktop Entry]
Name=Hy2desk
Comment=A simple Hysteria 2 desktop client: HTTP and SOCKS5 proxy only.
Exec=/opt/hy2desk/bin/hy2desk %u
Icon=/opt/hy2desk/lib/hy2desk.png
Terminal=false
Type=Application
Categories=Network;
MimeType=x-scheme-handler/hysteria2;x-scheme-handler/hy2;
StartupWMClass=us-leaf3stones-hy2desk-MainKt
StartupNotify=true
EOF
  [ "$old" = "$new" ] || rm -f "$old"
  for script in "$work/pkg/DEBIAN/postinst" "$work/pkg/DEBIAN/prerm"; do
    [ -f "$script" ] || continue
    sed -i 's#/opt/hy2desk/lib/hy2desk-hy2desk.desktop#/opt/hy2desk/lib/hy2desk.desktop#g' "$script"
  done
  if [ -f "$work/pkg/DEBIAN/postinst" ] && ! grep -q 'update-desktop-database' "$work/pkg/DEBIAN/postinst"; then
    sed -i '/xdg-desktop-menu install/a update-desktop-database /usr/share/applications >/dev/null 2>&1 || true' \
      "$work/pkg/DEBIAN/postinst"
  fi
  dpkg-deb --root-owner-group -b "$work/pkg" "$deb" >/dev/null
  rm -rf "$work"
  trap - EXIT
  echo "patched desktop entry in $deb"
done
