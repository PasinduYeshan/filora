#!/usr/bin/env bash
# Build Filora for iPad, sign it with your own Apple ID and install it on your iPad,
# keeping the app's data.
#
#   scripts/ipad-install.sh [--team TEAM_ID] [--device NAME_OR_UDID] [--bundle-id ID] [--no-launch]
#
# Before the first run: add your Apple ID in Xcode › Settings › Accounts, connect
# the iPad by cable once to pair it, and turn on Developer Mode on it. After that it
# also installs over Wi-Fi, with the iPad unlocked on the same network as this Mac.
#   --team       your team ID. Without it, the script reads it from the Apple
#                Development certificate Xcode made for your Apple ID.
#   --device     the iPad's name or UDID. Without it, the one connected iPad.
#   --bundle-id  the app ID to sign as. Another Apple ID can't use
#                com.yeshandev.kinema, so pass your own, e.g. com.yourname.filora.
#   --no-launch  install without opening the app
# The same values can come from FILORA_TEAM, FILORA_IPAD and FILORA_BUNDLE_ID.
#
# With a free Apple ID the signature lasts 7 days; run the script again before then
# to renew it: each run gets a new profile, good for 7 days from that run. Your
# library, settings and keys are kept.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
team="${FILORA_TEAM:-}"
device="${FILORA_IPAD:-}"
bundle_id="${FILORA_BUNDLE_ID:-}"
launch=true
while [[ $# -gt 0 ]]; do
  case "$1" in
    --team) team="${2:?--team needs a value}"; shift 2 ;;
    --device) device="${2:?--device needs a value}"; shift 2 ;;
    --bundle-id) bundle_id="${2:?--bundle-id needs a value}"; shift 2 ;;
    --no-launch) launch=false; shift ;;
    -h|--help) sed -n '2,20p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "ipad-install.sh: unknown option $1 (see --help)" >&2; exit 2 ;;
  esac
done

fail() { echo "ipad-install.sh: $*" >&2; exit 1; }
command -v xcodebuild >/dev/null || fail "Xcode is not installed"
command -v xcodegen >/dev/null || fail "xcodegen is missing; install it with: brew install xcodegen"

# The team: the OU of an Apple Development certificate in the keychain.
if [[ -z "$team" ]]; then
  teams=()
  while read -r t; do [[ -n "$t" ]] && teams+=("$t"); done < <(
    security find-certificate -a -c "Apple Development" -p 2>/dev/null |
      awk '/BEGIN CERT/{c=""} {c=c $0 "\n"} /END CERT/{printf "%s", c | "openssl x509 -noout -subject"; close("openssl x509 -noout -subject")}' |
      sed -n 's/.*OU *= *\([A-Z0-9]\{10\}\).*/\1/p' | sort -u)
  if [[ ${#teams[@]} -eq 0 ]]; then
    fail "no Apple Development certificate found. Add your Apple ID in Xcode › Settings › Accounts, then click Manage Certificates › + › Apple Development."
  elif [[ ${#teams[@]} -gt 1 ]]; then
    fail "more than one team (${teams[*]}); pass one with --team"
  fi
  team="${teams[0]}"
fi

# The iPad, before the slow build, so a missing one fails fast.
json="$(mktemp -t filora-devices).json"
trap 'rm -f "$json"' EXIT
xcrun devicectl list devices --json-output "$json" >/dev/null 2>&1 || fail "couldn't list devices (xcrun devicectl)"
read -r udid name < <(python3 -I - "$json" "$device" <<'PY'
import json, sys
devices = json.load(open(sys.argv[1]))["result"]["devices"]
want = sys.argv[2]
ipads = [d for d in devices
         if d["hardwareProperties"].get("reality") == "physical"
         and d["hardwareProperties"].get("deviceType") == "iPad"]
if want:
    ipads = [d for d in ipads if want in (d["hardwareProperties"].get("udid"), d["deviceProperties"].get("name"))]
else:
    ipads = [d for d in ipads if d["connectionProperties"].get("tunnelState") == "connected"] or ipads
if len(ipads) != 1:
    names = ", ".join(d["deviceProperties"]["name"] for d in ipads) or "none"
    print("-", f"{len(ipads)} iPads found ({names})")
else:
    d = ipads[0]
    print(d["hardwareProperties"]["udid"], d["deviceProperties"]["name"])
PY
)
[[ "$udid" != "-" ]] || fail "$name. Unlock the iPad and keep it on the same Wi-Fi as this Mac (or connect it by cable), or pass --device."
echo "iPad: $name ($udid), team $team${bundle_id:+, app ID $bundle_id}"

cd "$root/ios"
xcodegen generate -q
log="$root/ios/build/ipad-install.log"
mkdir -p "$root/ios/build"
args=(-project Kinema.xcodeproj -scheme Kinema -configuration Release
  -destination "id=$udid" -derivedDataPath build/dd-device
  -allowProvisioningUpdates DEVELOPMENT_TEAM="$team"
  'OTHER_SWIFT_FLAGS=$(inherited) -Xfrontend -solver-scope-threshold=10000000 -Xfrontend -solver-memory-threshold=2000000000')
[[ -n "$bundle_id" ]] && args+=(PRODUCT_BUNDLE_IDENTIFIER="$bundle_id")

# Xcode reuses a cached team profile until it is nearly expired, so a renewal
# would keep the old end date. Remove the cached profiles for this app ID first,
# so -allowProvisioningUpdates makes a new one that lasts the full 7 days.
want_id="$team.${bundle_id:-$(sed -n 's/^ *PRODUCT_BUNDLE_IDENTIFIER: *//p' project.yml | head -1)}"
for dir in "$HOME/Library/Developer/Xcode/UserData/Provisioning Profiles" "$HOME/Library/MobileDevice/Provisioning Profiles"; do
  [[ -d "$dir" ]] || continue
  for f in "$dir"/*.mobileprovision; do
    [[ -f "$f" ]] || continue
    plist="$(security cms -D -i "$f" 2>/dev/null)" || continue
    [[ "$(plutil -extract Entitlements.application-identifier raw - <<<"$plist" 2>/dev/null)" == "$want_id" ]] &&
      [[ "$(plutil -extract Name raw - <<<"$plist" 2>/dev/null)" == "iOS Team Provisioning Profile:"* ]] &&
      rm -f "$f"
  done
done

echo "Building and signing (the first build takes a few minutes)…"
if ! xcodebuild "${args[@]}" build >"$log" 2>&1; then
  grep -E "error:" "$log" | sort -u | head -5 >&2
  if grep -q "is not available\|cannot be registered\|failed to register" "$log"; then
    echo "ipad-install.sh: that app ID belongs to another team. Pass your own: --bundle-id com.yourname.filora" >&2
  elif grep -q "No Account for Team\|No signing certificate\|requires a development team" "$log"; then
    echo "ipad-install.sh: Xcode can't sign for team $team. Add your Apple ID in Xcode › Settings › Accounts." >&2
  fi
  fail "build failed; the full log is in $log"
fi
app="$root/ios/build/dd-device/Build/Products/Release-iphoneos/Kinema.app"

echo "Installing…"
xcrun devicectl device install app --device "$udid" "$app" >/dev/null 2>>"$log" ||
  fail "install failed. Is the iPad unlocked, with Developer Mode on? Details in $log"

version="$(/usr/libexec/PlistBuddy -c 'Print CFBundleShortVersionString' "$app/Info.plist")"
app_id="$(/usr/libexec/PlistBuddy -c 'Print CFBundleIdentifier' "$app/Info.plist")"
expires="$(security cms -D -i "$app/embedded.mobileprovision" 2>/dev/null | plutil -extract ExpirationDate raw - 2>/dev/null || true)"
echo "Installed Filora $version on $name."
[[ -n "$expires" ]] && echo "Signed until $(date -j -f '%Y-%m-%dT%H:%M:%SZ' "$expires" '+%e %B %Y' 2>/dev/null | sed 's/^ //' || echo "$expires"); run this script again before then."

if $launch; then
  if ! out="$(xcrun devicectl device process launch --device "$udid" "$app_id" 2>&1)"; then
    if [[ "$out" == *"invalid code signature"* || "$out" == *"untrusted"* || "$out" == *"profile has not been explicitly trusted"* ]]; then
      echo "To open it the first time, trust yourself on the iPad: Settings › General › VPN & Device Management › your Apple ID › Trust."
    else
      echo "Installed, but couldn't open it (is the iPad locked?). Open Filora on the iPad."
    fi
  fi
fi
