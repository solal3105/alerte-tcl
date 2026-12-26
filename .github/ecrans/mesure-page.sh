#!/usr/bin/env bash
# Temporaire : mesure l'ouverture de la page « À propos » dans un simulateur iPhone, avec l'application déjà compilée dans
# app-ios/. Deux façons, sur la même machine, l'une après l'autre, quatre fois chacune : l'image immobile, et la vidéo.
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
APP=$(find app-ios -maxdepth 1 -name '*.app' | head -1)
xcrun simctl boot "$UDID"; xcrun simctl bootstatus "$UDID" -b > /dev/null
xcrun simctl status_bar "$UDID" override --time 9:41 --batteryState charged --batteryLevel 100 --wifiBars 3 --cellularBars 4
xcrun simctl install "$UDID" "$APP"; xcrun simctl privacy "$UDID" grant location $ID
xcrun simctl launch "$UDID" $ID -intro.seenRevision 99; sleep 50

# lance <nom> <réglages…> : un passage, dont les lignes vont dans mesure.txt
lance() { local nom=$1; shift
  xcrun simctl terminate "$UDID" $ID; sleep 2; : > /tmp/passage.txt
  xcrun simctl launch --console-pty "$UDID" $ID -intro.seenRevision 99 -mesure "$@" > /tmp/passage.txt 2>&1 &
}
attend() { for i in $(seq ${2:-180}); do grep -q "$1" /tmp/passage.txt && return; sleep 0.5; done; }
range() { { echo "== $1 $(date +%T)"; grep -E "MESURE|FILM" /tmp/passage.txt | sed 's/unrecognised property key//g'; } | tr -d '\r' >> "$OUT/mesure.txt"; }

for essai in 1 2 3 4; do for v in immobile film; do
  lance $v -tram $v -ouverture YES; attend "MESURE fin"; range "ouverture, tram $v ($essai)"
done; done

# Ce que l'écran montre pendant que l'onglet s'ouvre et que le tram salue, puis quand on revient en haut
lance images -tram film -ouverture YES; attend "MESURE debut"
for i in $(seq -w 1 40); do
  xcrun simctl io "$UDID" screenshot --type=jpeg "$OUT/image-$i.jpg" > /dev/null 2>&1
  echo "image $i $(tail -1 /tmp/passage.txt | cut -c1-60)" >> "$OUT/images.txt"
  grep -q "MESURE fin" /tmp/passage.txt && break
done
attend "MESURE fin"; range "images, tram film"
sips -Z 900 "$OUT"/image-*.jpg > /dev/null
cat "$OUT/mesure.txt"
