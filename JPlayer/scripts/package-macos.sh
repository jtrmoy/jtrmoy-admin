#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
if [[ "$(uname -m)" != "arm64" ]]; then
  echo "Package the Mac app on Apple Silicon so the runtime is arm64." >&2
  exit 1
fi
if [[ ! -f desktop/natives/macos/libmpv.2.dylib || ! -f desktop/natives/macos/libjplayer_mac.dylib ]]; then
  ./scripts/build-macos-libmpv.sh
fi

./gradlew :desktop:createDistributable
app="$(find desktop/build/compose/binaries/main -name 'JPlayer.app' -type d | head -1)"
if [[ -z "$app" ]]; then
  echo "JPlayer.app was not produced" >&2
  exit 1
fi

resources="$app/Contents/app/resources"
mkdir -p "$resources/macos"
cp -R desktop/natives/macos/. "$resources/macos/"

# Replace the packaged runtime with a jlink image that contains only the modules JPlayer loads.
jars=()
while IFS= read -r jar; do jars+=("$jar"); done < <(find "$app/Contents/app" -name '*.jar')
modules="$(jdeps --multi-release 21 --ignore-missing-deps --print-module-deps "${jars[@]}" | tr -d '[:space:]')"
modules="${modules},jdk.unsupported,java.desktop,java.logging,java.naming,java.xml,jdk.crypto.ec,java.prefs,jdk.zipfs,java.management,java.instrument,java.datatransfer,jdk.accessibility"
runtime="$app/Contents/runtime/Contents/Home"
rm -rf "$app/Contents/runtime"
jlink --add-modules "$modules" \
  --strip-debug --no-header-files --no-man-pages --compress=zip-6 \
  --output "$runtime"
# jpackage launchers expect the runtime home at Contents/runtime/Contents/Home on modern JDKs,
# and also accept Contents/runtime. Keep the Home layout and a compatibility link if needed.
if [[ ! -x "$app/Contents/MacOS/JPlayer" ]]; then
  echo "Missing app launcher" >&2
  exit 1
fi

# JVM limits for an 8 GB Mac. Compose writes these into the app config when jvmArgs are set,
# and this block makes sure the packaged config still contains them after the runtime swap.
cfg="$(find "$app/Contents" -name '*.cfg' | head -1)"
if [[ -n "$cfg" ]]; then
  grep -q 'UseG1GC' "$cfg" || printf '\njava-options=-Xms64m\njava-options=-Xmx512m\njava-options=-XX:+UseG1GC\n' >> "$cfg"
  # Drop ZGC if an older config still contains it.
  if grep -q 'UseZGC' "$cfg"; then
    grep -v 'UseZGC\|ZGenerational' "$cfg" > "$cfg.tmp" && mv "$cfg.tmp" "$cfg"
  fi
fi

plist="$app/Contents/Info.plist"
/usr/libexec/PlistBuddy -c 'Set :NSHumanReadableCopyright © 2027 Jyotirmoy Mondal' "$plist" 2>/dev/null \
  || /usr/libexec/PlistBuddy -c 'Add :NSHumanReadableCopyright string © 2027 Jyotirmoy Mondal' "$plist"
/usr/libexec/PlistBuddy -c 'Set :LSMinimumSystemVersion 12.0' "$plist" 2>/dev/null \
  || /usr/libexec/PlistBuddy -c 'Add :LSMinimumSystemVersion string 12.0' "$plist"
/usr/libexec/PlistBuddy -c 'Add :NSHighResolutionCapable bool true' "$plist" 2>/dev/null || true

# Sign nested Mach-O files after every rewrite, including install_name_tool fixups and the
# jlink runtime swap. codesign --deep does not reliably refresh dylibs stored as app resources,
# and dyld kills the process if a loaded dylib still has a signature from before the rewrite.
./scripts/sign-macos-macho.sh "$app/Contents"

# Ad-hoc sign the bundle after the nested files. Do not enable the hardened runtime.
codesign --force --sign - --timestamp=none "$app"
codesign --verify --deep --strict "$app"
codesign -dv --verbose=2 "$app" 2>&1 | sed -n '1,20p'
if codesign -dv --verbose=2 "$app" 2>&1 | grep -q 'runtime'; then
  echo "Hardened runtime is enabled; native libraries may fail to load." >&2
  exit 1
fi

# Bundle signing must not leave a nested Mach-O with an invalid signature.
./scripts/sign-macos-macho.sh --verify-only "$app/Contents"
./scripts/verify-macos-arm64.sh "$app"

mkdir -p dist
stage="$(mktemp -d)"
cp -R "$app" "$stage/JPlayer.app"
ln -s /Applications "$stage/Applications"
rm -f dist/JPlayer-1.1.1-macos-arm64.dmg
hdiutil create -volname "JPlayer" -srcfolder "$stage" -ov -format UDZO dist/JPlayer-1.1.1-macos-arm64.dmg
rm -rf "$stage"
ls -lh dist/JPlayer-1.1.1-macos-arm64.dmg
