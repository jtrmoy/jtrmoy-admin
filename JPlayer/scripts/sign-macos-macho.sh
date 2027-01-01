#!/usr/bin/env bash
# Ad-hoc sign every nested Mach-O, then fail if any signature is invalid.
# Do not codesign Contents/MacOS/<main> by itself: on a bundle that seals the app,
# and later dylib signatures then make the launcher fail codesign -v.
# Sign the .app bundle after this script returns.
# Pass --verify-only to check signatures without rewriting them.
set -euo pipefail
verify_only=0
if [[ "${1:-}" == "--verify-only" ]]; then
  verify_only=1
  shift
fi
target="${1:?usage: sign-macos-macho.sh [--verify-only] <directory-or-bundle>}"
if [[ ! -e "$target" ]]; then
  echo "Missing path to sign: $target" >&2
  exit 1
fi

is_bundle_main() {
  local file="$1"
  [[ "$file" == */Contents/MacOS/* ]] || return 1
  local macos_dir app_contents
  macos_dir="$(dirname "$file")"
  app_contents="$(dirname "$macos_dir")"
  [[ "$(basename "$macos_dir")" == "MacOS" && "$(basename "$app_contents")" == "Contents" ]]
}

if [[ "$verify_only" -eq 0 ]]; then
  signed=0
  skipped=0
  while IFS= read -r -d '' file; do
    if file "$file" | grep -q 'Mach-O'; then
      if is_bundle_main "$file"; then
        skipped=$((skipped + 1))
        continue
      fi
      codesign --force --sign - --timestamp=none "$file"
      signed=$((signed + 1))
    fi
  done < <(find "$target" -type f -print0)
  echo "ad-hoc signed $signed Mach-O files under $target; skipped $skipped bundle executables"
fi

# Before the bundle is signed, the main executable is not independently valid.
# Callers that pass --verify-only after bundle signing check every Mach-O, including the launcher.
failed=0
checked=0
while IFS= read -r -d '' file; do
  if file "$file" | grep -q 'Mach-O'; then
    if [[ "$verify_only" -eq 0 ]] && is_bundle_main "$file"; then
      continue
    fi
    checked=$((checked + 1))
    if ! codesign -v "$file"; then
      echo "INVALID SIGNATURE: $file" >&2
      failed=1
    fi
  fi
done < <(find "$target" -type f -print0)
echo "verified $checked Mach-O signatures under $target"
exit "$failed"
