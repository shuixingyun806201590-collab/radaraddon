#!/usr/bin/env python3
"""RIG-P (PL-013 flat crane): source checks of the [crane-rig] probe lines of RIG-1..5 - every probe point in place,
rate limits, the switch checked before a line is built, probe methods only read and log (checked, and the check itself
proven on a mutated copy), pure classes free of logging, no probes in the turret branches. RIG-P card section 4.
"""
import re
import sys
from pathlib import Path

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


def read(rel):
    return (J / rel).read_text(encoding="utf-8")


def body(src, sig):
    if sig not in src:
        return ""
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0]


LOGC = read("crane/rig/CraneRigProbeLog.java")
ASM = read("crane/rig/CraneRigAssembler.java")
BE = read("crane/rig/CraneBaseBlockEntity.java")
PART = read("crane/rig/CranePartEntity.java")
LIFT = read("crane/rig/CraneRigLift.java")
DRV = read("crane/CraneDriveBlockEntity.java")
REN = read("client/CraneRigRenderer.java")
CMD = read("crane/rig/CraneRigCommands.java")
SPIKE = read("crane/rig/CraneRigSpike.java")
ROPE = read("crane/CraneRopeOps.java")
OLDLIFT = read("crane/CraneLiftOps.java")

# ---- 1. every probe point, with its topic ----
for topic in ("assemble", "disassemble", "claim", "joints", "resync", "drive", "stall", "clear", "rope", "lift", "render"):
    check(f'"{topic}"' in LOGC + BE + LIFT + REN, f"1. topic {topic}")
check("CraneRigProbeLog.assembled(" in body(ASM, "public static Outcome assemble(") and "CraneRigProbeLog.assembleFailed(" in ASM
      and "LOG.info" not in ASM, "1. assemble: success and failure lines; the old info line moved into the probe class (review 6)")
check("CraneRigProbeLog.disassembled(" in body(ASM, "public static Outcome disassemble("), "1. disassemble: present / missing / lost / anchors, refusals too")
check("CraneRigProbeLog.claimed(" in PART and "CraneRigProbeLog.orphan(" in PART and "private boolean claimLogged;" in PART,
      "1. claim: first claim per part per session (a field), orphan")
cm = body(BE, "private void commanded(String source)")
check("CraneRigProbeLog.joints(worldPosition, source, s);" in cm and BE.count("commanded(\"") >= 6
      and 'CraneRigProbeLog.joints(worldPosition, "moving", s);' in BE and 'CraneRigProbeLog.joints(worldPosition, "stopped", s);' in BE,
      "1. joints: every commanded(source) one line of all joints; while moving and on stop")
rd = body(BE, "protected void read(CompoundTag compound, boolean clientPacket)")
check("int mask = mine.resync(got, false);" in rd and "CraneRigProbeLog.resync(worldPosition, mask, clientWas, mine, resyncSkipped);" in rd
      and "CraneRigProbeLog.heartbeat(" in BE, "1. client: re-snaps from the bit mask, heartbeat hold / resume")
check("CraneRigProbeLog.drive(worldPosition, k, driveApplied[k], rpm" in body(BE, "private void drive(CraneRigServo s)")
      and "CraneRigProbeLog.driveLink(" in DRV and "CraneRigProbeLog.driveStress(" in DRV, "1. drive: source speed changes, drive block link and stress")
check("CraneRigProbeLog.stall(" in BE and "CraneRigProbeLog.clear(" in BE, "1. stall / clear")
check('CraneRigProbeLog.line("rope", worldPosition' in BE and 'CraneRigProbeLog.line("lift", base.getBlockPos()' in LIFT
      and "CraneRigProbeLog.takeUp(" in LIFT, "1. rope and lift lines, take-up start / stop")
check('CraneRigProbeLog.line("render", part.owner()' in REN and "LOGGED.add(part.getId())" in REN
      and "ClientPlayerNetworkEvent.LoggingOut" in REN and "LevelEvent.Unload" in REN, "1. render: once per part, cleared on logout / unload")

# ---- 2. rate limits ----
check('!"lift".equals(source) || gt - jointsLogTick >= CraneRigProbeLog.PERIOD_TICKS' in cm, "2. take-up syncs: joints line limited to 40 ticks")
check("if (moving && ++syncAge >= SYNC_TICKS) {" in BE and BE.find('CraneRigProbeLog.joints(worldPosition, "moving", s);') > BE.find("if (moving && ++syncAge >= SYNC_TICKS) {"),
      "2. moving line only with the 40-tick sync")
check("gt - resyncLogTick >= CraneRigProbeLog.RESYNC_TICKS" in rd and "resyncSkipped++;" in rd and "RESYNC_TICKS = 40L" in LOGC,
      "2. client re-snap lines 2 s per base, the rest counted")
check("gt - stallLogTick[i] >= CraneRigProbeLog.JOINT_TICKS" in BE and "JOINT_TICKS = 40L" in LOGC, "2. stall lines 2 s per joint")
check("boolean probe = CraneRigProbeLog.on() && (gt + hook.getId()) % CraneLiftOps.PROBE_TICKS == 0L;" in LIFT, "2. lift line every 40 ticks per hook")

# ---- 3. the switch before a line is built ----
calls = 0
unguarded = []
for name, src in (("ASM", ASM), ("BE", BE), ("PART", PART), ("LIFT", LIFT), ("DRV", DRV), ("REN", REN)):
    for m in re.finditer(r"CraneRigProbeLog\.(assembled|assembleFailed|disassembled|claimed|orphan|joints|resync|heartbeat|drive|"
                         r"driveLink|driveStress|stall|clear|takeUp|line)\(", src):
        calls += 1
        before = src[max(0, m.start() - 420):m.start()]
        in_lift_probe = name == "LIFT" and src.rfind("private static void probe(", 0, m.start()) > src.rfind("\n\t}\n", 0, m.start())
        if "CraneRigProbeLog.on()" not in before and "if (probe)" not in before and not in_lift_probe:
            unguarded.append(f"{name}:{src[:m.start()].count(chr(10)) + 1}")
check(LIFT.count("probe(base, row, hook,") == 1 and "if (probe) {\n\t\t\t\tprobe(base, row, hook," in LIFT,
      "3. the lift probe method is only called behind the switch and its 40-tick gate")
check(calls >= 18 and not unguarded, f"3. every probe call behind the switch ({calls} calls, unguarded {unguarded})")
check("CraneRigProbeLog.reset();" in SPIKE and 'on = true;' in body(LOGC, "static void reset()"), "3. switch back on and warnings forgotten on server stop")
check("CraneRigCommands.probeNode()" in SPIKE and "CraneRigProbeLog.setOn(on);" in CMD, "3. /radar_crane_rig probe on|off")

# ---- 4. probe methods only read and log ----
BAD = [r"\bset[A-Z]\w*\(", r"\.put\(", r"sendData", r"commanded", r"setChanged", r"entityData\.set"]


def mutators(src):
    out = []
    for m in re.finditer(r"\n\tpublic static void (\w+)\(", src):
        name = m.group(1)
        if name in ("setOn", "warnOnce"):
            continue
        b = src[m.end():].split("\n\t}\n", 1)[0]
        for pat in BAD:
            if re.search(pat, b):
                out.append(f"{name}:{pat}")
    return out


check(not mutators(LOGC), f"4. probe methods only read their arguments and log ({mutators(LOGC)})")
mutated = LOGC.replace("StringBuilder sb = new StringBuilder(source).append(':');",
                       "StringBuilder sb = new StringBuilder(source).append(':');\n\t\ts.setTarget(0, 1.0);", 1)
check(mutated != LOGC and mutators(mutated), "4. the check catches a probe that commands a joint (mutated copy)")
check("warnOnce(\"probe line \" + topic, t);" in body(LOGC, "public static void line("), "5. a probe's own failure is logged once, never thrown")
check('CraneRigProbeLog.warnOnce("crane rig lift", t);' in BE, "5. the lift tick's failure logged once")

# ---- pure classes free of logging; info lines only in the probe class ----
for rel in ("crane/rig/CraneRigServo.java", "crane/rig/CraneRigKinematics.java", "crane/rig/CraneRigDrive.java",
            "crane/rig/CraneRigProbeMath.java", "crane/rig/CraneRigLayout.java", "crane/rig/CraneRigMath.java"):
    src = read(rel)
    check("Log" not in src and "slf4j" not in src and "import net.minecraft" not in src, f"pure: {rel} has no logging (review 1)")
infos = [p.name for p in (J / "crane/rig").glob("*.java") if "LOG.info" in p.read_text(encoding="utf-8")]
check(sorted(infos) == ["CraneRigProbeLog.java", "CraneRigSpike.java"], f"info lines only in the probe class (and the RIG-0 spike) {infos}")

# ---- no probes in the turret branches ----
tel = DRV.split("float rpm = getSpeed();", 1)[1].split("\n\t}\n", 1)[0]
check("CraneRigProbeLog" not in tel and "CraneRigProbeLog" not in ROPE and "CraneRigProbeLog" not in OLDLIFT,
      "no probe in the ordinance_tel branches of the drive block, rope ops, LIFT ops (review 5)")
check("net.minecraft.client" not in LOGC, "the probe class carries no client classes")
print(f"test_crane_rig_probes: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
