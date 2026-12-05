#!/data/user/0/com.agy/files/usr/bin/bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
BUILD_DIR="$PROJECT_DIR/build"
GEN_DIR="$BUILD_DIR/gen"
OBJ_DIR="$BUILD_DIR/obj"
RES_ZIP="$BUILD_DIR/res.zip"
APK_UNALIGNED="$BUILD_DIR/app-unaligned.apk"
APK_ALIGNED="$BUILD_DIR/app-aligned.apk"
APK_ZIPALIGNED="$BUILD_DIR/app-zipaligned.apk"
APK_FINAL="$PROJECT_DIR/euro-war-rts.apk"
KEYSTORE="$BUILD_DIR/debug.keystore"

JAVA_HOME="${JAVA_HOME:-$PREFIX/lib/jvm/java-17-openjdk}"
if [ ! -x "$JAVA_HOME/bin/javac" ]; then
    JAVA_HOME="$PREFIX/lib/jvm/java-21-openjdk"
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PREFIX/bin:$PATH"

ANDROID_JAR=""
for cand in "$PREFIX/share/aapt/android.jar" "$PREFIX/share/java/android.jar" "$PREFIX/share/android.jar"; do
    if [ -f "$cand" ]; then
        ANDROID_JAR="$cand"
        break
    fi
done

if [ -z "$ANDROID_JAR" ]; then
    echo "ERROR: android.jar not found!"
    exit 1
fi

echo "Using JAVA_HOME=$JAVA_HOME"
echo "Using ANDROID_JAR=$ANDROID_JAR"

rm -rf "$BUILD_DIR"
mkdir -p "$GEN_DIR" "$OBJ_DIR" "$BUILD_DIR/dex" "$BUILD_DIR/tmp"

# 1. Compile resources with aapt2
aapt2 compile --dir "$PROJECT_DIR/res" -o "$RES_ZIP"

# 2. Link resources and generate R.java + base APK
aapt2 link \
    -o "$APK_UNALIGNED" \
    -I "$ANDROID_JAR" \
    --manifest "$PROJECT_DIR/AndroidManifest.xml" \
    --java "$GEN_DIR" \
    --auto-add-overlay \
    "$RES_ZIP"

# 3. Compile Java sources
JAVA_FILES=$(find "$PROJECT_DIR/src" "$GEN_DIR" -name "*.java")
javac --release 11 -encoding UTF-8 -classpath "$ANDROID_JAR" -d "$OBJ_DIR" $JAVA_FILES

# 4. Dex with d8
CLASS_FILES=$(find "$OBJ_DIR" -name "*.class")
d8 --min-api 24 --lib "$ANDROID_JAR" --output "$BUILD_DIR/dex" $CLASS_FILES

# 5. Add classes.dex to APK
cp "$APK_UNALIGNED" "$APK_ALIGNED"
(cd "$BUILD_DIR/dex" && "$JAVA_HOME/bin/jar" uf "$APK_ALIGNED" classes.dex)

# 6. Zipalign
zipalign -f -p 4 "$APK_ALIGNED" "$APK_ZIPALIGNED"

# 7. Sign with debug keystore
keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass android \
    -alias androiddebugkey \
    -keypass android \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=EuroWarRTS,O=Android,C=US" >/dev/null 2>&1

java -Djava.io.tmpdir="$BUILD_DIR/tmp" -jar "$PREFIX/share/java/apksigner.jar" sign \
    --ks "$KEYSTORE" \
    --ks-pass pass:android \
    --key-pass pass:android \
    --out "$APK_FINAL" \
    "$APK_ZIPALIGNED"

java -Djava.io.tmpdir="$BUILD_DIR/tmp" -jar "$PREFIX/share/java/apksigner.jar" verify --verbose "$APK_FINAL"
echo "SUCCESS: Built $APK_FINAL"
ls -lh "$APK_FINAL"


