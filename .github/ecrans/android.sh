#!/usr/bin/env bash
# Temporaire : lancé sur l'émulateur par android-emulator-runner. Passe l'intro et l'accueil, puis
# capture la carte Transport, le trafic, les horaires, « Autour de moi » et les Vélo'v, en clair et en sombre.
set -x
APP=com.alertetcl.android
mkdir -p shots
shot() { adb exec-out screencap -p > "shots/android-$1.png"; }
night() { adb shell cmd uimode night "$1"; sleep 6; }
both() { shot "$1-clair"; night yes; shot "$1-sombre"; night no; }
launch() { adb shell am force-stop $APP; if [ -n "$1" ]; then adb shell am start -n $APP/.MainActivity --es demo "$1"; else adb shell am start -n $APP/.MainActivity; fi; }
swipe_up() { adb shell input swipe 540 1900 540 700 500; sleep 3; }
dump() {
  rm -f /tmp/ui.xml
  timeout 30 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  timeout 10 adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
  grep -q '<hierarchy' /tmp/ui.xml || : > /tmp/ui.xml
}
has() { grep -q "text=\"$1" /tmp/ui.xml; }
tap_node() {
  local xy
  xy=$(python3 - "$1" "$2" "${3:-0.5}" <<'PY'
import re, sys
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
m = re.search(r'%s="%s[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % (sys.argv[1], re.escape(sys.argv[2])), xml)
if m:
    x1, y1, x2, y2 = map(int, m.groups())
    print(int(x1 + (x2 - x1) * float(sys.argv[3])), (y1 + y2) // 2)
PY
)
  [ -n "$xy" ] && adb shell input tap $xy
}
tap_text() { tap_node text "$1"; }

adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher || true
sleep 20
APK=$(find androidApp/build/outputs/apk/debug -name '*.apk' | head -1)
adb install -r -g "$APK"
adb emu geo fix 4.8318 45.7745 || true
launch
sleep 15
shot 00-lancement
for i in $(seq 1 8); do
  dump
  if has "Wait"; then tap_text "Wait"
  elif has "Passer l"; then tap_text "Passer l"; break
  elif [ ! -s /tmp/ui.xml ]; then adb shell input tap 900 204; break
  fi
  sleep 3
done
sleep 5
for i in 1 2 3; do
  dump
  if has "Wait"; then tap_text "Wait"; fi
  if has "Plus tard"; then tap_text "Plus tard"; else adb shell input keyevent KEYCODE_BACK; fi
  sleep 4
done

# 1. Carte Transport à Croix-Rousse (position de l'émulateur).
launch
sleep 40
dump; if has "Wait"; then tap_text "Wait"; sleep 3; fi
both 01-carte-croix-rousse

# 2. Trafic avec deux abonnements (démo), puis la suite de la feuille.
launch alertes
sleep 25
both 03-trafic-1
swipe_up; shot 03-trafic-2
swipe_up; shot 03-trafic-3
swipe_up; shot 03-trafic-4

# 3. Horaires.
launch horaires
sleep 25
both 05-horaires

# 4. « Autour de moi », carte des Vélo'v et fiche d'une station (démo).
launch ville
sleep 20
both 07-autour
launch velov
sleep 30
both 08-velov-carte
launch velov-station
sleep 30
both 09-velov-fiche
swipe_up; shot 09-velov-fiche-2
ls -la shots
