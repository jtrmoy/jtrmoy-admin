#!/usr/bin/env bash
# Generate a release keystore for JPlayer. Keep the .jks and keystore.properties
# out of git. Future updates must be signed with this same keystore.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
mkdir -p "$ROOT/keystore"
STORE="$ROOT/keystore/jplayer-release.jks"
PROPS="$ROOT/keystore.properties"
if [[ -f "$STORE" ]]; then
  echo "Keystore already exists: $STORE"
  exit 0
fi
PASS="${JPLAYER_STORE_PASSWORD:-}"
if [[ -z "$PASS" ]]; then
  PASS="$(python3 - <<'PY'
import secrets, string
alphabet = string.ascii_letters + string.digits
print(''.join(secrets.choice(alphabet) for _ in range(24)))
PY
)"
fi
keytool -genkeypair -v \
  -keystore "$STORE" \
  -alias jplayer \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -storepass "$PASS" \
  -keypass "$PASS" \
  -dname "CN=JPlayer, OU=Open Source, O=JPlayer, L=Unknown, ST=Unknown, C=US"
cat > "$PROPS" <<EOF
storeFile=keystore/jplayer-release.jks
storePassword=$PASS
keyAlias=jplayer
keyPassword=$PASS
EOF
chmod 600 "$STORE" "$PROPS"
echo "Wrote $STORE and $PROPS"
