#!/usr/bin/env bash
# Ad-hoc sign every Mach-O under a directory or bundle, then fail if any signature is invalid.
# Call this after install_name_tool or any other rewrite. Sign nested files before the .app bundle.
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

if [[ "$verify_only" -eq 0 ]]; then
  signed=0
  while IFS= read -r -d '' file; do
    if file "$file" | grep -q 'Mach-O'; then
      codesign --force --sign - --timestamp=none "$file"
      signed=$((signed + 1))
    fi
  done < <(find "$target" -type f -print0)
  echo "ad-hoc signed $signed Mach-O files under $target"
fi

failed=0
checked=0
while IFS= read -r -d '' file; do
  if file "$file" | grep -q 'Mach-O'; then
    checked=$((checked + 1))
    if ! codesign -v "$file"; then
      echo "INVALID SIGNATURE: $file" >&2
      failed=1
    fi
  fi
done < <(find "$target" -type f -print0)
echo "verified $checked Mach-O signatures under $target"
exit "$failed"
