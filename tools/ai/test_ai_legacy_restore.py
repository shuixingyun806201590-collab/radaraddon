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
# AIR-1 decision A (user 11-05 "测试冲突按A处理"): GPT special-bombs-ir / ai-fox2-simple (c1a658624, task card
# docs/ai/tasks/2026-11-05-special-bombs-ir.md "最终方向") put the simple AI FOX2 hand-off into the legacy tail: a close round is armed
# for AiIrGuidance before it is added, and no longer takes the radar learn-trace branch. Those two edits are the new baseline;
# every other byte of the 8eb16ce7^ tail is still pinned.
FOX2_ARM = ("\t\tif (close) {\n"
            "\t\t\tcom.yourname.radaraddon.guidance.ir.AiIrGuidance.arm(missile, targetShipId);\n"
            "\t\t\tnbt.putLong(com.yourname.radaraddon.guidance.aam.IrLaunchCueService.NBT_SHOT,\n"
            "\t\t\t\t\tcom.yourname.radaraddon.guidance.aam.IrLaunchCueService.nextShot());\n"
            "\t\t}\n")
ADD = "\t\tboolean added = sl.addFreshEntity(missile);\n"
GUIDED_OLD, GUIDED_NEW = "\t\tif (guided && targetShipId != 0L) {\n", "\t\tif (guided && !close && targetShipId != 0L) {\n"
ok_base = tail.count(ADD) == 1 and tail.count(GUIDED_OLD) == 1
tail_a = tail.replace(ADD, FOX2_ARM + ADD, 1).replace(GUIDED_OLD, GUIDED_NEW, 1)
check(ok_base and legacy.endswith(tail_a),
      "launchLegacy = the 8eb16ce7^ launch tail verbatim + only the 11-05 AI FOX2 hand-off (decision A: arm before add, no radar trace for IR)")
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
check("\t\tif (DsFireGate.tryAgm(sl, worldPosition, targetShipId) || legacyWeapons && com.yourname.radaraddon.deadlystrike.DsFireGateLegacy.agm(sl, worldPosition, targetShipId)) {\n\t\t\tif (legacyWeapons) roundsLeft--;\n\t\t\telse refreshPhysicalStock(sl, myId);" in fap,
      "fireAgm: real AGM rack first, else (virtual) the old nose AGM; spends the old magazine in virtual mode")

# the physical paths are textually unchanged
check("\tprivate void dumpChaff(ServerLevel sl, Object ship, BlockPos worldPosition) {\n        dumpRackDecoys(sl, worldPosition);\n\t}" in fap
      and "if (!DsFireGate.tryAirRackExact(sl, worldPosition, targetShipId, close || fox2)) return false;\n        refreshPhysicalStock(sl, shipIdOf(sl, worldPosition));" in fap,
      "physical launch / decoys (campaign, joint, V2, ACM) unchanged")
# AIR-1: by where each call sits, not by how many there are (AGGR-1 added two dumpDecoys calls in its press path and the old
# "== 5" count failed although every one still went through dumpDecoys).
METHOD_HEAD = re.compile(r"^\t(?:private|public|protected|static)[^;\n]*\b(\w+)\([^;\n]*\{$", re.M)


def callers(src, call):
    """Names of the methods holding each `call(` (word-bounded), definitions excluded."""
    heads = [(m.start(), m.group(1)) for m in METHOD_HEAD.finditer(src)]
    out = []
    for m in re.finditer(r"(?<![\w.])" + re.escape(call) + r"\(", src):
        line = src[src.rfind("\n", 0, m.start()) + 1:src.find("\n", m.start())]
        if METHOD_HEAD.match(line):
            continue
        owner = [n for s, n in heads if s < m.start()]
        out.append(owner[-1] if owner else "?")
    return out


chaff, chaff_leg, rack = callers(fap, "dumpChaff"), callers(fap, "dumpChaffLegacy"), callers(fap, "dumpRackDecoys")
decoys = callers(fap, "dumpDecoys")
check(chaff == ["dumpDecoys"] and chaff_leg == ["dumpDecoys"] and set(rack) <= {"dumpChaff", "tickAcm"} and "dumpDecoys" not in decoys
      and len(decoys) >= 1 and "if (legacyWeapons) {" in method(fap, "\tprivate void dumpDecoys("),
      f"every decoy call goes through dumpDecoys (virtual -> legacy, else physical); physical rack decoys only in dumpChaff / ACM "
      f"(dumpDecoys from {sorted(set(decoys))})")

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

# 1b helicopters: the whole 8eb16ce7^ classes under a Legacy name, chosen per tick by the pilot
for name in ("AiHeliAgm", "AiHeliGun"):
    was, got = old(BEFORE, f"ai/{name}.java"), now(f"ai/{name}Legacy.java")
    note = (f"// Before 10-18: {name} as it was at 8eb16ce7^ (verbatim; only the class name differs), for AI on its own virtual weapons\n"
            f"// (AiWeaponMode.legacyVirtual, user 10-25). FighterAirPilot picks this or {name} each tick.\n")
    check(got == was.replace(f"public final class {name} {{", note + f"public final class {name}Legacy {{", 1), f"{name}Legacy = 8eb16ce7^ {name} verbatim")
    check(f"public final class {name} {{" in now(f"ai/{name}.java") and "Legacy" not in now(f"ai/{name}.java"), f"{name} (physical) untouched")
check("if (legacyWeapons) heliAgmLegacy.tick(sl, ship, worldPosition, myId, targetShipId, tx, tgtHullY, tz);\n\t\t\t\t\telse heliAgm.tick(" in fap
      and "return legacyWeapons ? heliAgmLegacy.ammo() : heliAgm.ammo(sl, myId);" in fap and fap.count("heliAgmLegacy.reset();") == 2
      and "if (legacyWeapons) heliGunLegacy.tick(sl, ship, myId, him, tv, tx, tgtHullY, tz);\n\t\t\t\telse heliGun.tick(" in fap
      and "horiz <= (legacyWeapons ? AiHeliGunLegacy.FIRE_HORIZ : AiHeliGun.FIRE_HORIZ)" in fap,
      "helicopter: 16 virtual laser AGMs and the old taov-gun burst (520 m) in virtual mode, the mounts otherwise")

# 1c missile ship: old fireOne / throwSmoke, only the per-world memory and hintPos(level, …) rewired
ms_old, ms = old(BEFORE, "ai/AiMissileShip.java"), now("ai/AiMissileShip.java")
f1 = method(ms_old, "\tprivate static boolean fireOne(ServerLevel level, VsShipCache.CachedShip ship, Vec3 origin,")
f2 = method(ms_old, "\tprivate static int throwSmoke(ServerLevel level, VsShipCache.CachedShip ship, Vec3 origin, Vec3 player) {")
check(f1.replace("fireOne(", "fireOneLegacy(", 1).replace("MEM.get(ship.id())", "memory(level).get(ship.id())", 1) in ms
      and f2.replace("throwSmoke(", "throwSmokeLegacy(", 1).replace("hintPos(ship.id(), origin)", "hintPos(level, ship.id(), origin)", 1) in ms,
      "AiMissileShip fireOneLegacy / throwSmokeLegacy = 8eb16ce7^ bodies (groundmissile_1, smoke fan)")
check("if (AiWeaponMode.legacyVirtual(level, ship.id())) return fireOneLegacy(level, ship, origin, hint, target, salvoIdx);" in ms
      and "if (AiWeaponMode.legacyVirtual(level, ship.id())) return throwSmokeLegacy(level, ship, origin, player);" in ms,
      "missile ship picks the old launch for non-campaign ships")

# 1c DsFireGate: the removed virtual launches, ce02f963^ verbatim, in DsFireGateLegacy; DsFireGate itself untouched
g_old, gl, g = old("ce02f963^", "deadlystrike/DsFireGate.java"), now("deadlystrike/DsFireGateLegacy.java"), now("deadlystrike/DsFireGate.java")
for head in ("\tprivate static boolean spawnAgm(", "\tprivate static RackLaunchSpawn noseLaunch(", "\tprivate static boolean spawnLittleBomb(",
             "\tprivate static boolean spawnJdam2(", "\tprivate static boolean spawnArm("):
    check(method(g_old, head) in gl, "DsFireGateLegacy." + head.strip().split("(")[0].split(" ")[-1] + " = ce02f963^ verbatim")
check(method(g_old, "\tpublic static boolean tryAirTorpedo(").replace("tryAirTorpedo(", "airTorpedo(", 1) in gl
      and method(g_old, "\tpublic static boolean tryAiAirMine(ServerLevel level, BlockPos brainPos, double ax, double az, long targetShipId) {").replace("tryAiAirMine(", "airMine(", 1) in gl,
      "air torpedo / MK62 mine drops = ce02f963^ bodies")
check("DsFireGateLegacy" not in g and "AiWeaponMode" not in g, "DsFireGate (real mounts) untouched")
for call, legacy in (("DsFireGate.tryAiArm(sl, worldPosition, targetShipId > 0L ? targetShipId : 0L, armEmitter)", "DsFireGateLegacy.arm(sl, worldPosition, targetShipId > 0L ? targetShipId : 0L, armEmitter)"),
                     ("DsFireGate.tryAiAirMine(sl, worldPosition, ox, oz, targetShipId)", "DsFireGateLegacy.airMine(sl, worldPosition, ox, oz, targetShipId)"),
                     ("DsFireGate.tryAiJdam(sl, worldPosition, targetShipId, aim)", "DsFireGateLegacy.jdam(sl, worldPosition, targetShipId, aim)"),
                     ("DsFireGate.tryAirTorpedo(sl, worldPosition, targetShipId)", "DsFireGateLegacy.airTorpedo(sl, worldPosition, targetShipId)"),
                     ("DsFireGate.tryLittleBomb(sl, worldPosition, bombTarget)", "DsFireGateLegacy.littleBomb(sl, worldPosition)")):
    check(f"if (!{call}\n\t\t\t\t&& !(legacyWeapons && com.yourname.radaraddon.deadlystrike.{legacy})) {{" in fap,
          "graph bomber: real mount first, the old virtual drop only in virtual mode: " + legacy.split("(")[0])

print(f"{'PASS' if FAIL == 0 else 'FAIL'} ai_legacy_restore {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
