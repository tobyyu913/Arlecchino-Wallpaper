#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
TOOLS="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/34.0.0}"
PLATFORM="${ANDROID_PLATFORM_JAR:-$SDK/platforms/android-35/android.jar}"
BUILD="$ROOT/work/android-duo-build"
KEYDIR="$ROOT/work/android-signing"
JDK="${JAVA_HOME:-$(/usr/libexec/java_home -v 17)}"
export JAVA_HOME="$JDK"
export PATH="$JDK/bin:$PATH"
mkdir -p "$BUILD/generated" "$BUILD/classes" "$BUILD/dex" "$BUILD/source/com/tobyyu/duostatus" "$BUILD/res/drawable-nodpi" "$ROOT/outputs" "$KEYDIR"
mkdir -p "$BUILD/res/font"
cp "$ROOT/android/res/font/duo_rounded.ttf" "$BUILD/res/font/"
find "$BUILD/classes" -name '*.class' -type f -delete
cp -R "$ROOT/android-duo/res/." "$BUILD/res/"
for asset in duo_full_apple duo_cell_arc_apple duo_wifi_apple duo_charging_apple duo_bolt_apple airplane_apple; do
  cp "$ROOT/android/res/drawable-nodpi/$asset.png" "$BUILD/res/drawable-nodpi/"
done
python3 - "$ROOT" "$BUILD" <<'PY'
import pathlib,sys
root,build=map(pathlib.Path,sys.argv[1:])
source=root/'android/src/com/tobyyu/arlecchinowallpaper'
target=build/'source/com/tobyyu/duostatus'
for name in ['DuoStatusView.java','MobileDisplay.java','NetworkLabel.java','BatterySaverState.java']:
    text=(source/name).read_text().replace('package com.tobyyu.arlecchinowallpaper;', 'package com.tobyyu.duostatus;')
    if name == 'DuoStatusView.java':
        text=text.replace('private final Activity activity;', 'private final Context activity;')
        text=text.replace('DuoStatusView(Activity activity,', 'DuoStatusView(Context activity,')
    if name == 'MobileDisplay.java':
        text=text.replace('import android.app.Activity;', 'import android.content.Context;')
        text=text.replace('Activity activity', 'Context activity')
    (target/name).write_text(text)
PY
"$TOOLS/aapt2" compile --dir "$BUILD/res" -o "$BUILD/resources.zip"
"$TOOLS/aapt2" link -o "$BUILD/base.apk" -I "$PLATFORM" --manifest "$ROOT/android-duo/AndroidManifest.xml" -R "$BUILD/resources.zip" --java "$BUILD/generated" --auto-add-overlay
python3 - "$ROOT" "$BUILD" "$JDK" "$PLATFORM" "$TOOLS" <<'PY'
import pathlib,subprocess,sys
root,build,jdk,platform,tools=map(pathlib.Path,sys.argv[1:])
sources=list((root/'android-duo/src').rglob('*.java'))+list((build/'source').rglob('*.java'))+list((build/'generated').rglob('*.java'))
subprocess.run([str(jdk/'bin/javac'),'--release','8','-classpath',str(platform),'-d',str(build/'classes')]+list(map(str,sources)),check=True)
subprocess.run([str(tools/'d8'),'--lib',str(platform),'--min-api','28','--output',str(build/'dex')]+list(map(str,(build/'classes').rglob('*.class'))),check=True)
PY
cp "$BUILD/base.apk" "$BUILD/with-dex.apk"
zip -q -j "$BUILD/with-dex.apk" "$BUILD/dex/classes.dex"
"$TOOLS/zipalign" -f -p 4 "$BUILD/with-dex.apk" "$BUILD/aligned.apk"
if [ ! -f "$KEYDIR/release.jks" ]; then
  umask 077
  openssl rand -hex 32 > "$KEYDIR/password.txt"
  "$JDK/bin/keytool" -genkeypair -keystore "$KEYDIR/release.jks" \
      -storepass:file "$KEYDIR/password.txt" -keypass:file "$KEYDIR/password.txt" \
      -alias arlecchino -keyalg RSA -keysize 3072 -validity 10000 \
      -dname 'CN=Arlecchino Wallpaper' -storetype JKS
fi
APK="$ROOT/outputs/Duo-Status-Android-1.10.apk"
"$TOOLS/apksigner" sign --ks "$KEYDIR/release.jks" --ks-key-alias arlecchino --ks-pass "file:$KEYDIR/password.txt" --out "$APK" "$BUILD/aligned.apk"
"$TOOLS/apksigner" verify --verbose "$APK"
"$TOOLS/zipalign" -c -p 4 "$APK"
echo "Built $APK"
