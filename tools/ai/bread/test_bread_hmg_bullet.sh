#!/bin/bash
# BREAD-HMG: offline test of the machine-gun round's rules (BreadHmgBulletRules). Needs only a JDK.
# --mutate: also checks that the test notices planted errors in a copy of the source.
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
SRC=$(cd "$HERE/../../.." && pwd)/src/main/java/com/yourname/radaraddon/bread/entity/BreadHmgBulletRules.java
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
run() { # $1 = the rules source
  local out; out=$(mktemp -d)
  cp "$HERE/HmgBulletOffline.java.txt" "$out/HmgBulletOffline.java"
  javac -nowarn -encoding UTF-8 -d "$out" "$1" "$out/HmgBulletOffline.java" 2>&1 | grep -v 'Picked up' || true
  java -cp "$out" HmgBulletOffline
}
run "$SRC"
if [ "$1" = "--mutate" ]; then
  n=0
  mutate() { # $1 from, $2 to, $3 name
    local d; d=$(mktemp -d); cp "$SRC" "$d/BreadHmgBulletRules.java"
    python3 - "$d/BreadHmgBulletRules.java" "$1" "$2" <<'PY'
import sys
p, a, b = sys.argv[1:4]
s = open(p, encoding="utf-8").read()
assert s.count(a) >= 1, "mutation target not found: " + a
open(p, "w", encoding="utf-8").write(s.replace(a, b, 1))
PY
    if run "$d/BreadHmgBulletRules.java" > /dev/null 2>&1; then echo "MUTANT SURVIVED: $3"; exit 1; else echo "mutant caught: $3"; n=$((n+1)); fi
  }
  mutate '"missile", "rocket", "tanshe",' '"missile", "rocket",' 'the word "tanshe" dropped from the list'
  mutate 'return launchShip != 0L && launchShip == hitShip;' 'return launchShip == hitShip;' 'a ground gun passes through the world'
  mutate 'return launchShip != 0L && launchShip == hitShip;' 'return launchShip != 0L;' 'a ship gun passes through every block'
  mutate 'return hardness >= 0.0F && hardness <= SOFT_HARDNESS;' 'return hardness <= SOFT_HARDNESS;' 'unbreakable blocks are chipped'
  mutate 'return hardness >= 0.0F && hardness <= SOFT_HARDNESS;' 'return hardness >= 0.0F;' 'every block is chipped'
  mutate 'return age > LIFE_TICKS;' 'return false;' 'a round never runs out'
  echo "mutants caught: $n of 6"
fi
