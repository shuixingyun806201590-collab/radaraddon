#!/bin/bash
# PL-023 P1: offline test of the turret's pure classes (TurretRay, TurretPen, TurretLease). Needs only a JDK.
# --mutate: also checks that the test notices four planted errors in copies of the sources.
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
SRC=$(cd "$HERE/../../.." && pwd)/src/main/java/com/yourname/radaraddon/turret
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
run() { # $1 = dir with the three sources
  local out; out=$(mktemp -d)
  cp "$HERE/TurretPureTest.java.txt" "$out/TurretPureTest.java"
  javac -nowarn -d "$out" "$1/TurretRay.java" "$1/TurretPen.java" "$1/TurretPenResult.java" "$1/TurretLease.java" "$out/TurretPureTest.java" 2>&1 | grep -v 'Picked up' || true
  java -cp "$out" TurretPureTest
}
run "$SRC"
if [ "$1" = "--mutate" ]; then
  n=0
  mutate() { # $1 file, $2 from, $3 to, $4 name
    local d; d=$(mktemp -d); cp "$SRC"/Turret{Ray,Pen,PenResult,Lease}.java "$d/"
    python3 - "$d/$1" "$2" "$3" <<'PY'
import sys
p, a, b = sys.argv[1:4]
s = open(p, encoding="utf-8").read()
assert s.count(a) >= 1, "mutation target not found: " + a
open(p, "w", encoding="utf-8").write(s.replace(a, b, 1))
PY
    if run "$d" > /dev/null 2>&1; then echo "MUTANT SURVIVED: $4"; exit 1; else echo "mutant caught: $4"; n=$((n+1)); fi
  }
  mutate TurretRay.java '(int) Math.floor(ax)' '(int) ax' 'ray truncates instead of flooring'
  mutate TurretPen.java 'toughnessPenalty < 0.01 && !unbreakable' 'toughnessPenalty < 0.01' 'unbreakable blocks break'
  mutate TurretPen.java 'surfaceImpact && canBounce && roll < bounceChance ? BOUNCE : broken' 'canBounce && roll < bounceChance ? BOUNCE : broken' 'bounces inside armour'
  mutate TurretLease.java 'if (who < holder(now))' 'if (false)' 'a lower writer takes the lease'
  echo "mutants caught: $n of 4"
fi
