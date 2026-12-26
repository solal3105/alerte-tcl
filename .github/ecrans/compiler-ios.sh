#!/usr/bin/env bash
# Temporaire : compile l'application pour le simulateur iPhone et la pose dans app-ios/. CONF=Release : comme sur le Store.
set -x
OUT=$PWD/shots/compilation-ios; mkdir -p "$OUT"
UDID=$(xcrun simctl list devices available -j | python3 -c '
import json, sys
devices = json.load(sys.stdin)["devices"]
print([d for r in sorted(devices) if "iOS" in r for d in devices[r] if d["name"].startswith("iPhone")][-1]["udid"])
')
xcodebuild -project AlerteTCL.xcodeproj -scheme AlerteTCL -configuration ${CONF:-Debug} \
  -destination "id=$UDID" -derivedDataPath build CODE_SIGNING_ALLOWED=NO build > build.log 2>&1
grep -E "error:|BUILD (SUCCEEDED|FAILED)" build.log | sort -u | head -60 | tee "$OUT/compilation.txt"
grep -q SUCCEEDED "$OUT/compilation.txt" || exit 1
mkdir -p app-ios && cp -R "$(find build/Build/Products/${CONF:-Debug}-iphonesimulator -maxdepth 1 -name '*.app' | head -1)" app-ios/
du -sh app-ios/*
