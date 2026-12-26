#!/usr/bin/env bash
# Temporaire : mesure l'ouverture de la page « À propos » dans un simulateur iPhone, avec l'application déjà compilée dans
# app-ios/. Trois façons, sur la même machine, l'une après l'autre, quatre fois chacune : l'image immobile, la vidéo ouverte par
# l'interface (avant), la vidéo ouverte à côté d'elle (film).
set -x
OUT=$PWD/shots/mesure-page; ID=com.solal.AlerteTCL; rm -rf "$OUT"; mkdir -p "$OUT"
UDID=$(xcrun simctl list devices available -j | python3 -c '
import json, re, sys
devices = json.load(sys.stdin)["devices"]
def version(runtime):
    return [int(n) for n in re.findall(r"\d+", runtime.split("iOS-")[-1])]
runtimes = sorted((r for r in devices if "iOS" in r and devices[r]), key=version)
found = [d for d in devices[runtimes[-1]] if d["name"].startswith("iPhone")]
preferred = [d for d in found if d["name"].endswith(" Pro Max")]
print((preferred or found)[-1]["udid"])
')
xcrun simctl list devices | grep "$UDID" | tee "$OUT/appareil.txt"; sysctl -n machdep.cpu.brand_string hw.ncpu >> "$OUT/appareil.txt"
SDK=$(xcrun --sdk iphonesimulator --show-sdk-path)
find "$SDK/System/Library/Frameworks" \( -name AVPlayer.h -o -name AVPlayerItem.h \) -exec grep -Hn "NONISOLATED\|UI_ACTOR\|^@interface\|initWith\|playerWith\|playerItemWith\|main queue\|main thread" {} \; | sed 's#.*/Headers/##' > "$OUT/entetes.txt"
APP=$(find app-ios -maxdepth 1 -name '*.app' | head -1)
xcrun simctl boot "$UDID"; xcrun simctl bootstatus "$UDID" -b > /dev/null
xcrun simctl status_bar "$UDID" override --time 9:41 --batteryState charged --batteryLevel 100 --wifiBars 3 --cellularBars 4
xcrun simctl install "$UDID" "$APP"; xcrun simctl privacy "$UDID" grant location $ID
appli() { pgrep -f 'AlerteTCL.app/AlerteTCL' | head -1; }
xcrun simctl launch "$UDID" $ID -intro.seenRevision 99; sleep 25
# Le premier relevé de piles met longtemps à démarrer : celui-ci ne sert qu'à lui faire lire les bibliothèques
sudo sample "$(appli)" 1 10 -mayDie -file /tmp/chauffe.txt > /dev/null 2>&1; sleep 25

# lance <nom> <réglages…> : un passage, dont les lignes vont dans mesure.txt
lance() { local nom=$1; shift
  xcrun simctl terminate "$UDID" $ID; sleep 2; : > /tmp/passage.txt
  xcrun simctl launch --console-pty "$UDID" $ID -intro.seenRevision 99 -mesure "$@" > /tmp/passage.txt 2>&1 &
}
attend() { for i in $(seq ${2:-180}); do grep -q "$1" /tmp/passage.txt && return; sleep 0.5; done; }
range() { { echo "== $1 $(date +%T)"; grep -E "MESURE|FILM" /tmp/passage.txt | sed 's/unrecognised property key//g'; } | tr -d '\r' >> "$OUT/mesure.txt"; }

for essai in 1 2 3 4; do for v in immobile avant film; do
  lance $v -tram $v -ouverture YES; attend "MESURE fin"; range "ouverture, tram $v ($essai)"
done; done

# Ce que fait l'interface quand l'onglet s'ouvre
for v in avant film; do
  lance pile -tram $v -ouverture YES; sleep 5
  sudo sample "$(appli)" 9 1 -mayDie -file /tmp/pile-$v.txt > /dev/null 2>&1
  attend "MESURE fin"; range "piles, tram $v"
  sudo chmod 644 /tmp/pile-$v.txt; gzip -c /tmp/pile-$v.txt > "$OUT/pile-$v.txt.gz"
done
cat "$OUT/mesure.txt"
