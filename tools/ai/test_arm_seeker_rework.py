"""Anti-radiation seeker rework (10-21).

Before: the seeker searched every radiating emitter in the level out to 4000 blocks, widened its cone
55 -> 80 -> 110 degrees with flight time, aimed at the exact RF block every tick (following a moving ship
even through the 100-tick memory after shutdown) and hard-locked at 50 blocks -- "point it roughly at the
radar and it always hits".
After: cued (fire-control / AI preferred ship, own ship illuminated) 30 deg / 3000; blind 20 deg / 1200,
no widening; the seeker only measures bearing (error ~1.5 deg far, ~0.6 deg inside 150 blocks, slow drift);
after shutdown the aim freezes at the last measured point; same-ship switch needs <=15 deg and 20 ticks.
Source contracts + the error numbers (the guidance itself needs a running server).
Run: python tools/ai/test_arm_seeker_rework.py
"""
from pathlib import Path
import math
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


seeker = rd("guidance/ArmSeeker.java")
watch = rd("guidance/EmitterWatch.java")
mgs = rd("MissileGuidanceSystem.java")


def const(name):
    m = re.search(name + r"\s*=\s*([0-9.]+)", seeker)
    return float(m.group(1)) if m else None


# 1. acquisition: cued vs blind, no widening
check(const("CUED_RANGE") == 3000 and const("CUED_HALF_CONE_DEG") == 30, "cued 30 deg / 3000")
check(const("BLIND_RANGE") == 1200 and const("BLIND_HALF_CONE_DEG") == 20, "blind 20 deg / 1200")
check("110.0" not in seeker and "80.0" not in seeker and 'getDouble("fadongji1")' not in seeker, "cone no longer widens with flight time")
check("4000" not in seeker, "no level-wide 4000-block search")
acq = seeker.split("public static boolean tryAutonomousAcquire")[1].split("@Nullable")[0]
check("boolean cued = preferShip != 0L && preferShip != launch;" in acq, "cue = preferred ship from fire control / AI")
check("pickBestInCone(sl, launch, pos, dir, BLIND_RANGE, BLIND_HALF_CONE_DEG)" in acq, "blind shots use the narrow short cone")
check("pickIlluminatorInCone(sl, launch, pos, dir, CUED_HALF_CONE_DEG)" in acq, "illuminator (RWR bearing) counts as cued")
check(seeker.count("if (!EmitterWatch.isRadiating(sl, e.pos())) continue;") == 2, "silent / destroyed emitters still never acquired")

# 2. bearing error
pa = seeker.split("public static Vec3 perceivedAim")[1].split("public static boolean frozen")[0]
check("if (!EmitterWatch.isRadiating(level, emitter) && nbt.contains(NBT_FIX_X))" in pa and "return lastFix(nbt);" in pa,
      "emitter off -> frozen last measured point (no live ship position)")
check("dist * Math.tan(Math.toRadians(errDeg(dist)))" in pa, "lateral error grows with range")
check("nbt.putDouble(NBT_FIX_X, aim.x);" in pa, "measured (erroneous) point remembered for shutdown")
check("if (!fresh && now - nbt.getLong(NBT_ERR_T) < ERR_STEP) return;" in seeker, "error drifts every ERR_STEP ticks, not per-tick jitter")

far, near, dn, df = const("ERR_FAR_DEG"), const("ERR_NEAR_DEG"), const("ERR_NEAR"), const("ERR_FAR")


def err_deg(d):
    t = max(0.0, min(1.0, (d - dn) / (df - dn)))
    return near + (far - near) * t


def lateral(d):
    return d * math.tan(math.radians(err_deg(d)))


check(40 <= lateral(2000) <= 60, f"1 sigma at 2000 blocks ~50 ({lateral(2000):.1f})")
check(1.0 <= lateral(150) <= 2.5, f"1 sigma at 150 blocks ~2 ({lateral(150):.2f})")
check(lateral(30) < 0.5, f"1 sigma at 30 blocks well inside the 6-block fuse ({lateral(30):.2f})")
keep = const("ERR_KEEP")
check(keep is not None and 0 < keep < 1 and "Math.sqrt(1.0 - keep * keep)" in seeker, "AR(1) drift keeps unit variance")
check(const("ERR_CLAMP") == 2.0, "single axis clamped to 2 sigma")

# 3. guidance uses the perceived aim, frozen -> no lead
arm = mgs.split("if (AntiRadiationHelper.isArm(missile)) {\n                impactAim = shipImpactAim")[1][:700]
check("ArmSeeker.perceivedAim(level, missile, ep)" in arm, "guidance aims at the perceived point")
check("if (com.yourname.radaraddon.guidance.ArmSeeker.frozen(missile)) targetVel = Vec3.ZERO;" in arm, "frozen aim gets no target-velocity lead")
check("RadiatingEmitterIndex.worldPos(level, ep)" not in arm, "no exact emitter position in the guidance loop")

# 4. commit / memory / HOJ
check("COMMIT_RANGE = 25.0" in seeker, "terminal hard lock 25 blocks")
check("MEMORY_TICKS = 100" in watch, "memory length unchanged")
check("HOJ_SWITCH_DEG = 15.0" in watch and "REACQ_TICKS = 20" in watch, "same-ship switch needs <=15 deg and 20 ticks")
ea = watch.split("public static EmitterArmCheck ensureArm")[1]
check("BlockPos alt = alternateNearLos(level, missile, shipId, emitter);" in ea, "switch candidate gated by LOS angle")
check("if (now < nbt.getLong(NBT_REACQ_DUE)) return EmitterArmCheck.memory(contract);" in ea, "re-acquisition delay flies the frozen point")
check(ea.index("nbt.remove(NBT_REACQ_DUE);") < ea.index("BlockPos alt = alternateNearLos"), "emitter back on clears a pending switch")
check("findAlternateOnShip(level, shipId, emitter)" not in ea, "no instant switch to anywhere on the ship")
alt = watch.split("static BlockPos alternateNearLos")[1].split("/** 确保 ARM")[0]
check("ArmSeeker.lastFix(missile)" in alt and "if (!isRadiating(level, c)) continue;" in alt, "LOS reference = last measured point; only radiating candidates")

# 5. AI evasion follows the new commit range
check("ArmSeeker.COMMIT_RANGE + SAFETY_MARGIN" in rd("ai/AiRadarEvade.java"), "AI 'too late' threshold follows COMMIT_RANGE")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} arm_seeker_rework {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
