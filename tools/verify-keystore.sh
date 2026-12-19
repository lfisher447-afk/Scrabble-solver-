#!/usr/bin/env bash
set -euo pipefail

KEYSTORE_FILE="${1:-my-upload-key.jks}"
KEY_ALIAS="${2:-upload}"
KEY_PASS="${3:-${STORE_PASSWORD:-android}}"

if [ ! -f "$KEYSTORE_FILE" ]; then
  echo "Error: Keystore not found at $KEYSTORE_FILE" >&2
  exit 1
fi

keytool -list -v \
  -keystore "$KEYSTORE_FILE" \
  -alias "$KEY_ALIAS" \
  -storepass "$KEY_PASS" \
  | sed -n 's/.*SHA256:[[:space:]]*//p' \
  | head -n1
