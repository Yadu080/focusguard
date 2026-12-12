#!/usr/bin/env bash
# Builds the free release APK, signs it with your key and publishes it as a GitHub release.
# keytool and apksigner ask for the password themselves; nothing stores it.
set -euo pipefail
cd "$(dirname "$0")/.."

keystore="${FOCUSGUARD_KEYSTORE:-$HOME/.focusguard/focusguard-release.jks}"
version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
apk_dir=app/build/outputs/apk/release
apk="$apk_dir/FocusGuard.apk"
apksigner="${ANDROID_HOME:?set ANDROID_HOME to your Android SDK}/build-tools/37.0.0/apksigner"
keytool="${JAVA_HOME:+$JAVA_HOME/bin/}keytool"

echo "Building FocusGuard $version..."
./gradlew -q :app:assembleRelease

if [ -f keystore.properties ]; then
    # Gradle has already signed it with the key named there.
    cp "$apk_dir/app-release.apk" "$apk"
else
    if [ ! -f "$keystore" ]; then
        echo
        echo "First release: choose a password for your new signing key (6 characters or more)."
        echo "You will type it twice. Keep it safe: every update must be signed with this same key."
        mkdir -p "$(dirname "$keystore")"
        "$keytool" -genkeypair -keystore "$keystore" -alias focusguard \
            -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=FocusGuard"
    fi
    echo
    echo "Type the key password once more to sign the app."
    "$apksigner" sign --ks "$keystore" --ks-key-alias focusguard --out "$apk" \
        "$apk_dir/app-release-unsigned.apk"
fi
"$apksigner" verify "$apk"
rm -f "$apk.idsig"

sum=$(shasum -a 256 "$apk" | cut -d' ' -f1)
notes="$(cat scripts/release-notes.md)

SHA-256 of FocusGuard.apk: \`$sum\`"

if gh release view "v$version" >/dev/null 2>&1; then
    gh release upload "v$version" "$apk" --clobber
    gh release edit "v$version" --notes "$notes"
else
    gh release create "v$version" "$apk" --title "FocusGuard $version" --notes "$notes"
fi

echo
echo "Published: $(gh repo view --json url --jq .url)/releases/latest/download/FocusGuard.apk"
[ -f keystore.properties ] || echo "Now back up $keystore somewhere other than this computer."
