#!/bin/sh
# Runs the iOS tests of a provider as an app in a simulator: map views cannot be created in the bare
# process that `iosSimulatorArm64Test` starts.
# Usage: scripts/test-ios.sh <module, such as mapflare-apple> [simulator UDID, default: the booted one]
set -eu
cd "$(dirname "$0")/.."
module=$1
device=${2:-booted}
id=com.dauvalter.mapflare.tests
app=$module/build/test-app/MapflareTests.app

if ! link=$(./gradlew -q ":$module:linkDebugTestIosSimulatorArm64" 2>&1); then
    echo "$link"
    exit 1
fi
rm -rf "$app"
mkdir -p "$app"
cp "$module/build/bin/iosSimulatorArm64/debugTest/test.kexe" "$app/tests"
# Resource bundles that Xcode would copy from Swift packages.
if [ -d "build/kotlin/swiftPMCheckouts" ] && [ "$module" = mapflare-google ]; then
    find build/kotlin/swiftPMCheckouts -type d -name GoogleMaps.bundle -path "*/Resources/*" -prune \
        -exec cp -R {} "$app/" \;
fi
# The MapLibre SDK is a dynamic framework.
if [ "$module" = mapflare-maplibre ]; then
    mkdir -p "$app/Frameworks"
    framework=$(find build/kotlin/swiftPMCheckouts -type d -name MapLibre.framework -path "*simulator*" | head -1)
    cp -R "$framework" "$app/Frameworks/"
    install_name_tool -add_rpath @executable_path/Frameworks "$app/tests" 2>/dev/null || true
    codesign --force --sign - "$app/Frameworks/MapLibre.framework"
fi
plutil -create xml1 "$app/Info.plist"
plutil -insert CFBundleIdentifier -string "$id" "$app/Info.plist"
plutil -insert CFBundleExecutable -string tests "$app/Info.plist"
plutil -insert CFBundlePackageType -string APPL "$app/Info.plist"
plutil -insert LSRequiresIPhoneOS -bool true "$app/Info.plist"
codesign --force --sign - "$app"

xcrun simctl install "$device" "$app"
# Into files, because `--console` sometimes loses the last lines when the process ends. Passed tests
# then look like a crash.
output=$PWD/$module/build/test-app
rm -f "$output/out.log" "$output/err.log"
pid=$(xcrun simctl launch --stdout="$output/out.log" --stderr="$output/err.log" "$device" "$id" | sed 's/.*: //')
# Processes of a simulator are processes of the Mac.
seconds=0
while kill -0 "$pid" 2>/dev/null; do
    if [ "$seconds" -ge 300 ]; then
        echo "The tests still run after $seconds seconds"
        kill -9 "$pid"
        break
    fi
    sleep 1
    seconds=$((seconds + 1))
done
log=$(cat "$output/err.log" "$output/out.log")
xcrun simctl uninstall "$device" "$id"
echo "$log"
if echo "$log" | grep -q "\[  PASSED  \]" && ! echo "$log" | grep -q "\[  FAILED  \]"; then
    exit 0
fi

# Without a summary the process crashed. The log does not say why, but the crash report does.
if ! echo "$log" | grep -q "tests ran"; then
    sleep 15
    find ~/Library/Logs/DiagnosticReports -name "tests*.ips" -newer "$app/Info.plist" -print0 |
        xargs -0 -n1 python3 scripts/print-crash.py
fi
exit 1
