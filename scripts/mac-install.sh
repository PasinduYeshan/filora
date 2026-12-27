#!/usr/bin/env bash
# Build Filora for the Mac and put it in Applications, keeping the app's data.
#
#   scripts/mac-install.sh [--dir FOLDER] [--no-launch]
#
#   --dir        where to install it (default: /Applications)
#   --no-launch  install without opening the app
#
# It is signed with the Apple Development certificate Xcode made for your Apple ID
# when there is one, else for this Mac only. With the certificate, a later build is
# the same app to the Keychain; without it, the Mac asks again for access to your
# saved keys after each build, and may ask before Filora opens its earlier data.
# Needs Xcode and xcodegen (brew install xcodegen).
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
dir="/Applications"
launch=true
while [[ $# -gt 0 ]]; do
  case "$1" in
    --dir) dir="${2:?--dir needs a value}"; shift 2 ;;
    --no-launch) launch=false; shift ;;
    -h|--help) sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "mac-install.sh: unknown option $1 (see --help)" >&2; exit 2 ;;
  esac
done

fail() { echo "mac-install.sh: $*" >&2; exit 1; }
command -v xcodebuild >/dev/null || fail "Xcode is not installed"
command -v xcodegen >/dev/null || fail "xcodegen is missing; install it with: brew install xcodegen"
[[ -d "$dir" && -w "$dir" ]] || fail "can't write to $dir; pass another folder with --dir"

app="$(cd "$dir" && pwd)/Filora.app"
bundle_id="com.yeshandev.filora.mac"

# Only ever replace Filora itself, and not while it is open.
check_target() {
  [[ -e "$app" ]] || return 0
  [[ "$(/usr/libexec/PlistBuddy -c 'Print CFBundleIdentifier' "$app/Contents/Info.plist" 2>/dev/null)" == "$bundle_id" ]] ||
    fail "$app is a different app; pass another folder with --dir"
  ! pgrep -f "$app/Contents/MacOS/Filora" >/dev/null || fail "Filora is open; quit it and run this again"
}
check_target

cd "$root/ios"
xcodegen generate -q
mkdir -p build
log="$root/ios/build/mac-install.log"
# Spotlight skips a folder named .noindex, so a search finds the installed app and not this copy too.
args=(-project Kinema.xcodeproj -scheme KinemaMac -configuration Release
  -destination "platform=macOS,arch=$(uname -m)" -derivedDataPath build/dd-mac.noindex
  'OTHER_SWIFT_FLAGS=$(inherited) -Xfrontend -solver-scope-threshold=10000000 -Xfrontend -solver-memory-threshold=2000000000')
identity="$(security find-identity -v -p codesigning | sed -n 's/.*) \([0-9A-F]\{40\}\) "Apple Development.*/\1/p' | head -1)"
[[ -n "$identity" ]] && args+=(FILORA_SIGN_IDENTITY="$identity")

echo "Building (the first build takes a few minutes)…"
if ! xcodebuild "${args[@]}" build >"$log" 2>&1; then
  grep -E "error:" "$log" | sort -u | head -5 >&2
  fail "build failed; the full log is in $log"
fi
built="$root/ios/build/dd-mac.noindex/Build/Products/Release/Filora.app"
codesign --verify --deep --strict "$built" || fail "the built app's signature is broken"

check_target
# Copied in full first, so a copy that fails leaves the installed app as it was.
staged="$(mktemp -d "$(dirname "$app")/.filora-install.XXXXXX")"
trap 'rm -rf "${staged:?}"' EXIT
ditto "$built" "$staged/Filora.app"
[[ -e "$app" ]] && rm -rf "${app:?}"
mv "$staged/Filora.app" "$app"
echo "Installed Filora $(/usr/libexec/PlistBuddy -c 'Print CFBundleShortVersionString' "$app/Contents/Info.plist") in $dir."
if $launch; then open "$app"; fi
