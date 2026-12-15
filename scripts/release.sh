#!/usr/bin/env bash
# Build the signed release APKs into dist/: the TV app and the phone app.
#
# The release key comes from these environment variables:
#   KINEMA_TV_KEYSTORE           path to the .jks file
#   KINEMA_TV_KEYSTORE_PASSWORD  keystore password
#   KINEMA_TV_KEY_ALIAS          key alias
#   KINEMA_TV_KEY_PASSWORD       key password
# On macOS, a password that is not set is read from the login Keychain
# (generic password, service "kinema-tv-release", account "keystore").
set -euo pipefail
trap 'echo "release.sh: failed at line $LINENO" >&2' ERR

root="$(cd "$(dirname "$0")/.." && pwd)"

: "${KINEMA_TV_KEYSTORE:=$HOME/.android-keystores/kinema-tv-release.jks}"
: "${KINEMA_TV_KEY_ALIAS:=kinema-tv}"
if [[ -z "${KINEMA_TV_KEYSTORE_PASSWORD:-}" ]] && command -v security >/dev/null; then
  KINEMA_TV_KEYSTORE_PASSWORD="$(security find-generic-password -s kinema-tv-release -a keystore -w)"
fi
: "${KINEMA_TV_KEY_PASSWORD:=${KINEMA_TV_KEYSTORE_PASSWORD:-}}"

if [[ ! -f "$KINEMA_TV_KEYSTORE" || -z "${KINEMA_TV_KEYSTORE_PASSWORD:-}" ]]; then
  echo "release.sh: set KINEMA_TV_KEYSTORE and KINEMA_TV_KEYSTORE_PASSWORD" >&2
  exit 1
fi
export KINEMA_TV_KEYSTORE KINEMA_TV_KEYSTORE_PASSWORD KINEMA_TV_KEY_ALIAS KINEMA_TV_KEY_PASSWORD

(cd "$root/android" && ./gradlew -q clean \
  :shared:testDebugUnitTest :app:testDebugUnitTest :phone:testDebugUnitTest \
  :shared:lintDebug :app:lintDebug :phone:lintDebug \
  :app:assembleRelease :phone:assembleRelease)

version="$(sed -n 's/^filoraVersionName=//p' "$root/android/gradle.properties")"
mkdir -p "$root/dist"
tv="$root/android/app/build/outputs/apk/release/app-release.apk"
phone="$root/android/phone/build/outputs/apk/release/phone-release.apk"
tv_out="$root/dist/filora-$version.apk"
phone_out="$root/dist/filora-phone-$version.apk"
cp "$tv" "$tv_out"
cp "$phone" "$phone_out"
# Fixed names too, so releases/latest/download/filora.apk (and filora-phone.apk) always
# work, and the TV's name from before the rename, so links to .../kinema-tv.apk keep working.
cp "$tv" "$root/dist/filora.apk"
cp "$tv" "$root/dist/kinema-tv.apk"
cp "$phone" "$root/dist/filora-phone.apk"

sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
apksigner="$(ls -d "$sdk"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1 || true)"
for out in "$tv_out" "$phone_out"; do
  if [[ -n "$apksigner" ]]; then
    if ! certs="$("$apksigner" verify --print-certs "$out" 2>&1)"; then
      echo "$certs" >&2
      exit 1
    fi
    grep -E "Signer.* certificate (DN|SHA-256)" <<<"$certs" || true
  fi
  (cd "$root/dist" && shasum -a 256 "$(basename "$out")" > "$(basename "$out").sha256")
  echo "$out"
done
