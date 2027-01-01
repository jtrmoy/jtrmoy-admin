#!/usr/bin/env bash
# Build an arm64 libmpv with Vulkan/MoltenVK and NSView embedding.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
prefix="$root/desktop/natives/macos-build"
out="$root/desktop/natives/macos"
src="$root/desktop/natives/macos-src"
arch="$(uname -m)"
if [[ "$arch" != "arm64" ]]; then
  echo "This libmpv build must run on Apple Silicon, not $arch" >&2
  exit 1
fi

if ! command -v brew >/dev/null; then
  echo "Homebrew is required to build arm64 libmpv" >&2
  exit 1
fi
brew list meson >/dev/null 2>&1 || brew install meson ninja pkg-config
for formula in ffmpeg libass libplacebo molten-vk vulkan-loader vulkan-headers jpeg-turbo uchardet little-cms2; do
  brew list "$formula" >/dev/null 2>&1 || brew install "$formula"
done

rm -rf "$src" "$prefix"
mkdir -p "$src" "$out"
git clone --depth 1 --branch mac-wid-embedding https://github.com/kirakirag/mpv.git "$src/mpv"
git -C "$src/mpv" checkout a948083eb6650bce794e164a90356ff9eb19012d

export PKG_CONFIG_PATH="$(brew --prefix)/lib/pkgconfig:$(brew --prefix)/share/pkgconfig:${PKG_CONFIG_PATH:-}"
meson setup "$src/build" "$src/mpv" \
  --prefix="$prefix" \
  --buildtype=release \
  -Dlibmpv=true \
  -Dcplayer=false \
  -Dgpl=true \
  -Dvulkan=enabled \
  -Dswift-build=enabled \
  -Dcocoa=enabled \
  -Dvideotoolbox-gl=disabled \
  -Dvideotoolbox-pl=enabled
ninja -C "$src/build"
meson install -C "$src/build"

# Collect libmpv and every non-system dependency, then force arm64 and @loader_path.
python3 - "$prefix" "$out" <<'PY'
import os, shutil, subprocess, sys
prefix, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
# Start from the installed libmpv and walk dependencies.
queue = []
for root, dirs, files in os.walk(prefix):
    for name in files:
        if name.endswith(".dylib"):
            queue.append(os.path.join(root, name))
seen = set()
copied = []
while queue:
    path = os.path.realpath(queue.pop())
    if path in seen or not os.path.exists(path):
        continue
    seen.add(path)
    base = os.path.basename(path)
    dest = os.path.join(out, base)
    shutil.copy2(path, dest)
    copied.append(dest)
    try:
        text = subprocess.check_output(["otool", "-L", path], text=True)
    except subprocess.CalledProcessError:
        continue
    for line in text.splitlines()[1:]:
        dep = line.strip().split(" ", 1)[0]
        if dep.startswith("/usr/lib") or dep.startswith("/System"):
            continue
        if dep.startswith("@rpath/") or dep.startswith("@loader_path/"):
            name = dep.split("/")[-1]
            # Search brew and the build prefix.
            candidates = []
            for folder in [prefix, "/opt/homebrew/lib", "/opt/homebrew/opt"]:
                for dirpath, _, filenames in os.walk(folder):
                    if name in filenames:
                        candidates.append(os.path.join(dirpath, name))
                        break
            if candidates:
                queue.append(candidates[0])
        elif os.path.exists(dep):
            queue.append(dep)

# Also bundle MoltenVK explicitly.
for extra in [
    "/opt/homebrew/lib/libMoltenVK.dylib",
    "/opt/homebrew/opt/molten-vk/lib/libMoltenVK.dylib",
    "/opt/homebrew/lib/libvulkan.1.dylib",
    "/opt/homebrew/opt/vulkan-loader/lib/libvulkan.1.dylib",
]:
    if os.path.exists(extra):
        dest = os.path.join(out, os.path.basename(extra))
        if not os.path.exists(dest):
            shutil.copy2(extra, dest)
            copied.append(dest)

for dest in copied:
    archs = subprocess.check_output(["lipo", "-archs", dest], text=True).strip()
    if archs != "arm64":
        subprocess.check_call(["lipo", dest, "-thin", "arm64", "-output", dest + ".arm64"])
        os.replace(dest + ".arm64", dest)
    subprocess.check_call(["install_name_tool", "-id", "@loader_path/" + os.path.basename(dest), dest])
    text = subprocess.check_output(["otool", "-L", dest], text=True)
    for line in text.splitlines()[1:]:
        dep = line.strip().split(" ", 1)[0]
        if dep.startswith("/usr/lib") or dep.startswith("/System") or dep.startswith("@loader_path/"):
            continue
        name = os.path.basename(dep)
        if os.path.exists(os.path.join(out, name)):
            subprocess.check_call(["install_name_tool", "-change", dep, "@loader_path/" + name, dest])
    subprocess.call(["install_name_tool", "-add_rpath", "@loader_path", dest], stderr=subprocess.DEVNULL)

icd = {
    "file_format_version": "1.0.0",
    "ICD": {
        "library_path": "./libMoltenVK.dylib",
        "api_version": "1.2.0",
        "is_portability_driver": True,
    },
}
import json
with open(os.path.join(out, "MoltenVK_icd.json"), "w") as handle:
    json.dump(icd, handle)
print("bundled", len(copied), "dylibs")
PY

# Compile the AppKit helper as arm64 only.
clang -arch arm64 -fobjc-arc -dynamiclib \
  -framework AppKit -framework AVFoundation -framework CoreMedia -framework ImageIO -framework UniformTypeIdentifiers \
  -o "$out/libjplayer_mac.dylib" \
  "$root/desktop/src/macos/native/jplayer_mac.m"
install_name_tool -id "@loader_path/libjplayer_mac.dylib" "$out/libjplayer_mac.dylib"

# install_name_tool rewrites load commands and invalidates any existing signature.
# Re-sign every dylib after those fixups, and fail if a signature is still invalid.
"$root/scripts/sign-macos-macho.sh" "$out"

echo "arm64 playback libraries:"
file "$out"/*.dylib
lipo -info "$out/libmpv.2.dylib" "$out/libjplayer_mac.dylib"
