#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
dest="$root/desktop/natives"
mkdir -p "$dest/windows" "$dest/macos" "$dest/linux"
tmp="$(mktemp -d)"
curl -L --fail -o "$tmp/win.zip" "https://github.com/URUWorks/UW_libmpv/releases/download/v20261111/libmpv2_win64.zip"
curl -L --fail -o "$tmp/mac.zip" "https://github.com/URUWorks/UW_libmpv/releases/download/v20261111/libmpv_macos.zip"
unzip -qo "$tmp/win.zip" -d "$dest/windows"
unzip -qo "$tmp/mac.zip" -d "$dest/macos"
# Host Linux library is only for local verification.
if command -v apt-get >/dev/null; then
  echo "Linux playback uses the system libmpv when present."
fi
rm -rf "$tmp"
echo "Native libraries are in $dest"
