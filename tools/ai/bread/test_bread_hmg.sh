#!/bin/sh
# Offline checks for BreadHmgRules and BreadHmgAnim. --mutate N expects that mutant to fail.
set -e
ROOT=$(CDPATH= cd -- "$(dirname "$0")/../../.." && pwd)
OUT=$(mktemp -d)
javac -encoding UTF-8 -d "$OUT" \
  "$ROOT/src/main/java/com/yourname/radaraddon/bread/block/BreadHmgRules.java" \
  "$ROOT/src/main/java/com/yourname/radaraddon/client/bread/BreadHmgAnim.java" \
  "$ROOT/tools/ai/bread/HmgOffline.java"
if [ "$1" = "--mutate" ]; then
  java -cp "$OUT" com.yourname.radaraddon.bread.block.HmgOffline --mutate "$2"
else
  java -cp "$OUT" com.yourname.radaraddon.bread.block.HmgOffline
  if command -v python3 >/dev/null 2>&1; then PY=python3; else PY=python; fi
  "$PY" "$ROOT/tools/ai/bread_hmg_models.py" --check
fi
