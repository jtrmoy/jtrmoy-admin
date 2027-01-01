#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
if [[ ! -f desktop/natives/macos/libmpv.2.dylib ]]; then
  ./scripts/fetch-natives.sh
fi
./gradlew :desktop:packageDmg :desktop:createDistributable
app="$(find desktop/build/compose/binaries/main -name 'JPlayer.app' -type d | head -1)"
if [[ -n "$app" ]]; then
  # Bundle libmpv next to the app resources if the packager did not copy them.
  resources="$app/Contents/app/resources"
  mkdir -p "$resources/macos"
  cp -R desktop/natives/macos/. "$resources/macos/"
  codesign --force --deep --sign - "$app"
fi
mkdir -p dist
dmg="$(find desktop/build/compose/binaries/main -name '*.dmg' | head -1)"
cp "$dmg" dist/JPlayer-1.1.0-macos.dmg
# Re-sign is inside the app; rebuild dmg from the signed app when hdiutil is available.
if [[ -n "$app" ]] && command -v hdiutil >/dev/null; then
  rm -f dist/JPlayer-1.1.0-macos.dmg
  hdiutil create -volname "JPlayer" -srcfolder "$app" -ov -format UDZO dist/JPlayer-1.1.0-macos.dmg
fi
ls -lh dist
