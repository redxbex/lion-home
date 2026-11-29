#!/usr/bin/env bash
# Builds Lion Home and publishes it as a GitHub release; every Lion Home TV finds it with
# Settings > Check for updates (and checks on its own every 6 hours).
# Usage: ./release.sh "what changed"      (bump versionCode/versionName in AndroidManifest.xml first)
set -euo pipefail
cd "$(dirname "$0")"
CODE=$(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' AndroidManifest.xml)
VER=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
# release APKs are public: never ship a built-in key
if [ -f keys.properties ] && grep -q '^HL_KEY=.' keys.properties; then echo "keys.properties has HL_KEY: a release would publish it. Move it aside first."; exit 1; fi
[ -f lion.keystore ] || { echo "lion.keystore is missing: a release signed with a new key would be refused by every TV"; exit 1; }
if gh release view "v$VER" >/dev/null 2>&1; then echo "v$VER is already released: bump the version first"; exit 1; fi
bash build.sh
cp build/lion-home.apk "build/lion-home-$CODE.apk"
gh release create "v$VER" "build/lion-home-$CODE.apk" --title "Lion Home $VER" --notes "${1:-Lion Home $VER}"
echo "Released v$VER (code $CODE)"
