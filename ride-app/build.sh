#!/bin/bash
# Builds build/bike-ride.apk. Needs Java 17 and an Android SDK (ANDROID_SDK, or ../android-sdk).
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 17)}"
SDK="${ANDROID_SDK:-$PWD/../android-sdk}"; BT="$SDK/build-tools/34.0.0"; JAR="$SDK/platforms/android-28/android.jar"
J="$JAVA_HOME/bin"
mkdir -p build; rm -rf build/classes build/test build/dex; mkdir -p build/classes build/test build/dex

"$J/javac" -nowarn -source 8 -target 8 -Xlint:-options -d build/test src/ca/gomagen/ride/{Protocol,Power,Ride}.java test/RideTest.java
"$J/java" -cp build/test ca.gomagen.ride.RideTest test/captures/ble-log.txt test/captures/ble-knob.txt

"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -o build/base.apk build/res.zip
"$J/javac" -source 8 -target 8 -Xlint:-options -bootclasspath "$JAR:$BT/core-lambda-stubs.jar" -d build/classes src/ca/gomagen/ride/*.java
"$BT/d8" --min-api 26 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q -j ../base.apk classes.dex)
"$BT/zipalign" -f 4 build/base.apk build/aligned.apk
# Local signing key. Keep it: updates only install over the old app if signed with the same key.
[ -f signing.keystore ] || "$J/keytool" -genkeypair -keystore signing.keystore -storepass android -keypass android \
  -alias ride -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Bike Ride"
"$BT/apksigner" sign --ks signing.keystore --ks-pass pass:android --out build/bike-ride.apk build/aligned.apk
"$BT/apksigner" verify build/bike-ride.apk && ls -la build/bike-ride.apk
