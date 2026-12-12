#!/usr/bin/env bash
set -euo pipefail
bt="${BT:-$ANDROID_HOME/build-tools/35.0.0}"
jar="${PLATFORM:-$ANDROID_HOME/platforms/android-35/android.jar}"
src=app/src/main/java/ru/rsp/control
mkdir -p build/{classes,tests,dex}
javac -encoding UTF-8 -d build/tests "$src/Protocol.java" "$src/Week.java" "$src/Event.java" ProtocolTest.java
java -ea -cp build/tests ru.rsp.control.ProtocolTest
javac -encoding UTF-8 -cp build/tests -d build/tests "$src/CalendarJob.java" tests/CalendarTest.java
java -ea -cp build/tests ru.rsp.control.CalendarTest
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$jar:$bt/core-lambda-stubs.jar" -d build/classes "$src"/*.java
"$bt/d8" --min-api 33 --lib "$jar" --output build/dex build/classes/ru/rsp/control/*.class
"$bt/aapt2" link -I "$jar" --manifest app/src/main/AndroidManifest.xml -o build/base.apk
(cd build/dex && zip -q ../base.apk classes.dex)
"$bt/zipalign" -f 4 build/base.apk build/aligned.apk
if [[ ! -f build/test.jks ]]; then
 keytool -genkeypair -keystore build/test.jks -storepass android -keypass android -alias rsp -keyalg RSA -validity 10000 -dname CN=RSP
fi
"$bt/apksigner" sign --ks build/test.jks --ks-pass pass:android --out build/RSP-Control.apk build/aligned.apk
"$bt/apksigner" verify --verbose build/RSP-Control.apk
