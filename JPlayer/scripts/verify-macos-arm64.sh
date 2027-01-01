#!/usr/bin/env bash
# Fail if any Mach-O inside the app is not arm64-only.
set -euo pipefail
app="${1:?usage: verify-macos-arm64.sh JPlayer.app}"
fail=0
count=0
while IFS= read -r -d '' file; do
  if file "$file" | grep -q 'Mach-O'; then
    count=$((count + 1))
    info="$(lipo -info "$file" 2>/dev/null || true)"
    echo "$info  $file"
    if ! echo "$info" | grep -q 'arm64'; then
      echo "NOT ARM64: $file" >&2
      fail=1
    fi
    if echo "$info" | grep -Eq 'x86_64|i386'; then
      echo "CONTAINS INTEL SLICE: $file" >&2
      fail=1
    fi
    archs="$(lipo -archs "$file" 2>/dev/null || true)"
    if [[ "$archs" != "arm64" ]]; then
      echo "UNEXPECTED ARCHS '$archs': $file" >&2
      fail=1
    fi
    if ! codesign -v "$file"; then
      echo "INVALID SIGNATURE: $file" >&2
      fail=1
    fi
  fi
done < <(find "$app" -type f -print0)
echo "checked $count Mach-O files"
if ! codesign --verify --deep --strict "$app"; then
  echo "INVALID BUNDLE SIGNATURE: $app" >&2
  fail=1
fi
exit "$fail"
