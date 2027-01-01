#!/usr/bin/env bash
# usage: run.sh [-n] [Test#method ...]    -n: do not compile again
set -e -o pipefail
unset JAVA_TOOL_OPTIONS
HERE=$(cd "$(dirname "$0")" && pwd); TREE=$(cd "$HERE/../.." && pwd)
R=${ROB:-/home/claude/rob}; W=${W:-$R/work-optimized}
# Files are removed and written under W: never inside the repository.
mkdir -p "$W"; W=$(cd "$W" && pwd)
case "$W/" in "$TREE"/*) echo "W must lie outside the repository" >&2; exit 2;; esac
A=$R/sdk/android-all-10-robolectric-5803371.jar; LIB=$(ls $R/lib/*.jar | tr '\n' ':')
mkdir -p "$W/out" "$W/gen" "$W/cfg/com/android/tools"
if [ "$1" = -n ]; then shift; else
rm -rf "${W:?}/app" "${W:?}/test"; mkdir -p "$W/app" "$W/test"
python3 - "$TREE/app/src/main/AndroidManifest.xml" "$W/AndroidManifest.xml" <<'P'
import sys,re
t=open(sys.argv[1]).read()
t=t.replace('<manifest ','<manifest package="com.tj.optimized" android:versionCode="1" android:versionName="1.0" ',1)
t=re.sub(r'\s+tools:[a-zA-Z]+="[^"]*"','',t)
t=t.replace('<application','<uses-sdk android:minSdkVersion="29" android:targetSdkVersion="29" /><application',1)
open(sys.argv[2],'w').write(t)
P
aapt package -f -M "$W/AndroidManifest.xml" -S "$TREE/app/src/main/res" -I "$A" -J "$W/gen" -F "$W/res.apk" --auto-add-overlay
printf 'android_merged_manifest=%s\nandroid_resource_apk=%s\nandroid_custom_package=com.tj.optimized\n' "$W/AndroidManifest.xml" "$W/res.apk" > "$W/cfg/com/android/tools/test_config.properties"
javac -nowarn -Xlint:all,-options,-serial,-this-escape -proc:none -encoding UTF-8 -d "$W/app" -cp "$A" $(find "$TREE/app/src/main/java" "$W/gen" -name '*.java') 2>&1 | sed '/^Note\|Picked/d'
javac -nowarn -proc:none -encoding UTF-8 -d "$W/test" -cp "$W/app:$LIB:$A" $(find "$TREE/app/src/test/java" "$HERE" -name '*.java') 2>&1 | sed '/^Note\|Picked/d'
fi
[ $# -gt 0 ] || set -- Pictures $(cd "$TREE/app/src/test/java/com/tj/optimized" && ls *Test.java | sed 's/\.java$//')
java -Xmx2g -Drobolectric.offline=true -Drobolectric.dependency.dir=$R/sdk -Drobolectric.graphicsMode=NATIVE -Dpreview.out="$W/out" \
  -cp "$W/cfg:$W/test:$W/app:$LIB:$A" com.tj.optimized.RunTests "$@" 2>&1 | tail -${TAIL:-40}
