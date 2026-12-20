#!/usr/bin/env bash
# Y70 eSIM+ 一键构建：javac -> d8 -> aapt2 -> zipalign -> apksigner
# 依赖（通过环境变量传入）：
#   JAVA_HOME    JDK 17+
#   ANDROID_HOME Android SDK（build-tools/34.0.0、platforms/android-35）
#   KS / KS_PASS / KEY_PASS / KEY_ALIAS   签名 keystore 与口令
set -e

APP_DIR="$(cd "$(dirname "$0")" && pwd)"
JAVA_HOME="${JAVA_HOME:?JAVA_HOME not set}"
ANDROID_HOME="${ANDROID_HOME:?ANDROID_HOME not set}"
KS="${KS:?KS not set}"
KS_PASS="${KS_PASS:?KS_PASS not set}"
KEY_PASS="${KEY_PASS:?KEY_PASS not set}"
KEY_ALIAS="${KEY_ALIAS:-release}"

BT="$ANDROID_HOME/build-tools/34.0.0"
AJ="$ANDROID_HOME/platforms/android-35/android.jar"
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) EXE=".exe" ;;
    *) EXE="" ;;
esac

VERSION_NAME="12.2"
VERSION_CODE="122"
OUT="Y70 eSIM+_v${VERSION_NAME}.apk"

export JAVA_HOME
JAVAC="$JAVA_HOME/bin/javac"
JAVA="$JAVA_HOME/bin/java"

cd "$APP_DIR"
rm -rf build
mkdir -p build/stubs build/classes build/dex

# Xposed / Android 桩类（仅编译期引用，不进 dex）
"$JAVAC" -encoding UTF-8 -source 8 -target 8 -nowarn -d build/stubs $(find src/de -name "*.java")
( cd build/stubs && "$JAVA_HOME/bin/jar" cf ../stubs.jar -C . de )

"$JAVAC" -encoding UTF-8 -source 8 -target 8 -nowarn \
    -bootclasspath "$AJ" -cp build/stubs -d build/classes src/com/euiccfix/*.java 2>&1 | grep -v "bootstrap class path" || true

"$JAVA" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 24 --release \
    --lib "$AJ" --lib build/stubs.jar --output build/dex build/classes/com/euiccfix/*.class

"$BT/aapt2$EXE" compile --dir res -o build/res.zip
"$BT/aapt2$EXE" link -o build/base.apk --manifest AndroidManifest.xml -I "$AJ" \
    --min-sdk-version 24 --target-sdk-version 33 --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
    build/res.zip

python assemble.py
"$BT/zipalign$EXE" -p -f 4 build/unsigned.apk build/aligned.apk
"$JAVA" -jar "$BT/lib/apksigner.jar" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS" \
    --ks-key-alias "$KEY_ALIAS" --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
    --out "$OUT" build/aligned.apk
"$JAVA" -jar "$BT/lib/apksigner.jar" verify --verbose "$OUT" | head -4
"$BT/aapt2$EXE" dump badging "$OUT" | head -6
