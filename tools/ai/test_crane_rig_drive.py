#!/usr/bin/env python3
"""RIG-3 (PL-013 flat crane): offline checks of the Create drive rules - the real CraneRigDrive with CraneRigServo,
KineticDriveMath (and their pure dependencies) through javac. RIG-3 card section 4 items 1-7; mutations must be caught;
source checks of the crane base / drive block wiring.
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SRC = {k: (J / k).read_text(encoding="utf-8") for k in (
    "crane/rig/CraneRigDrive.java",
    "crane/rig/CraneRigServo.java",
    "crane/rig/CraneRigLayout.java",
    "crane/rig/CraneRigMath.java",
    "crane/CraneHoistMath.java",
    "crane/TelescopicBoomMath.java",
    "ordnance/KineticDriveMath.java",
)}
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
package com.yourname.radaraddon.crane.rig;
import java.util.*;
import static com.yourname.radaraddon.crane.rig.CraneRigLayout.*;
public class DriveHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static CraneRigServo crane() { return new CraneRigServo(new int[] {ROOT, LUFF, SLIDE, HOIST}, new int[] {0, 0, 5, 0}); }
    static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }
    public static void main(String[] x) {
        // 1. directions and limits
        CraneRigServo s = crane();
        // RIG-8 (user 11-05) gears turns down to 1/8, at most 30 deg/s: the rates below are the new ones, the items unchanged
        ok(CraneRigDrive.apply(s, LUFF, 16, 1) && s.target(1) == 80 && near(s.speed(1), 12), "1. luff +16 RPM: up to 80 at 12 deg/s");
        CraneRigDrive.apply(s, LUFF, -16, 1);
        ok(s.target(1) == -10, "1. luff -16 RPM: down to -10");
        ok(CraneRigDrive.apply(s, SLIDE, 64, 1) && s.target(2) == 5 && near(s.speed(2), 2.5), "1. slide +64 RPM: out to N at 2.5 blocks/s");
        CraneRigDrive.apply(s, HOIST, -32, 1);
        ok(s.target(3) == 16 && near(s.speed(3), 1.25), "1. hoist -32 RPM: pays out to 16 at 1.25 blocks/s");
        CraneRigDrive.apply(s, HOIST, 32, 1);
        ok(s.target(3) == 0, "1. hoist +32 RPM: hauls in (rope to 0)");
        CraneRigServo h = crane();
        CraneRigDrive.apply(h, LUFF, 16, 1);
        for (int t = 0; t < 7; t++) h.step();
        double v = h.value(1);
        ok(CraneRigDrive.apply(h, LUFF, 0, 1) && h.target(1) == v && v > 0 && v < 80, "1. 0 RPM: holds where it is (" + v + ")");
        // 2. slew direction: as a bearing on the same shaft, about the positive axis
        CraneRigServo r = crane();
        CraneRigDrive.apply(r, ROOT, 10, 1);
        double r0 = r.value(0); r.step();
        ok(r.value(0) > r0 && near(r.speed(0), 7.5) && r.target(0) - r.value(0) > 3000, "2. base facing a positive direction, +10 RPM: slew increases at 7.5 deg/s");
        CraneRigServo rn = crane();
        CraneRigDrive.apply(rn, ROOT, 10, -1);
        rn.step();
        ok(rn.value(0) < 0, "2. base facing down / north / west, +10 RPM: slew decreases (same turn as a bearing)");
        CraneRigServo rl = crane();
        rl.setLimits(0, -90, 90);
        CraneRigDrive.apply(rl, ROOT, 10, 1);
        boolean lim = rl.target(0) == 90;
        CraneRigDrive.apply(rl, ROOT, -10, 1);
        ok(lim && rl.target(0) == -90, "2. limited slew: toward its limits");
        // 3. caps and floor
        ok(CraneRigDrive.rate(LUFF, 256) == 30 && CraneRigDrive.rate(ROOT, -256) == 30 && CraneRigDrive.rate(SLIDE, 256) == 8
           && CraneRigDrive.rate(HOIST, 256) == 8 && near(CraneRigDrive.rate(ROOT, 32), 24) && near(CraneRigDrive.rate(LUFF, 1), 0.75),
           "3. caps: 30 deg/s (RIG-8: 1/8 of a bearing, a hand crank 24 deg/s, 1 RPM 0.75), 8 blocks/s");
        CraneRigServo g = crane();
        CraneRigDrive.apply(g, LUFF, 1, 1);
        ok(near(g.speed(1), 0.75), "3. luff at 1 RPM keeps 0.75 deg/s (floor 0.5)");
        CraneRigServo f = crane();
        CraneRigDrive.apply(f, SLIDE, 1, 1);
        ok(near(f.speed(2), 20.0 / 512.0), "3. slide at 1 RPM: 20/512 blocks/s, not lifted to 0.25 (" + f.speed(2) + ")");
        // 4. idempotent: the same speed changes nothing again, every kind
        int extra = 0;
        float[] rpms = {10, 16, 64, 32};
        for (int k = 0; k < 4; k++) {
            CraneRigServo q = crane();
            boolean first = CraneRigDrive.apply(q, k, rpms[k], 1);
            for (int t = 0; t < 100; t++) { q.step(); if (CraneRigDrive.apply(q, k, rpms[k], 1)) extra++; }
            if (!first) extra += 1000;
        }
        CraneRigServo z = crane();
        ok(!CraneRigDrive.apply(z, LUFF, 0, 1), "4. 0 RPM on a joint already holding: nothing to change");
        ok(extra == 0, "4. same speed for 100 ticks: only the first call changes anything, all four kinds (" + extra + ")");
        // 5. carried on: unlimited slew at the top rate (RIG-8: 30 deg/s) for 200 s
        CraneRigServo c = crane();
        double turned = 0; int renew = -1;
        for (int t = 0; t < 4000; t++) {
            if (CraneRigDrive.apply(c, ROOT, 40, 1)) renew++;
            double b = c.value(0); c.step(); turned += CraneRigMath.wrap(c.value(0) - b);
        }
        ok(Math.abs(turned - 6000) < 1e-6 && renew >= 1 && renew <= 6, "5. 200 s at 30 deg/s: 6000 deg without a stop, carried on " + renew + " times (" + turned + ")");
        // 6. pick
        ok(CraneRigDrive.pick(8, -16) == -16 && CraneRigDrive.pick(-16, 8) == -16 && CraneRigDrive.pick(16, -16) == 16
           && CraneRigDrive.pick(-16, 16) == 16 && CraneRigDrive.pick(0, 5) == 5 && CraneRigDrive.pick(-3, 0) == -3,
           "6. pick: larger |RPM|, equal |RPM| the positive one, order-free");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTATIONS = [
    ("hoist direction reversed", ("crane/rig/CraneRigDrive.java", "target = dir > 0 ? s.min(i) : s.max(i);", "target = dir > 0 ? s.max(i) : s.min(i);")),
    ("slew ignores the facing's sign", ("crane/rig/CraneRigDrive.java", "int d = dir * (axisSign < 0 ? -1 : 1);", "int d = dir;")),
    ("changed every time (not on a change)",
     ("crane/rig/CraneRigDrive.java", "boolean changed = false;\n\t\tif (s.speed(i) != speed) {", "boolean changed = true;\n\t\tif (s.speed(i) != speed) {")),
    ("slew never carried on",
     ("crane/rig/CraneRigDrive.java", "boolean ahead = d > 0 ? t - value >= RENEW_BELOW : value - t >= RENEW_BELOW;",
      "boolean ahead = s.speed(i) == s.clampSpeed(i, rate(kind, rpm)) && (d > 0 ? t >= value : t <= value);")),
    ("no cap", ("crane/rig/CraneRigDrive.java", "KineticDriveMath.blocksPerSecond(rpm, TelescopicBoomMath.MAX_SLEW)", "KineticDriveMath.blocksPerSecond(rpm, 1.0e9F)")),
    ("luff toward the wrong limit", ("crane/rig/CraneRigDrive.java", "target = dir > 0 ? s.max(i) : s.min(i);", "target = dir > 0 ? s.min(i) : s.max(i);")),
    ("pick takes the first", ("crane/rig/CraneRigDrive.java", "return aa > ab ? a : b;", "return a;")),
    ("turns not geared down (RIG-8)", ("crane/rig/CraneRigDrive.java", "KineticDriveMath.degPerSecond(rpm, Float.MAX_VALUE) * TURN_RATIO", "KineticDriveMath.degPerSecond(rpm, Float.MAX_VALUE)")),
    ("turns not capped at 30 (RIG-8)", ("crane/rig/CraneRigDrive.java", "Math.min(TURN_MAX, KineticDriveMath", "Math.min(1.0e9, KineticDriveMath")),
    ("unlimited slew re-targeted every call", ("crane/rig/CraneRigDrive.java", "target = ahead ? t : value + d * TURN_AHEAD;", "target = value + d * TURN_AHEAD;")),
    ("linear floor back to 0.25", ("crane/rig/CraneRigServo.java", ": clamp(s, LINEAR_SPEED_MIN, TelescopicBoomMath.MAX_SLEW);",
                                   ": clamp(s, TelescopicBoomMath.MIN_SLEW, TelescopicBoomMath.MAX_SLEW);")),
]


def run(srcs):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, text in srcs.items():
            p = t / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        h = t / "com/yourname/radaraddon/crane/rig/DriveHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.DriveHarness"],
                              capture_output=True, text=True, timeout=120).stdout


res = run(SRC)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines():
    if line.startswith("FAIL") or line.startswith("compile"):
        print("  harness", line)
check("HARNESS fails=0" in res, "harness on the real classes")
for name, (rel, old, new) in MUTATIONS:
    if SRC[rel].count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    mutated = dict(SRC)
    mutated[rel] = SRC[rel].replace(old, new, 1)
    out = run(mutated) or ""
    check("HARNESS fails=0" not in out and "compile:" not in out, f"mutation caught: {name}" + (" (compile error)" if "compile:" in out else ""))


# ---- source checks: the wiring (card section 4) ----
def body(src, sig):
    if sig not in src:
        return ""
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0]


BE = (J / "crane/rig/CraneBaseBlockEntity.java").read_text(encoding="utf-8")
DBE = (J / "crane/CraneDriveBlockEntity.java").read_text(encoding="utf-8")
DB = (J / "crane/CraneDriveBlock.java").read_text(encoding="utf-8")
tk = body(BE, "public void tick()")
dr = body(BE, "private void drive(CraneRigServo s)")
check("return KineticDriveMath.STRESS_IMPACT;" in body(BE, "public float calculateStressApplied()"), "crane base: 4 SU per RPM like a bearing")
check(tk.find("drive(s);") >= 0 and tk.find("drive(s);") < tk.find("s.step();") and "if (!client) {\n\t\t\tdrive(s);" in tk,
      "server: drive before the servos step")
check("if (changed) {\n\t\t\tcommanded(\"drive\");" in dr and "sendData" not in dr and "if (rpm != driveApplied[k] || rpm != 0.0F) {" in dr,
      "commands only when apply changed something; the drive path never calls sendData itself")
check("private final float[] driveSlot = new float[CraneRigDrive.SOURCES];" in BE and "driveSlot[k] = 0.0F;" in dr
      and "public static final int SOURCES = 4;" in SRC["crane/rig/CraneRigDrive.java"], "pending reports: 4 slots, cleared every tick")
check(BE.count("java.util.Arrays.fill(driveApplied, 0.0F);") == 2, "applied speeds cleared on assembly / disassembly")
# RIG-6 flips the wording only: the slew is still the base's own shaft (now on the bottom) picked with turret-channel drives
check("float shaft = k == CraneRigLayout.ROOT ? getSpeed() : faceRpm(k, front);" in dr and "CraneRigDrive.pick(shaft, driveSlot[k])" in dr,
      "slew: own (bottom) shaft and turret-channel drives")
check("Direction.AxisDirection.POSITIVE ? 1 : -1" in dr, "slew sign as a bearing (facing's axis direction)")
tel = DBE.split("float rpm = getSpeed();", 1)[1].split("\n\t}\n", 1)[0] if "float rpm = getSpeed();" in DBE else ""
check("tel.driveTurret(rpm);" in tel and "OrdinanceTelNestOps.driveChannel(tel.getMovedContraption(), ch, rpm);" in tel
      and "if (rpm == 0.0F && lastRpm == 0.0F) {" in tel and "CraneBase" not in tel, "drive block: the ordinance_tel path as it was")
dt = body(DBE, "public void tick()")
check("level.isLoaded(linked)" in dt and "base.reportDrive(rigKind(channel()), getSpeed());" in dt
      and dt.find("base.reportDrive(") < dt.find("float rpm = getSpeed();"), "drive block: crane base branch only reports, after an isLoaded guard")
check("return be instanceof OrdinanceTelBlockEntity || be instanceof CraneBaseBlockEntity;" in DBE
      and "if (isTarget(level.getBlockEntity(n))) {" in DBE, "drive block finds an ordinance_tel or a crane base")
check("!(next instanceof com.yourname.radaraddon.crane.rig.CraneBaseBlock)" in body(DB, "public boolean hasShaftTowards("),
      "drive block never puts its shaft into a crane base (review 1)")
rd = body(BE, "protected void read(CompoundTag compound, boolean clientPacket)")
check(rd != "" and "getSpeed" not in rd and "if (level == null || level.isClientSide()) {" in body(DBE, "public void tick()")
      and tk.count("drive(s);") == 1, "client: no shaft speed read (drive only in the server branch, drive blocks server-only)")
ALL = "".join(SRC.values()) + BE + DBE + DB
check("SimpleChannel" not in ALL and "PacketDistributor" not in ALL and "net.minecraft.client" not in BE + DBE + DB + SRC["crane/rig/CraneRigDrive.java"],
      "no new packet; common classes carry no client classes")
check("import net.minecraft" not in SRC["crane/rig/CraneRigDrive.java"], "CraneRigDrive is pure")
print(f"test_crane_rig_drive: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
