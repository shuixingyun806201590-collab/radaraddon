#!/bin/bash
# GV-RG: one run. Usage: RG=/home/user/rg bash run.sh <world dir or .zip> <scenario.txt> [timeout s, default 600]
# A fresh copy of the world each run (session.lock removed), the scenario into game/gvreal/, xvfb + llvmpipe software rendering.
# Results: $RG/runs/<time>-<scenario>/ (gvreal.log, latest.log, telemetry/, screenshots/, judge.txt).
set -e
HERE=$(cd "$(dirname "$0")" && pwd); RG=${RG:-/home/user/rg}
WORLD=$(realpath "$1"); SCEN=$(realpath "$2"); TO=${3:-600}
[ -n "$WORLD" ] && [ -f "$SCEN" ] || { echo "usage: run.sh <world dir|zip> <scenario.txt> [timeout]"; exit 2; }
G=$RG/client/game; SAVE=$G/saves/gvreal
rm -rf "$SAVE" && mkdir -p "$G/saves" "$G/gvreal"
if [[ "$WORLD" == *.zip ]]; then
  tmp=$(mktemp -d); unzip -q "$WORLD" -d "$tmp"; lvl=$(dirname "$(find "$tmp" -name level.dat | head -1)"); mv "$lvl" "$SAVE"; rm -rf "$tmp"
else
  cp -r "$WORLD" "$SAVE"
fi
rm -f "$SAVE/session.lock"
cp "$SCEN" "$G/gvreal/scenario.txt"
rm -rf "$G/screenshots" "$G/gvreal.log" "$G/logs/latest.log"
# the options a person would set once: no music, no tutorial, gui scale
[ -f "$G/options.txt" ] || printf 'soundCategory_master:0.0\ntutorialStep:none\nonboardAccessibility:false\nrenderDistance:10\npauseOnLostFocus:false\n' > "$G/options.txt"
cd "$RG/client"
CMD=$(python3 launch.py gvreal $GV_PROPS)
echo "$CMD" > "$RG/launch-cmd.txt"
export JAVA_TOOL_OPTIONS=
start=$(date +%s)
set +e
LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe timeout "$TO" xvfb-run -a -s "-screen 0 1280x720x24" bash -c "$CMD" > "$RG/run.out" 2>&1
code=$?
set -e
OUT=$RG/runs/$(date +%m%d-%H%M%S)-$(basename "$SCEN" .txt); mkdir -p "$OUT"
cp "$G/gvreal.log" "$G/logs/latest.log" "$RG/run.out" "$OUT/" 2>/dev/null || true
[ -d "$G/screenshots" ] && cp -r "$G/screenshots" "$OUT/"
[ -d "$SAVE/radaraddon/telemetry" ] && cp -r "$SAVE/radaraddon/telemetry" "$OUT/"
echo "exit $code after $(( $(date +%s) - start )) s (124 = timeout)" | tee "$OUT/exit.txt"
python3 "$HERE/judge.py" "$OUT" "$SCEN" | tee "$OUT/judge.txt" || true
echo "results: $OUT"
