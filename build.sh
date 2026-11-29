#!/usr/bin/env bash
# Builds Lion Home without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Output: build/lion-home.apk
set -euo pipefail
cd "$(dirname "$0")"
# Git Bash must turn /c/... paths into C:\... for the Windows tools (aapt2 reads android.jar):
# with MSYS_NO_PATHCONV=1 (handy for adb) aapt2 fails with "failed to open APK: I/O error"
unset MSYS_NO_PATHCONV MSYS2_ARG_CONV_EXCL

export JAVA_HOME="${JAVA_HOME:-/c/Users/RED/jdk17}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_SDK:-/c/Users/RED/android-sdk}"
BT="$SDK/build-tools/34.0.0"
JAR="$SDK/platforms/android-34/android.jar"

rm -rf build && mkdir -p build/res build/gen build/classes build/dex

"$BT/aapt2.exe" compile --dir res -o build/res/
"$BT/aapt2.exe" link -o build/unsigned.apk -I "$JAR" --manifest AndroidManifest.xml \
  -A assets --java build/gen --min-sdk-version 26 --target-sdk-version 34 build/res/*.flat

# keys that stay out of the repo: keys.properties (git-ignored), e.g. HL_KEY=... ; missing = empty (the phone page can set one)
HL=""
[ -f keys.properties ] && HL="$(sed -n 's/^HL_KEY=//p' keys.properties | tr -d '\r\n')"
mkdir -p build/gen/com/lion/home
printf 'package com.lion.home;\nfinal class Keys { static final String HL = "%s"; }\n' "$HL" > build/gen/com/lion/home/Keys.java

rc=0
javac -nowarn -source 11 -target 11 -encoding UTF-8 -classpath "$JAR" -d build/classes \
  $(find src build/gen -name '*.java') > build/javac.log 2>&1 || rc=$?
grep -v "bootstrap classpath" build/javac.log || true
[ "$rc" -eq 0 ] || { echo "javac failed"; exit 1; }   # a compile error must never ship a partial app

"$BT/d8.bat" --min-api 26 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q -j ../unsigned.apk classes.dex) 2>/dev/null || \
  python -c "import zipfile;z=zipfile.ZipFile('build/unsigned.apk','a');z.write('build/dex/classes.dex','classes.dex');z.close()"

"$BT/zipalign.exe" -f 4 build/unsigned.apk build/aligned.apk

# the signing key never goes in the repo: TVs only install updates signed with the same key
if [ ! -f lion.keystore ]; then
  keytool -genkeypair -keystore lion.keystore -storepass lionhome -keypass lionhome -alias lion \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Lion Home" >/dev/null 2>&1
fi
"$BT/apksigner.bat" sign --ks lion.keystore --ks-pass pass:lionhome --key-pass pass:lionhome \
  --out build/lion-home.apk build/aligned.apk
"$BT/apksigner.bat" verify build/lion-home.apk && echo "BUILD OK: build/lion-home.apk"
