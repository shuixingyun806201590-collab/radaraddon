#!/usr/bin/env bash
# Run from the project root in the shared TK-017 WSL instance.
set -euo pipefail
export ALSOFT_DRIVERS=null
export TK017_HOME="${TK017_HOME:-/root/director-native-tk}"
export TK017_VERSION="${TK017_VERSION:-1.20.1-forge-47.3.32}"
id="$1"
mode="$2"
out="$PWD/build/nativecheck/$id"
jar="$PWD/build/nativecheck/check-$mode.jar"
mkdir "$out"
timeout=1500
if [ "$mode" = anchor ]; then timeout=480; fi
printf '{"await_marker":"native.done","timeout_seconds":%s,"settle_ticks":8,"hide_gui":true,"grab_screenshot":true}\n' "$timeout" > "$out/scene.json"
if [ "$mode" != air ]; then
  python3 -B tools/director/nativecheck/collect.py "$jar" "$out" &
  collector=$!
  trap 'kill "$collector" 2>/dev/null || true' EXIT
fi
bash tools/ai/tk017_pool/tk017_submit.sh --task-id "$id" --jar "$jar" --vs2 --mode java_restart \
  --out "$out" --scene "$out/scene.json" --resolution "${SIZE:-960x540x24}"
if [ "$mode" = anchor ]; then
  test -s "$out/anchor-report.json"
  grep -q '^COMPLETE_RESTORED ' "$out/anchor-check.txt"
fi
