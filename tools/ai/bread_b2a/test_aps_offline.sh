#!/bin/sh
# BREAD-B2A acceptance 1 and 2: offline APS rules and type rule against the real production classes and tag files.
# --bread runs acceptance 2 with bread 2.7.0's rule instead (regression: must fail on CBC shells / anti-air missiles).
ROOT=$(CDPATH= cd -- "$(dirname "$0")/../../.." && pwd)
OUT=$(mktemp -d)
H=$ROOT/src/main/java/com/yourname/radaraddon/bread/hardkill
javac -encoding UTF-8 -d "$OUT" $H/BreadApsKind.java $H/BreadApsRules.java $H/BreadApsEligibility.java $H/BreadApsPower.java "$ROOT/tools/ai/bread_b2a/BreadApsPowerTest.java" \
  "$ROOT/tools/ai/bread_b2a/BreadApsRulesTest.java" "$ROOT/tools/ai/bread_b2a/BreadApsEligibleTest.java" || exit 1
if [ "$1" = "--bread" ]; then
  java -Drepo="$ROOT" -cp "$OUT" com.yourname.radaraddon.bread.hardkill.BreadApsEligibleTest --bread
else
  java -cp "$OUT" com.yourname.radaraddon.bread.hardkill.BreadApsRulesTest && java -cp "$OUT" com.yourname.radaraddon.bread.hardkill.BreadApsPowerTest && java -Drepo="$ROOT" -cp "$OUT" com.yourname.radaraddon.bread.hardkill.BreadApsEligibleTest
fi
