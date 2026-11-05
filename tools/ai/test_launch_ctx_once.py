#!/usr/bin/env python3
"""Logs 11-01: 65 of 504 blasts (59 SAM, 6 bombs) were cancelled by our own-ship guard; players: "hits on AI ships break
no blocks". BreadMissileVsSafety.rememberLaunchContext re-inferred the launch ship from the round's CURRENT position
whenever it was 0 (any ground launch). Once an AbstractArrow hit moves the round into the target's shipyard, the target
became the "launch ship" and MissileGuidanceSystem.onExplosionStart -> isOwnShipBlast cancelled the blast (no damage, no
blocks). A late first call also recorded the impact point as the spawn point (round never armed, spawn ship = target).

Fix: infer once, at the first call, and only if that call is early; a late first call is flagged and neither its
position nor the ship under it is trusted. Source checks + a Python model of the old/new rule + mutants.
MC/VS not available offline; compile/live NOT_RUN.
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/BreadMissileVsSafety.java"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


def body(src, sig):
    i = src.find(sig)
    if i < 0:
        return ""
    j = src.find("\n\t}\n", i)
    return src[i:j]


def rows(src):
    rc = body(src, "public static void rememberLaunchContext(Entity entity)")
    armed = body(src, "public static boolean isArmed(Entity entity)")
    spawn = body(src, "public static long spawnShipId(Entity entity)")
    return [
        ("boolean first = !nbt.contains(NBT_SPAWN_X);" in rc, "ctx: first call detected by the spawn stamp"),
        ("if (lateFirstContext(entity.tickCount)) nbt.putBoolean(NBT_CTX_LATE, true);" in rc, "ctx: late first call flagged"),
        ("if (first && !nbt.getBoolean(NBT_CTX_LATE) && nbt.getLong(NBT_LAUNCH_SHIP) == 0L) {" in rc,
         "ctx: launch ship inferred only on an early first call (never re-inferred later)"),
        ("return tickCount > CTX_LATE_TICKS;" in src and "public static final int CTX_LATE_TICKS = 3;" in src,
         "ctx: late = more than 3 ticks after spawn"),
        ("if (nbt.getBoolean(NBT_CTX_LATE)) return true;" in armed
         and armed.index("NBT_CTX_LATE") < armed.index("if (launch == 0) {"),
         "arm: a late spawn stamp does not keep the round unarmed"),
        ("if (!nbt.contains(NBT_SPAWN_X) || nbt.getBoolean(NBT_CTX_LATE)) return launchShipId(entity);" in spawn,
         "spawn ship: no ship-under-the-round guess from a late spawn point"),
    ]


def model(new, calls):
    """calls: list of (tickCount, shipUnderRound). Returns the stamped launch ship after all calls."""
    launch, stamped, late = 0, False, False
    for tick, ship in calls:
        first = not stamped
        if first:
            stamped = True
            late = tick > 3
        if new:
            if first and not late and launch == 0:
                launch = ship
        else:
            if launch == 0:
                launch = ship
    return launch


src = SRC.read_text(encoding="utf-8")
for ok, what in rows(src):
    check(ok, what)

TARGET = 1091
ground_sam = [(0, 0), (1, 0), (40, 0), (60, TARGET)]  # ground launch; at impact the arrow stands in the target's shipyard
check(model(False, ground_sam) == TARGET, "model: old rule stamps the target as launch ship (reproduces the 11-01 cancels)")
check(model(True, ground_sam) == 0, "model: new rule keeps a ground launch at 0")
deck = [(0, 1013), (5, 0), (60, TARGET)]
check(model(True, deck) == 1013 and model(False, deck) == 1013, "model: a deck launch keeps its own ship")
late_only = [(60, TARGET)]
check(model(True, late_only) == 0, "model: a first call at impact never adopts the target")

mutants = {
    "re-infer when 0": ("if (first && !nbt.getBoolean(NBT_CTX_LATE) && nbt.getLong(NBT_LAUNCH_SHIP) == 0L) {",
                        "if (nbt.getLong(NBT_LAUNCH_SHIP) == 0L) {"),
    "late not flagged": ("if (lateFirstContext(entity.tickCount)) nbt.putBoolean(NBT_CTX_LATE, true);", ""),
    "late spawn ship": ("if (!nbt.contains(NBT_SPAWN_X) || nbt.getBoolean(NBT_CTX_LATE)) return launchShipId(entity);",
                        "if (!nbt.contains(NBT_SPAWN_X)) spawn = entity.position();"),
    "late never armed": ("if (nbt.getBoolean(NBT_CTX_LATE)) return true;", ""),
}
for name, (a, b) in mutants.items():
    m = src.replace(a, b, 1)
    check(m != src and not all(ok for ok, _ in rows(m)), f"mutant caught: {name}")

print(f"test_launch_ctx_once: {'PASS' if not fails else 'FAIL'} ({fails} failed); compile/live NOT_RUN")
sys.exit(1 if fails else 0)
