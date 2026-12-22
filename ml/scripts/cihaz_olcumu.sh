#!/usr/bin/env bash
# Bağlı cihazda süre ölçümü (salt okunur): ml/sonuclar/cihaz_olcumu.txt
# connectedAndroidTest KULLANILMAZ: test sonunda uygulamayı ve indeksi siler. Burada yalnızca `install -r` yapılır.
# Önce: cd android && ./gradlew assembleDebug assembleDebugAndroidTest ; python ml/scripts/klasik_yontem_maliyeti.py
set -euo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/../.."
ADB="${ADB:-$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe}"
P=tr.ktu.fotobul; O=android/app/build/outputs/apk; CIKTI="${CIKTI:-ml/sonuclar/cihaz_olcumu.txt}"
[ "$("$ADB" get-state 2>/dev/null | tr -d '\r')" = device ] || { echo "Bağlı cihaz yok"; exit 1; }
temizle() { "$ADB" shell rm -f /data/local/tmp/clip_metin.onnx; "$ADB" shell run-as $P rm -f cache/clip_metin.onnx; }
"$ADB" install -r $O/debug/app-debug.apk
"$ADB" install -r $O/androidTest/debug/app-debug-androidTest.apk
trap temizle EXIT
"$ADB" push ml/models/clip_metin.onnx /data/local/tmp/clip_metin.onnx
"$ADB" shell "run-as $P mkdir -p cache; cat /data/local/tmp/clip_metin.onnx | run-as $P sh -c 'cat > cache/clip_metin.onnx'"
BAS=$("$ADB" shell date +%s | tr -d '\r')
SONUC=$("$ADB" shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner)
echo "$SONUC"
{
  echo "Cihaz üstü süre ölçümü: $(date +%F)"
  "$ADB" logcat -d -v raw -T "$BAS.000" -s FotoBulOlcum:I | tr -d '\r' | grep -v '^-----'
  echo "Dosya boyutları (bayt):"
  "$ADB" shell run-as $P ls -l databases | tr -d '\r'
  echo "APK (debug, 2 mimari): $(stat -c %s $O/debug/app-debug.apk)"
} > "$CIKTI"
cat "$CIKTI"
grep -q '^OK (' <<< "$SONUC"
