#!/bin/sh
# BREAD-B2A acceptance 3: offline back-blast cone against the real production class.
set -e
ROOT=$(CDPATH= cd -- "$(dirname "$0")/../../.." && pwd)
OUT=$(mktemp -d)
javac -encoding UTF-8 -d "$OUT" \
  "$ROOT/src/main/java/com/yourname/radaraddon/bread/rpg/BreadRpgBackblast.java" \
  "$ROOT/tools/ai/bread_b2a/BreadRpgBackblastTest.java"
java -cp "$OUT" com.yourname.radaraddon.bread.rpg.BreadRpgBackblastTest
