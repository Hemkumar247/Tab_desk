#!/bin/sh
# Builds TabDesk.apk for Android 4.4+. Needs a JDK and ../build/sdk (Google build-tools 34 and platform 19).
set -e
cd "$(dirname "$0")"
BT=../build/sdk/build-tools_r34-windows/android-14; AJ=../build/sdk/android-19_r04/android-4.4.2/android.jar
O=../build/out; rm -rf "$O"; mkdir -p "$O/gen" "$O/cls"
cp -r res "$O/res"; APK=${1:-../TabDesk.apk}
[ -d my-icons ] && [ -z "$1" ] && cp my-icons/*.png "$O/res/drawable-xhdpi/" # your own icons with the same names, never part of the repo; giving a file name builds without them
"$BT/aapt.exe" package -f -m -J "$O/gen" -M AndroidManifest.xml -S "$O/res" -I "$AJ" -F "$O/raw.apk"
javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJ" -d "$O/cls" $(find src "$O/gen" -name '*.java')
java -cp ../build/sdk/r8.jar com.android.tools.r8.D8 --release --min-api 19 --lib "$AJ" --output "$O" $(find "$O/cls" -name '*.class')
(cd "$O" && ../sdk/build-tools_r34-windows/android-14/aapt.exe add raw.apk classes.dex >/dev/null)
"$BT/zipalign.exe" -f 4 "$O/raw.apk" "$O/aligned.apk"
K=../build/tabdesk.keystore
[ -f "$K" ] || keytool -genkeypair -keystore "$K" -storepass tabdesk -keypass tabdesk -alias tabdesk -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=TabDesk" 2>/dev/null
java -jar "$BT/lib/apksigner.jar" sign --ks "$K" --ks-pass pass:tabdesk --min-sdk-version 19 --out "$APK" "$O/aligned.apk"
java -jar "$BT/lib/apksigner.jar" verify --min-sdk-version 19 "$APK" && ls -l "$APK"
