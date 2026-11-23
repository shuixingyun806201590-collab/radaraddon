#!/bin/sh
# BREAD-HMG-2 card 4 offline 1-3: rules + source checks for the machine-gun round, pure JDK.
#   sh tools/ai/bread/test_bread_hmg_bullet.sh            # ok on the checkout
#   sh tools/ai/bread/test_bread_hmg_bullet.sh --mutate   # every mutant below must be killed
set -e
ROOT=$(CDPATH= cd -- "$(dirname "$0")/../../.." && pwd)
SRC=$ROOT/src/main/java

run() {  # $1 = java source root
	OUT=$(mktemp -d)
	javac -encoding UTF-8 -d "$OUT" "$1/com/yourname/radaraddon/bread/entity/BreadHmgBulletRules.java" \
		"$ROOT/tools/ai/bread/HmgBulletOffline.java" >/dev/null 2>&1 || { rm -rf "$OUT"; return 2; }
	java -cp "$OUT" com.yourname.radaraddon.bread.entity.HmgBulletOffline "$1" >/dev/null 2>&1
	R=$?
	rm -rf "$OUT"
	return $R
}

if [ "$1" != "--mutate" ]; then
	OUT=$(mktemp -d)
	javac -encoding UTF-8 -d "$OUT" "$SRC/com/yourname/radaraddon/bread/entity/BreadHmgBulletRules.java" "$ROOT/tools/ai/bread/HmgBulletOffline.java"
	java -cp "$OUT" com.yourname.radaraddon.bread.entity.HmgBulletOffline "$SRC"
	rm -rf "$OUT"
	exit 0
fi

# mutant: file (under bread/) | sed expression
MUTANTS='entity/BreadHmgBulletRules.java|s/SOFT_HARDNESS = 2.0F/SOFT_HARDNESS = 20.0F/
entity/BreadHmgBulletRules.java|s/hardness >= 0.0F \&\& //
entity/BreadHmgBulletRules.java|s/return launchShip != 0L \&\& launchShip == hitShip;/return false;/
entity/BreadHmgBulletRules.java|s/return launchShip != 0L \&\& launchShip == hitShip;/return launchShip == hitShip;/
entity/BreadHmgBulletRules.java|s/return age > LIFE_TICKS;/return false;/
init/MianbaosModernwarfareModEntities.java|s/register("bread_hmg_bullet"/register("bread_hmg_tanshe"/
block/BreadHmgFire.java|s/eject(level, pos, state/level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, 0, 0, 0, 1, 0, 0, 0, 0); eject(level, pos, state/
entity/BreadHmgBulletRules.java|s/return age <= MUZZLE_GUARD_TICKS \&\& /return /
MianbaoMissingMappings.java|s/"gun_turrettanshe"/"gun_turret"/
block/BreadHmgCbcRound.java|s/return Result.BLOCKED;/{ }/
block/BreadHmgFire.java|s/if (shot != BreadHmgCbcRound.Result.FIRED) return false;//'

TMP=$(mktemp -d)
n=0; killed=0
echo "$MUTANTS" | while IFS='|' read -r file expr; do
	n=$((n + 1))
	rm -rf "$TMP/src" && mkdir -p "$TMP/src"
	cp -r "$SRC/com" "$TMP/src/"
	F="$TMP/src/com/yourname/radaraddon/bread/$file"
	before=$(md5sum < "$F")
	sed -i "$expr" "$F"
	if [ "$before" = "$(md5sum < "$F")" ]; then echo "mutant $n: sed did not apply ($file)"; exit 1; fi
	if run "$TMP/src"; then echo "mutant $n SURVIVED: $file $expr"; exit 1; fi
	echo "mutant $n killed: $file"
done
R=$?
rm -rf "$TMP"
[ $R -eq 0 ] && echo "all mutants killed"
exit $R
