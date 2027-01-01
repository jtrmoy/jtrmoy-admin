#!/bin/bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

BUILD="$ROOT/.build"
PREFIX="$BUILD/vendor"
SRC="$BUILD/src"
DIST="$ROOT/dist"
APP="$DIST/JShare.app"
MACOSX_MIN="13.0"
ARCH="arm64"
TARGET="${ARCH}-apple-macosx${MACOSX_MIN}"
SDK="$(xcrun --sdk macosx --show-sdk-path)"
JOBS="$(sysctl -n hw.ncpu)"

need() {
  command -v "$1" >/dev/null 2>&1 || {
    echo "Missing required tool: $1" >&2
    exit 1
  }
}

need clang
need make
need tar
need pkg-config
need swift
need swiftc
need codesign
need hdiutil
need iconutil
need xcrun

mkdir -p "$BUILD" "$SRC" "$DIST" "$PREFIX"

echo "==> Building libusb 1.0.30 and libmtp 1.1.23 (static, ${ARCH})"
if [[ ! -f "$PREFIX/lib/libmtp.a" || ! -f "$PREFIX/lib/libusb-1.0.a" ]]; then
  rm -rf "$SRC/libusb-1.0.30" "$SRC/libmtp-1.1.23"
  tar -xjf "$ROOT/Vendor/libusb-1.0.30.tar.bz2" -C "$SRC"
  tar -xzf "$ROOT/Vendor/libmtp-1.1.23.tar.gz" -C "$SRC"

  pushd "$SRC/libusb-1.0.30" >/dev/null
  ./configure --prefix="$PREFIX" --disable-shared --enable-static \
    ac_cv_func_pipe2=no \
    CC=clang CFLAGS="-arch ${ARCH} -mmacosx-version-min=${MACOSX_MIN}"
  make -j"$JOBS"
  make install
  popd >/dev/null

  pushd "$SRC/libmtp-1.1.23" >/dev/null
  PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig" \
  ./configure --prefix="$PREFIX" --disable-shared --enable-static --disable-mtpz --disable-nls \
    CC=clang CFLAGS="-arch ${ARCH} -mmacosx-version-min=${MACOSX_MIN} -I$PREFIX/include" \
    LDFLAGS="-L$PREFIX/lib"
  make -C src -j"$JOBS"
  mkdir -p "$PREFIX/lib" "$PREFIX/include"
  cp src/.libs/libmtp.a "$PREFIX/lib/libmtp.a"
  cp src/libmtp.h "$PREFIX/include/libmtp.h"
  popd >/dev/null
fi

echo "==> Running unit tests"
swift test --package-path "$ROOT"

echo "==> Creating app icon"
mkdir -p "$ROOT/Resources"
if [[ ! -f "$ROOT/Resources/AppIcon.icns" ]]; then
  swift "$ROOT/scripts/make-icon.swift" "$ROOT/Resources/jshare-icon-source.jpg" "$ROOT/Resources/AppIcon.icns"
fi

echo "==> Compiling JShare"
mkdir -p "$BUILD/obj"
clang -c "$ROOT/Sources/CLibMTP/jshare_mtp.c" \
  -o "$BUILD/obj/jshare_mtp.o" \
  -arch "$ARCH" -mmacosx-version-min="$MACOSX_MIN" \
  -I"$ROOT/Sources/CLibMTP/include" \
  -I"$PREFIX/include" \
  -I"$PREFIX/include/libusb-1.0" \
  -isysroot "$SDK"

SWIFT_SOURCES=(
  "$ROOT"/Sources/JShareCore/*.swift
  "$ROOT"/Sources/JShareMTP/*.swift
  "$ROOT"/Sources/JShare/*.swift
)

swiftc -O -parse-as-library \
  -swift-version 5 \
  -target "$TARGET" \
  -sdk "$SDK" \
  -import-objc-header "$ROOT/Sources/CLibMTP/include/jshare_mtp.h" \
  -I "$ROOT/Sources/CLibMTP/include" \
  -I "$PREFIX/include" \
  -I "$PREFIX/include/libusb-1.0" \
  "${SWIFT_SOURCES[@]}" \
  "$BUILD/obj/jshare_mtp.o" \
  "$PREFIX/lib/libmtp.a" \
  "$PREFIX/lib/libusb-1.0.a" \
  -liconv -lobjc \
  -framework IOKit \
  -framework CoreFoundation \
  -framework Security \
  -framework AppKit \
  -framework SwiftUI \
  -framework UniformTypeIdentifiers \
  -framework Foundation \
  -Xlinker -sectcreate -Xlinker __TEXT -Xlinker __info_plist -Xlinker "$ROOT/Resources/Info.plist" \
  -o "$BUILD/JShare"

echo "==> Assembling JShare.app"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp "$BUILD/JShare" "$APP/Contents/MacOS/JShare"
cp "$ROOT/Resources/Info.plist" "$APP/Contents/Info.plist"
cp "$ROOT/Resources/AppIcon.icns" "$APP/Contents/Resources/AppIcon.icns"
cp "$ROOT/LICENSE" "$APP/Contents/Resources/LICENSE"
cp "$ROOT/THIRD_PARTY_NOTICES" "$APP/Contents/Resources/THIRD_PARTY_NOTICES"
cp "$ROOT/Vendor/COPYING.libmtp" "$APP/Contents/Resources/COPYING.libmtp"
cp "$ROOT/Vendor/COPYING.libusb" "$APP/Contents/Resources/COPYING.libusb"
printf 'APPL????' > "$APP/Contents/PkgInfo"

echo "==> Ad-hoc signing JShare.app"
codesign --force --deep --sign - --entitlements "$ROOT/Resources/JShare.entitlements" "$APP"

echo "==> Creating JShare.dmg"
DMG_ROOT="$BUILD/dmg"
rm -rf "$DMG_ROOT"
mkdir -p "$DMG_ROOT"
cp -R "$APP" "$DMG_ROOT/JShare.app"
ln -s /Applications "$DMG_ROOT/Applications"
rm -f "$DIST/JShare.dmg"
hdiutil create -volname "JShare" -srcfolder "$DMG_ROOT" -ov -format UDZO "$DIST/JShare.dmg"

echo
echo "Built:"
echo "  $APP"
echo "  $DIST/JShare.dmg"
echo
echo "This build is ad-hoc signed. If Gatekeeper blocks it, right-click JShare.app and choose Open."
