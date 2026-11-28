#!/usr/bin/env bash
set -euo pipefail

# CrossBoard Automated Release Build Script
# Usage:
#   bash appbuild_script.sh        # Builds both release AAB (bundleRelease) and APK (assembleRelease)
#   bash appbuild_script.sh aab    # Builds only the Play Store App Bundle (.aab)
#   bash appbuild_script.sh apk    # Builds only the signed Release APK (.apk)

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_ROOT"

MODE="${1:-all}"
SIGNING_ENV_FILE="${PROJECT_ROOT}/.release-signing.env"
KEY_ALIAS="upload"

echo "==> CrossBoard Production Release Builder"
echo "    Project root: ${PROJECT_ROOT}"

# Verify required tools
if ! command -v keytool >/dev/null 2>&1; then
  echo "ERROR: 'keytool' not found. Please install JDK 17+ and ensure JAVA_HOME/bin is in PATH." >&2
  exit 1
fi

# Detect Gradle binary
if [[ -x "${PROJECT_ROOT}/gradlew" ]]; then
  GRADLE_CMD="./gradlew"
elif command -v gradle >/dev/null 2>&1; then
  GRADLE_CMD="gradle"
else
  echo "ERROR: Neither './gradlew' nor system 'gradle' was found in PATH." >&2
  exit 1
fi

# Preserve any explicitly passed environment variables
EXPLICIT_KEYSTORE_PATH="${KEYSTORE_PATH:-}"
EXPLICIT_STORE_PASSWORD="${STORE_PASSWORD:-}"
EXPLICIT_KEY_PASSWORD="${KEY_PASSWORD:-}"

# Load previously generated local signing config if present
if [[ -f "$SIGNING_ENV_FILE" ]]; then
  # shellcheck disable=SC1090
  source "$SIGNING_ENV_FILE"
fi

# Explicit environment variables take precedence
KEYSTORE_PATH="${EXPLICIT_KEYSTORE_PATH:-${KEYSTORE_PATH:-${PROJECT_ROOT}/my-upload-key.jks}}"
STORE_PASSWORD="${EXPLICIT_STORE_PASSWORD:-${STORE_PASSWORD:-}}"
KEY_PASSWORD="${EXPLICIT_KEY_PASSWORD:-${KEY_PASSWORD:-}}"

generate_password() {
  if command -v openssl >/dev/null 2>&1; then
    openssl rand -base64 24 | tr -dc 'A-Za-z0-9' | head -c 24
  elif command -v python3 >/dev/null 2>&1; then
    python3 -c 'import secrets, string; alphabet = string.ascii_letters + string.digits; print("".join(secrets.choice(alphabet) for _ in range(24)))'
  else
    LC_ALL=C tr -dc 'A-Za-z0-9' </dev/urandom | head -c 24
  fi
}

# Auto-create an upload keystore on first run if one does not exist
if [[ ! -f "$KEYSTORE_PATH" ]]; then
  echo "==> No upload keystore found at ${KEYSTORE_PATH}. Generating a new release keystore..."
  if [[ -z "$STORE_PASSWORD" ]]; then
    STORE_PASSWORD="$(generate_password)"
  fi
  if [[ -z "$KEY_PASSWORD" ]]; then
    KEY_PASSWORD="$STORE_PASSWORD"
  fi

  mkdir -p "$(dirname "$KEYSTORE_PATH")"
  keytool -genkeypair \
    -v \
    -storetype PKCS12 \
    -keystore "$KEYSTORE_PATH" \
    -alias "$KEY_ALIAS" \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -storepass "$STORE_PASSWORD" \
    -keypass "$KEY_PASSWORD" \
    -dname "CN=CrossBoard, OU=Mobile, O=CrossBoard, L=Unknown, ST=Unknown, C=US"

  chmod 600 "$KEYSTORE_PATH"

  cat > "$SIGNING_ENV_FILE" <<EOF
# Auto-generated local release signing config (gitignored — keep backed up safely!)
KEYSTORE_PATH="${KEYSTORE_PATH}"
STORE_PASSWORD="${STORE_PASSWORD}"
KEY_PASSWORD="${KEY_PASSWORD}"
EOF
  chmod 600 "$SIGNING_ENV_FILE"

  echo "==> Created upload keystore: ${KEYSTORE_PATH}"
  echo "==> Saved credentials locally in: ${SIGNING_ENV_FILE} (gitignored; back up both files to sign future updates!)"
else
  echo "==> Using existing upload keystore: ${KEYSTORE_PATH}"
  if [[ -z "$STORE_PASSWORD" ]]; then
    read -rsp "Enter STORE_PASSWORD for ${KEYSTORE_PATH}: " STORE_PASSWORD
    echo
  fi
  if [[ -z "$KEY_PASSWORD" ]]; then
    KEY_PASSWORD="$STORE_PASSWORD"
  fi
fi

export KEYSTORE_PATH
export STORE_PASSWORD
export KEY_PASSWORD

# Determine Gradle tasks to execute
TASKS=()
case "$MODE" in
  aab|bundle)
    TASKS+=(":app:bundleRelease")
    ;;
  apk)
    TASKS+=(":app:assembleRelease")
    ;;
  all)
    TASKS+=(":app:bundleRelease" ":app:assembleRelease")
    ;;
  *)
    echo "Usage: bash appbuild_script.sh [all|aab|apk]" >&2
    exit 1
    ;;
esac

echo "==> Running ${GRADLE_CMD} ${TASKS[*]} ..."
"$GRADLE_CMD" "${TASKS[@]}" --no-daemon

echo ""
echo "==> Production build complete!"

AAB_PATH="${PROJECT_ROOT}/app/build/outputs/bundle/release/app-release.aab"
APK_PATH="${PROJECT_ROOT}/app/build/outputs/apk/release/app-release.apk"

if [[ -f "$AAB_PATH" ]]; then
  echo "    Release AAB: ${AAB_PATH} ($(du -h "$AAB_PATH" | awk '{print $1}'))"
fi
if [[ -f "$APK_PATH" ]]; then
  echo "    Release APK: ${APK_PATH} ($(du -h "$APK_PATH" | awk '{print $1}'))"
fi
