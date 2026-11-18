#!/bin/bash
# PL-023 P1: offline test of the turret's pure classes (TurretRay, TurretPen, TurretLease). Needs only a JDK.
# --mutate: also checks that the test notices the planted errors in copies of the sources.
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
SRC=$(cd "$HERE/../../.." && pwd)/src/main/java/com/yourname/radaraddon/turret
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
CRM=$SRC/../crane/rig/CraneRigMath.java
run() { # $1 = dir with the three sources
  local out; out=$(mktemp -d)
  cp "$HERE/TurretPureTest.java.txt" "$out/TurretPureTest.java"
  javac -nowarn -d "$out" "$1/TurretRay.java" "$1/TurretPen.java" "$1/TurretPenResult.java" "$1/TurretLease.java" "$1/TurretCookoff.java" "$1/TurretLeaseRules.java" "$1/TurretBearing.java" "$1/TurretBallast.java" "$CRM" "$out/TurretPureTest.java" 2>&1 | grep -v 'Picked up' || true
  java -cp "$out" TurretPureTest
}
run "$SRC"
if [ "$1" = "--mutate" ]; then
  n=0
  mutate() { # $1 file, $2 from, $3 to, $4 name
    local d; d=$(mktemp -d); cp "$SRC"/Turret{Ray,Pen,PenResult,Lease,Cookoff,LeaseRules,Bearing,Ballast}.java "$d/"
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
  # the reviewer's mutants (TURRET-P1 review 8.3, R1-R8): all survived the first version of this test
  mutate TurretLease.java 'if (who < holder(now))' 'if (who <= holder(now))' 'R1 lease: the same writer cannot renew'
  mutate TurretPen.java 'float durabilityPenalty = ((float) Math.max(0.0, hardnessPenalty) + 1.0F) * (float) toughness / (float) incidentVel;' 'float durabilityPenalty = ((float) Math.max(0.0, hardnessPenalty) + 1.0F) * (float) toughness / (float) velMag;' 'R2 big: mass loss by whole speed, not normal speed'
  mutate TurretPen.java ': Math.max(baseBounce, 1.0 - incidence / deflection) * bounceBonus;' ': Math.max(baseBounce, 1.0 - incidence / deflection);' 'R3 big: bounce chance loses the hardness bonus'
  mutate TurretPen.java 'momentum * Math.max(0.25, 1.0 - hardnessPenalty / roundToughness)' 'momentum * (1.0 - hardnessPenalty / roundToughness)' 'R4 auto: damage floor 0.25 dropped'
  mutate TurretPen.java 'boolean shatter = surfaceImpact && outcome != BOUNCE && hardnessPenalty > roundToughness;' 'boolean shatter = outcome != BOUNCE && hardnessPenalty > roundToughness;' 'R5 shatters inside armour'
  mutate TurretPen.java 'double momentum = mass * velMag * incidence * bonus;' 'double momentum = mass * velMag * bonus;' 'R6 auto: incidence ignored'
  mutate TurretPen.java 'double bounceChance = deflection < 0.01 || incidence > deflection ? 0.0 : Math.max(baseBounce, 1.0 - incidence / deflection);' 'double bounceChance = deflection < 0.01 || incidence > deflection ? 0.0 : Math.max(baseBounce, 1.0 - incidence / deflection) * Math.max(1.0 - (hardness - penetration), 0.0);' 'R7 auto: big-cannon bounce bonus applied'
  mutate TurretPen.java 'return (int) Math.floor(total / toughness) >= PARTIAL_PARTS;' 'return (int) Math.floor(total / toughness) >= PARTIAL_PARTS - 1;' 'R8 partial: destroyed one toughness early'
  mutate TurretPen.java 'return total > 0;   // CBC' 'return false;   // CBC' 'toughness 0 never breaks'
  mutate TurretCookoff.java 'if (!(units > 0.0)) {' 'if (units < 0.0) {' 'cook-off: a blast with no ammunition'
  mutate TurretCookoff.java 'return Math.min(CAP, BASE + PER_UNIT * Math.max(0.0, units - 1.0));' 'return BASE + PER_UNIT * Math.max(0.0, units - 1.0);' 'cook-off: no cap'
  mutate TurretCookoff.java 'return bigRound ? 1.0 : Math.min(STORE_MAX, STORE_BASE + STORE_PER_UNIT * units);' 'return 1.0;' 'store: an autocannon always sets it off'
  mutate TurretCookoff.java 'return bigRound ? 1.0 : Math.min(STORE_MAX, STORE_BASE + STORE_PER_UNIT * units);' 'return Math.min(STORE_MAX, STORE_BASE + STORE_PER_UNIT * units);' 'store: a big round only by chance'
  mutate TurretCookoff.java 'return bigRound ? 1.0 : Math.min(STORE_MAX, STORE_BASE + STORE_PER_UNIT * units);' 'return bigRound ? 1.0 : STORE_BASE + STORE_PER_UNIT * units;' 'store: no 80 % cap'
  mutate TurretCookoff.java 'return roll < storeChance(bigRound, units);' 'return roll <= storeChance(bigRound, units);' 'store: goes off at the chance itself'
  mutate TurretCookoff.java 'return hitTick != Long.MIN_VALUE && hitTick == now;' 'return hitTick != Long.MIN_VALUE && now - hitTick <= 2L && now >= hitTick;' 'M7: a ring dug out a tick after a hit cooks off'
  mutate TurretCookoff.java 'return hitTick != Long.MIN_VALUE && hitTick == now;' 'return hitTick == now;' 'M7: a never-marked ring counts as hit'
  mutate TurretCookoff.java 'now - lastClick > REATTACH_KEEP' 'now - lastClick > REATTACH_KEEP * 100' 'reattach: progress never lapses'
  # CREW-P3T part A
  mutate TurretLeaseRules.java 'if (!active || stowing) {' 'if (!active) {' 'P3T: a writer gets in while the turret stows'
  mutate TurretLeaseRules.java 'return !active || stowing || lease.holder(now) != triggerWho;' 'return !active || stowing;' 'P3T: a trigger survives losing the lease'
  mutate TurretLeaseRules.java 'return lease.holder(now) <= who;' 'return lease.holder(now) < who;' 'P3T: the holder itself may not stop'
  mutate TurretBearing.java 'return wrap(yawLocalDeg - builtYawDeg);' 'return wrap(yawLocalDeg + builtYawDeg);' 'P3T bearing: built yaw added instead of taken off'
  mutate TurretBearing.java 'double x = -q[0], y = -q[1], z = -q[2], w = q[3];' 'double x = q[0], y = q[1], z = q[2], w = q[3];' 'P3T bearing: the ship rotation applied the wrong way round'
  mutate TurretBearing.java 'return Math.toDegrees(Math.atan2(-x, z));' 'return Math.toDegrees(Math.atan2(x, z));' 'P3T bearing: yaw counted anticlockwise'
  mutate TurretBearing.java 'return Math.toDegrees(Math.atan2(y, Math.sqrt(x * x + z * z)));' 'return Math.toDegrees(Math.atan2(y, Math.abs(z)));' 'P3T bearing: elevation ignores the sideways part'
  # CREW-P3T part A code review (AM1, AM2)
  mutate TurretLeaseRules.java 'return newProjectiles > 0 ? 1 : 0;' 'return Math.max(0, newProjectiles);' 'AM1: grapeshot counted as many shots'
  mutate TurretLeaseRules.java '&& ammo < lastAmmo && now <= countUntil ? lastAmmo - ammo : 0;' '&& ammo < lastAmmo ? lastAmmo - ammo : 0;' 'AM2: a magazine taken off by hand counted as fire'
  mutate TurretLeaseRules.java 'return lastAmmo >= 0 && ammo >= 0 && ammo < lastAmmo' 'return ammo < lastAmmo' 'AM2: the first reading counted as shots'
  # TURRET-P5
  mutate TurretBallast.java 'out[i + 1] = (m0 * (c0[i] - pivot[i]) - m1 * (c1[i] - pivot[i])) / dm;' 'out[i + 1] = ((c0[i] - pivot[i]) - (c1[i] - pivot[i])) / dm;' 'P5: the centre formula loses the masses'
  # not a mutant: "the pivot not taken off first" - at shipyard coordinates (2.8e7) both forms agree to ~1e-8 for these masses;
  # the error that matters there is the rounding of the readings themselves (card result notes)
  mutate TurretBallast.java 'pivot[0] + rel[0] * c - rel[2] * s, pivot[1] + rel[1], pivot[2] + rel[0] * s + rel[2] * c' 'pivot[0] + rel[0] * c + rel[2] * s, pivot[1] + rel[1], pivot[2] - rel[0] * s + rel[2] * c' 'P5: the load turns the other way round'
  mutate TurretBallast.java 'return GRAVITY * massKg * Math.min(blocksNow, blocksAtActivation) / blocksAtActivation;' 'return GRAVITY * massKg;' 'P5: the weight does not fall with the blocks shot away'
  mutate TurretBallast.java 'if (!(dm > MIN_MASS)) {' 'if (!(dm > 0.0)) {' 'P5: the half-kilogram threshold dropped'
  mutate TurretBallast.java 'public static final double GRAVITY = 10.0;' 'public static final double GRAVITY = 9.81;' 'P5: another gravity'
  mutate TurretBallast.java 'return !hasWheels && !hasFeet;' 'return true;' 'P5: a wheeled ship gets the load'
  mutate TurretBallast.java 'return bound || missingTicks < MISSING_TICKS;' 'return true;' 'P5: a lost part keeps its load for ever'
  echo "mutants caught: $n of 39"
fi
