#!/bin/sh
set -eu
cd "$(dirname "$0")"
ANDROID_JAR=${ANDROID_JAR:-/opt/android-sdk/android-37.2/android.jar}
AAPT_JAR=${AAPT_JAR:-/opt/android-sdk/android-11/android.jar}   # aapt v1 can't parse newer resource tables
D8_JAR=${D8_JAR:-/opt/android-sdk/r8.jar}
KEYSTORE=${KEYSTORE:-$HOME/.android/flipclock.jks}
OUT=build; rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex"
mkdir -p "$(dirname "$KEYSTORE")"
[ -f "$KEYSTORE" ] || keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android -alias key -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Flip Clock" >/dev/null 2>&1
javac -Xlint:-options --release 17 -cp "$ANDROID_JAR" -d "$OUT/classes" $(find app/src -name '*.java')
java -cp "$D8_JAR" com.android.tools.r8.D8 --release --min-api 34 --lib "$ANDROID_JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
aapt package -f -M app/AndroidManifest.xml -S app/res -A app/assets -I "$AAPT_JAR" -F "$OUT/app.apk"
(cd "$OUT/dex" && zip -q ../app.apk classes.dex)
zipalign -f -p 4 "$OUT/app.apk" "$OUT/app.aligned.apk"
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --ks-key-alias key --v4-signing-enabled false --out "$OUT/FlipClock.apk" "$OUT/app.aligned.apk"
echo "Built $OUT/FlipClock.apk"
