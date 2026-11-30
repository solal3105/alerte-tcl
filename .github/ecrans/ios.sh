#!/usr/bin/env bash
# Temporaire : compile l'application pour un simulateur iPhone et capture la carte Transport, le
# trafic, les horaires, « Autour de moi » et les Vélo'v, en clair et en sombre.
set -x
mkdir -p shots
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
xcrun simctl list devices | grep "$UDID"
xcrun simctl boot "$UDID"
xcodebuild -project AlerteTCL.xcodeproj -scheme AlerteTCL -configuration Debug \
  -destination "id=$UDID" -derivedDataPath build CODE_SIGNING_ALLOWED=NO build \
  | grep -E "error:|BUILD (SUCCEEDED|FAILED)"
APP=$(find build/Build/Products/Debug-iphonesimulator -maxdepth 1 -name '*.app' | head -1)
xcrun simctl bootstatus "$UDID" -b
xcrun simctl status_bar "$UDID" override --time 9:41 --batteryState charged --batteryLevel 100 --wifiBars 3 --cellularBars 4
xcrun simctl install "$UDID" "$APP"

BASE=(-intro.seenRevision 99 -hasShownLocationPrompt YES -hasShownNotificationPrompt YES)
shot() { xcrun simctl io "$UDID" screenshot "shots/ios-$1.png"; }
launch() {
  xcrun simctl terminate "$UDID" $BUNDLE 2>/dev/null || true
  xcrun simctl launch "$UDID" $BUNDLE "${BASE[@]}" "$@"
}
mode() { xcrun simctl ui "$UDID" appearance "$1"; sleep 5; }
both() { shot "$1-clair"; mode dark; shot "$1-sombre"; mode light; }
flow() {
  { printf 'appId: %s\n---\n' "$BUNDLE"; cat; } > /tmp/flow.yaml
  timeout 120 maestro test /tmp/flow.yaml || echo "::warning::Maestro a échoué"
  sleep 3
}

# 1. Carte Transport, vue d'ensemble : position refusée, la carte reste sur tout Lyon.
xcrun simctl privacy "$UDID" revoke location $BUNDLE || true
launch
sleep 50
both 01-carte-ensemble

# 2. Carte Transport à Croix-Rousse (position simulée), au zoom des arrêts.
xcrun simctl privacy "$UDID" grant location $BUNDLE || true
xcrun simctl location "$UDID" set 45.7745,4.8318 || true
launch
sleep 45
both 02-carte-croix-rousse

# 3. Feuille Trafic, vraies alertes, sans abonnement (lien du widget Trafic).
xcrun simctl openurl "$UDID" "alertetcl://trafic"
sleep 10
both 03-trafic-1
flow <<'Y'
- scroll
Y
shot 03-trafic-2
flow <<'Y'
- scroll
Y
shot 03-trafic-3
flow <<'Y'
- scroll
Y
shot 03-trafic-4
flow <<'Y'
- scrollUntilVisible:
    element:
      text: "Toutes les lignes"
    direction: DOWN
    timeout: 40000
- scroll
Y
shot 03-trafic-5

# 4. Fiche de la ligne C, depuis la grille des lignes.
flow <<'Y'
- tapOn:
    text: "C"
    index: 0
Y
sleep 4
both 04-ligne-C
flow <<'Y'
- scroll
Y
shot 04-ligne-C-2

# 5. Onglet Horaires et écran des alertes avec deux abonnements (démo).
launch -demo horaires
sleep 16
both 05-horaires
launch -demo alertes
sleep 16
both 06-trafic-abonne
flow <<'Y'
- scroll
Y
shot 06-trafic-abonne-2

# 6. « Autour de moi » et carte des Vélo'v, vraies données, place Bellecour.
xcrun simctl location "$UDID" set 45.7578,4.8320 || true
launch
sleep 25
flow <<'Y'
- tapOn: "Autour de moi"
Y
sleep 5
both 07-autour
flow <<'Y'
- tapOn: "Stations V.lo.v"
Y
sleep 30
both 08-velov-carte
flow <<'Y'
- tapOn: "Heure de la prévision"
Y
sleep 6
both 08-velov-carte-plus-12h

# 7. Fiche d'une station (Bellecour / St Exupéry), par le lien du widget.
launch
sleep 20
xcrun simctl openurl "$UDID" "alertetcl://velov/2002"
sleep 20
both 09-velov-fiche
flow <<'Y'
- scroll
Y
shot 09-velov-fiche-2
mode dark
shot 09-velov-fiche-2-sombre
mode light
ls -la shots
