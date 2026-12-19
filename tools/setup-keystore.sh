#!/usr/bin/env bash
set -euo pipefail

# Prepares both release (my-upload-key.jks, alias 'upload') and debug (debug.keystore)
# keystores so Gradle assembleRelease and testDebugUnitTest succeed in CI without
# modifying app/build.gradle.kts signingConfigs.

ROOT_DIR="$(pwd)"
RELEASE_KEYSTORE="${KEYSTORE_PATH:-${ROOT_DIR}/my-upload-key.jks}"
DEBUG_KEYSTORE="${ROOT_DIR}/debug.keystore"
SIGNING_SOURCE="ephemeral"

EFFECTIVE_STORE_PASS="${STORE_PASSWORD:-android}"
EFFECTIVE_KEY_PASS="${KEY_PASSWORD:-android}"

if [ -n "${SIGNING_KEYSTORE_BASE64:-}" ]; then
  echo "Decoding release keystore from SIGNING_KEYSTORE_BASE64..."
  printf '%s' "$SIGNING_KEYSTORE_BASE64" | tr -d '[:space:]' | base64 -d > "$RELEASE_KEYSTORE"
  SIGNING_SOURCE="secret:SIGNING_KEYSTORE_BASE64"
elif [ -f "$RELEASE_KEYSTORE" ]; then
  echo "Using existing release keystore at $RELEASE_KEYSTORE"
  SIGNING_SOURCE="file:my-upload-key.jks"
else
  echo "No release keystore found; generating ephemeral release keystore (alias=upload)..."
  keytool -genkeypair -v \
    -keystore "$RELEASE_KEYSTORE" \
    -alias upload \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -storepass "$EFFECTIVE_STORE_PASS" \
    -keypass "$EFFECTIVE_KEY_PASS" \
    -dname "CN=TileFinder CI,O=TileFinder,C=US"
  SIGNING_SOURCE="ephemeral"
fi

if [ -n "${DEBUG_KEYSTORE_BASE64:-}" ]; then
  echo "Decoding debug keystore from DEBUG_KEYSTORE_BASE64..."
  printf '%s' "$DEBUG_KEYSTORE_BASE64" | tr -d '[:space:]' | base64 -d > "$DEBUG_KEYSTORE"
elif [ -f "${ROOT_DIR}/debug.keystore.base64" ]; then
  echo "Decoding debug keystore from debug.keystore.base64..."
  tr -d '[:space:]' < "${ROOT_DIR}/debug.keystore.base64" | base64 -d > "$DEBUG_KEYSTORE"
elif [ ! -f "$DEBUG_KEYSTORE" ]; then
  echo "Generating fallback debug keystore..."
  keytool -genkeypair -v \
    -keystore "$DEBUG_KEYSTORE" \
    -alias androiddebugkey \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -storepass android \
    -keypass android \
    -dname "CN=Android Debug,O=Android,C=US"
fi

# Verify keystore integrity and capture SHA-256 fingerprint
CERT_SHA256="$("$(dirname "$0")/verify-keystore.sh" "$RELEASE_KEYSTORE" "upload" "$EFFECTIVE_STORE_PASS" || echo "unknown")"

# Export env vars for subsequent Gradle steps matching app/build.gradle.kts
if [ -n "${GITHUB_ENV:-}" ]; then
  {
    echo "KEYSTORE_PATH=$RELEASE_KEYSTORE"
    echo "STORE_PASSWORD=$EFFECTIVE_STORE_PASS"
    echo "KEY_PASSWORD=$EFFECTIVE_KEY_PASS"
  } >> "$GITHUB_ENV"
fi

if [ -n "${GITHUB_OUTPUT:-}" ]; then
  {
    echo "signing_source=$SIGNING_SOURCE"
    echo "cert_sha256=$CERT_SHA256"
  } >> "$GITHUB_OUTPUT"
fi

echo "Keystore ready (source=$SIGNING_SOURCE, sha256=$CERT_SHA256)"
