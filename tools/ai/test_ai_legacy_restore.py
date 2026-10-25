"""User 10-25 layered upgrade, step 1: non-campaign AI fires the pre-10-18 virtual weapons again.

The legacy blocks must be the git originals verbatim (8eb16ce7^ = just before Codex made the fighter / guns physical-only),
gated by AiWeaponMode.legacyVirtual; the physical paths campaign units and ACM use stay as they are.
"""
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
P = "src/main/java/com/yourname/radaraddon/"
PASS = FAIL = 0


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def old(rev, rel):
    return subprocess.check_output(["git", "show", f"{rev}:{P}{rel}"], cwd=ROOT).decode("utf-8")


def now(rel):
    return (ROOT / P / rel).read_text(encoding="utf-8")


def method(src, head):
    """Text of the method starting at `head` (a line prefix), through its closing brace at the same indent."""
    i = src.index(head)
    indent = head[:len(head) - len(head.lstrip("\t "))]
    j = src.index("\n" + indent + "}\n", i)
    return src[i:j + len(indent) + 3]


BEFORE = "8eb16ce7^"
fap_old, fap = old(BEFORE, "ai/FighterAirPilot.java"), now("ai/FighterAirPilot.java")

# launch: from the guided flag to the end of the old method, verbatim inside launchLegacy
old_launch = method(fap_old, "\tprivate boolean launch(ServerLevel sl, BlockPos worldPosition, boolean close, boolean fox2) {")
tail = old_launch[old_launch.index("\t\tboolean guided = fox2 || (graphBvr && !close);"):]
legacy = method(fap, "\tprivate boolean launchLegacy(")
check(legacy.endswith(tail), "launchLegacy = the 8eb16ce7^ launch tail verbatim (own missile spawn, old NBT, guidance, spendRound)")
cur_launch = method(fap, "\tprivate boolean launch(ServerLevel sl, BlockPos worldPosition, boolean close, boolean fox2) {")
check(cur_launch.startswith(old_launch[:old_launch.index("\t\tboolean guided")]
      + "        if (legacyWeapons) return launchLegacy(sl, worldPosition, close, fox2, radarPos, targetPos, ship, nose);\n"),
      "launch keeps the old prelude (bench hold, magazine, radar / target / nose) and hands the legacy tail exactly those")
check(method(fap_old, "\tprivate void spendRound(boolean close) {") in fap, "spendRound verbatim")
old_chaff = method(fap_old, "\tprivate void dumpChaff(ServerLevel sl, Object ship, BlockPos worldPosition) {")
check(old_chaff.replace("private void dumpChaff(", "private void dumpChaffLegacy(", 1) in fap, "dumpChaffLegacy = 8eb16ce7^ dumpChaff verbatim")
check(method(fap_old, "\tprivate boolean spawnFallbackChaff(") in fap, "spawnFallbackChaff verbatim")
preset = fap_old[fap_old.index("\t\tif (graphBvr) {\n\t\t\tif (!bvrAmmoOn) {"):fap_old.index("\t\t\troundsLeft = FOX2_ROUNDS;\n\t\t}\n") + len("\t\t\troundsLeft = FOX2_ROUNDS;\n\t\t}\n")]
check("        } else\n" + preset in fap, "graph magazine preset (FOX2 6, BVR far 6 + fox 2) verbatim, virtual mode only")
check("\t\tif (DsFireGate.tryAgm(sl, worldPosition, targetShipId)) {\n\t\t\tif (legacyWeapons) roundsLeft--;\n\t\t\telse refreshPhysicalStock(sl, myId);" in fap,
      "fireAgm spends the old magazine in virtual mode")

# the physical paths are textually unchanged
check("\tprivate void dumpChaff(ServerLevel sl, Object ship, BlockPos worldPosition) {\n        dumpRackDecoys(sl, worldPosition);\n\t}" in fap
      and "if (!DsFireGate.tryAirRackExact(sl, worldPosition, targetShipId, close || fox2)) return false;\n        refreshPhysicalStock(sl, shipIdOf(sl, worldPosition));" in fap,
      "physical launch / decoys (campaign, joint, V2, ACM) unchanged")
calls = re.findall(r"\bdumpChaff\(sl, ship, (?:worldPosition|pos)\);", fap)
check(len(calls) == 1 and fap.count("dumpDecoys(sl, ship, worldPosition);") == 5 and fap.count("dumpDecoys(sl, ship, pos);") == 1,
      "every decoy call goes through dumpDecoys (virtual -> legacy, else physical)")

# who is virtual this tick
tick = fap[fap.index("\tpublic void tick(ServerLevel sl, BlockPos worldPosition, Object ship, long myId) {"):fap.index("\t\tif (graphHeli) {\n\t\t\tAiHeliRotor.keep(sl, ship, myId);")]
order = [tick.index(s) for s in ("boolean virtual = AiWeaponMode.legacyVirtual(sl, myId);", "weaponsVirtual(virtual);",
                                   "BomberRaidOps.isMember(myId)) {", "weaponsVirtual(false);", "if (tickJoint(", "if (tickAcm(",
                                   "refreshAim(sl);\n\t\tweaponsVirtual(virtual);", "if (!legacyWeapons) refreshPhysicalStock(sl, myId);")]
check(order == sorted(order), "virtual for raid + graph paths; joint tasks / V2 brains / ACM fly the real mounts")
check("\t\tlegacyWeapons = on;\n\t\tnoseGun.virtual(on);\n\t\ttailGun.virtual(on);" in fap, "the nose and tail gun follow the same mode")
mode = now("ai/AiWeaponMode.java")
check("return level == null || shipId <= 0L || !CampaignBodies.member(level, shipId);" in mode, "campaign units are never virtual")

# guns
nose_old, nose = old(BEFORE, "ai/AiNoseGun.java"), now("ai/AiNoseGun.java")
check(method(nose_old, "\tprivate static boolean spawnAlong(") in nose, "AiNoseGun.spawnAlong verbatim (AP + flak autocannon, unlimited)")
check("\t\t\treturn ForgeRegistries.ENTITY_TYPES.getValue(AP_ID) != null\n\t\t\t\t\t|| ForgeRegistries.ENTITY_TYPES.getValue(FLAK_ID) != null;" in nose,
      "virtual nose gun ammo = the old registry check")
loop_old = "\t\t\tboolean ap = spawnAlong(sl, spawn, nose, myId, true);\n\t\t\tboolean flak = spawnAlong(sl, spawn, nose, myId, false);\n\t\t\tif (ap || flak) {\n\t\t\t\tspawned += (ap ? 1 : 0) + (flak ? 1 : 0);\n\t\t\t\tplaySound(sl, spawn);\n\t\t\t}\n"
check(loop_old in nose_old and "\t\t\tif (virtual) {\n" + loop_old + "\t\t\t} else {\n            spawned += com.yourname.radaraddon.deadlystrike.DsMountedGuns.fire(" in nose,
      "nose gun burst: old spawn in virtual mode, DsMountedGuns otherwise")
tail_old, tailg = old(BEFORE, "ai/AiTailGun.java"), now("ai/AiTailGun.java")
check(method(tail_old, "\tprivate static boolean spawnRound(") in tailg, "AiTailGun.spawnRound verbatim")
loop_old = "\t\t\tboolean ap = spawnRound(sl, spawn, tx, ty, tz, myId, true);\n\t\t\tboolean flak = spawnRound(sl, spawn, tx, ty, tz, myId, false);\n\t\t\tif (ap) spawned++;\n\t\t\tif (flak) spawned++;\n\t\t\tif (ap || flak) {\n\t\t\t\tplaySound(sl, spawn);\n\t\t\t}\n"
check(loop_old in tail_old and "\t\t\tif (virtual) {\n" + loop_old + "\t\t\t} else {\n" in tailg, "tail gun burst: old spawn in virtual mode")
check("private boolean virtual;" in nose and "private boolean virtual;" in tailg and "->" not in method(nose, "\tprivate static boolean spawnAlong("),
      "default physical (tests and other owners see the real mounts unless the pilot says virtual)")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} ai_legacy_restore {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
