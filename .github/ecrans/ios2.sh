#!/usr/bin/env bash
# Temporaire, deuxième série : la carte Transport cadrée sur les coupures (avec et sans les pastilles
# actuelles) et la carte Vélo'v cadrée pour l'itinéraire, en clair et en sombre.
set -x
mkdir -p shots
git apply .github/ecrans/proto.patch
BUNDLE=com.solal.AlerteTCL
UDID=$(xcrun simctl list devices available -j | python3 -c '
import json, re, sys
devices = json.load(sys.stdin)["devices"]
def version(runtime):
    return [int(n) for n in re.findall(r"\d+", runtime.split("iOS-")[-1])]
runtimes = sorted((r for r in devices if "iOS" in r and devices[r]), key=version)
phones = [d for d in devices[runtimes[-1]] if d["name"].startswith("iPhone")]
preferred = [d for d in phones if d["name"].endswith(" Pro Max")] or [d for d in phones if d["name"].endswith(" Pro")]
print((preferred or phones)[-1]["udid"])
')
xcrun simctl boot "$UDID"
xcodebuild -project AlerteTCL.xcodeproj -scheme AlerteTCL -configuration Debug \
  -destination "id=$UDID" -derivedDataPath build CODE_SIGNING_ALLOWED=NO build \
  | grep -E "error:|BUILD (SUCCEEDED|FAILED)"
APP=$(find build/Build/Products/Debug-iphonesimulator -maxdepth 1 -name '*.app' | head -1)
xcrun simctl bootstatus "$UDID" -b
xcrun simctl status_bar "$UDID" override --time 9:41 --batteryState charged --batteryLevel 100 --wifiBars 3 --cellularBars 4
xcrun simctl install "$UDID" "$APP"
xcrun simctl privacy "$UDID" grant location $BUNDLE || true
xcrun simctl location "$UDID" set 45.7745,4.8318 || true

BASE=(-intro.seenRevision 99 -hasShownLocationPrompt YES -hasShownNotificationPrompt YES)
shot() { xcrun simctl io "$UDID" screenshot "shots/ios-$1.png"; }
launch() {
  xcrun simctl terminate "$UDID" $BUNDLE 2>/dev/null || true
  xcrun simctl launch "$UDID" $BUNDLE "${BASE[@]}" "$@"
}
mode() { xcrun simctl ui "$UDID" appearance "$1"; sleep 6; }
both() { shot "$1-clair"; mode dark; shot "$1-sombre"; mode light; }
flow() {
  { printf 'appId: %s\n---\n' "$BUNDLE"; cat; } > /tmp/flow.yaml
  maestro test /tmp/flow.yaml || echo "::warning::Maestro a échoué"
  sleep 3
}
# scene <nom> <lat> <lon> <span> [pastilles: YES|NO]
scene() {
  launch -capture.lat "$2" -capture.lon "$3" -capture.span "$4" -capture.noPastille "${5:-NO}" -capture.bare "${5:-NO}"
  sleep 45
  both "$1"
}

# Cinquième passage : seule la carte Vélo'v du trajet manque (la boîte « serveurs au repos » est masquée).
if [ -n "${CARTES:-}" ]; then
# Métro C à Croix-Rousse et Caluire, au zoom des arrêts : tel quel, puis sans pastille.
scene m1-croix-rousse 45.7790 4.8335 0.026 NO
scene m1-croix-rousse-nu 45.7790 4.8335 0.026 YES
# Presqu'île, au zoom des arrêts : les bus touchés par la manifestation de mardi.
scene m2-presquile 45.7615 4.8345 0.016 NO
scene m2-presquile-nu 45.7615 4.8345 0.016 YES
# Tout Lyon, sans pastille.
scene m3-lyon-nu 45.7600 4.8450 0.12 YES
fi

# Cartes Vélo'v sans les commandes : entre Croix-Rousse et Part-Dieu (itinéraire), puis place Bellecour.
velov() {
  launch -capture.lat "$2" -capture.lon "$3" -capture.span "$4" -capture.bare YES
  sleep 25
  flow <<'Y'
- extendedWaitUntil:
    visible: "Autour de moi"
    timeout: 60000
- tapOn: "Autour de moi"
- extendedWaitUntil:
    visible: "Stations V.lo.v"
    timeout: 30000
- tapOn: "Stations V.lo.v"
- extendedWaitUntil:
    visible: "Stations V.lo.v"
    timeout: 30000
Y
  sleep 30
  both "$1"
}
velov v1-velov-trajet 45.7680 4.8460 0.045
# Bellecour : déjà capturée au quatrième passage.

# Avant (feuille Trafic, carte et fiche Vélo'v) : déjà capturé au troisième passage.
if [ -n "${AVANT:-}" ]; then
# Avant : l'appli telle qu'elle est (feuille Trafic, fiche de ligne, carte et fiche Vélo'v), vraies données.
ouvrir() {
  xcrun simctl openurl "$UDID" "$1"
  sleep 3
  # La boîte « Open in Lyon Pocket? » du système : bouton « Open » toujours au même endroit.
  flow <<'Y'
- tapOn:
    point: "66%, 54%"
Y
  sleep 8
}
launch
sleep 30
ouvrir "alertetcl://trafic"
both a1-trafic
flow <<'Y'
- scroll
Y
shot a1-trafic-2-clair
flow <<'Y'
- scrollUntilVisible:
    element:
      text: "Toutes les lignes"
    direction: DOWN
    timeout: 40000
Y
shot a1-trafic-3-clair
flow <<'Y'
- tapOn:
    text: "C"
    index: 0
Y
sleep 4
both a2-ligne-C
launch -capture.lat 45.7590 -capture.lon 4.8330 -capture.span 0.012
sleep 25
flow <<'Y'
- tapOn: "Autour de moi"
Y
sleep 4
flow <<'Y'
- tapOn: "Stations V.lo.v"
Y
sleep 30
both a3-velov-carte
flow <<'Y'
- swipe:
    start: "18%, 90%"
    end: "62%, 90%"
Y
sleep 4
both a3-velov-carte-plus-tard
ouvrir "alertetcl://velov/2002"
sleep 6
both a4-velov-fiche
flow <<'Y'
- scroll
Y
both a4-velov-fiche-2
fi
ls -la shots
