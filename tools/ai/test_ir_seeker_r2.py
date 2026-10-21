#!/usr/bin/env python3
"""IR-R2: pre-launch rack seeker (real IrRackJudge / IrSeekerLogic / IrCue / IrSeekerSpec against stubs) + wiring guards."""
import pathlib, subprocess, sys, tempfile, shutil

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
IR = SRC / "guidance/ir"
AAM = SRC / "guidance/aam"
STUBS = {
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public class Vec3 { public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);} public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);} public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double dot(Vec3 o){return x*o.x+y*o.y+z*o.z;} public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
 public Vec3 normalize(){double l=length();return l<1e-4?ZERO:new Vec3(x/l,y/l,z/l);} public double distanceTo(Vec3 o){return subtract(o).length();} }
""",
    "net/minecraft/nbt/CompoundTag.java": """package net.minecraft.nbt;
import java.util.*;
public class CompoundTag { private final Map<String,Object> m=new HashMap<>();
 public void putInt(String k,int v){m.put(k,v);} public void putLong(String k,long v){m.put(k,v);} public void putDouble(String k,double v){m.put(k,v);}
 public void putUUID(String k,UUID v){m.put(k,v);} public boolean contains(String k){return m.containsKey(k);} public boolean hasUUID(String k){return m.get(k) instanceof UUID;}
 public int getInt(String k){Object o=m.get(k);return o instanceof Integer i?i:0;} public long getLong(String k){Object o=m.get(k);return o instanceof Long l?l:0L;}
 public double getDouble(String k){Object o=m.get(k);return o instanceof Double d?d:0.0;} public UUID getUUID(String k){return (UUID)m.get(k);} }
""",
    "com/yourname/radaraddon/guidance/aam/AamKind.java": """package com.yourname.radaraddon.guidance.aam;
public enum AamKind { NONE, IR_FOX2, AA_IR_RADAR, VLS_SAM, SARH_FOX1, ARH_FOX3_MED, ARH_FOX3_FAR }
""",
}
FAILS = []


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        FAILS.append(what)


def main():
    tmp = pathlib.Path(tempfile.mkdtemp(prefix="irs2-"))
    try:
        stub_files = []
        for rel, body in STUBS.items():
            p = tmp / "stubs" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding="utf-8")
            stub_files.append(str(p))
        files = [str(IR / n) for n in ("IrSeekerLogic.java", "IrSignature.java", "IrSeekerSpec.java", "IrHeatSource.java",
                                       "IrSeekerState.java", "IrSeekerStep.java", "IrRackJudge.java", "IrRackSeekerState.java",
                                       "IrRackView.java", "IrCue.java")]
        files += [str(AAM / "IrCaptureRules.java"), str(AAM / "IrCaptureDetail.java")]
        files += stub_files + [str(ROOT / "tools/ai/ir-tests/IrRackChecks.java")]
        r = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stdout + r.stderr)
            check(False, "rack seeker classes compile")
            return 1
        r = subprocess.run(["java", "-cp", str(tmp / "out"), "IrRackChecks"], capture_output=True, text=True)
        print(r.stdout.strip())
        check(r.returncode == 0, "rack seeker behaviour checks")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    def read(rel):
        return (SRC / rel).read_text(encoding="utf-8")

    svc = read("guidance/aam/IrLaunchCueService.java")
    check("IrRackSeeker.observe" in svc and "pickBoresight" not in svc and "IrHeatIndex.heatOfShip" not in svc,
          "launch capture goes through the rack heat seeker, no ship-only pick")
    check("Radar lock = pointing cue only." in svc, "radar lock only points the rack seeker")
    client = read("client/hmd/AamWarmupClient.java")
    check("pickIrShip" not in client and "heatOfShip" not in client, "client no longer scans ships for heat (shared memo bug)")
    check("NOTE_BLOCK_DIDGERIDOO" in client and "NOTE_BLOCK_BIT" in client and "seekAxis" in client,
          "HUD: growl, lock tone and a seeker circle on the server axis")
    hud = read("network/SetHudCuesPacket.java")
    check("new IrSeekerHudPacket(" in hud and "(level.getGameTime() & 1L) == 0L" in hud, "seeker state sent to the operator at ~10 Hz")
    ext = read("network/ExtNetwork.java")
    check(int(__import__("re").search(r'PROTOCOL = "(\d+)"', ext).group(1)) >= 3 and "IrSeekerHudPacket.class" in ext, "ext channel protocol >= 3 registers the seeker packet")
    check(int(__import__("re").search(r'PROTOCOL_VERSION = "(\d+)"', read("network/RadarAddonNetwork.java")).group(1)) >= 361, "main protocol bumped to 361 (observe semantics changed)")
    man = read("bread/cannon/ManpadsLauncherOps.java")
    check("IrRackSeeker.observe" in man and "findAirTarget" not in man and "RADAR_LOCKON" not in man and "GLOWING" not in man,
          "MANPADS locks by heat through the seeker; no target glow / lock-on effect (IR is passive)")
    flight = read("guidance/ir/IrSeekerFlight.java")
    check("k==AamKind.AA_IR_RADAR" in flight and "radarMidcourse" in flight, "dual-mode missiles fly the IR seeker with a radar midcourse cue")
    check("IrScanBudget.tryAcquire(l)" in flight and "IrScanBudget.due(now,m.getUUID(),STEP_TICKS)" in flight, "in-flight scans budgeted and staggered")
    check("IrScanBudget.tryAcquire(l)" in read("guidance/ir/IrRackSeeker.java"), "pre-launch scans share the budget")
    scan = read("guidance/ir/IrSceneScan.java")
    check("IrSceneShips.get(l)" in scan and "queryAround" not in scan, "one shared ship snapshot per tick instead of per-scan query+sort")
    aam = read("guidance/aam/AamSeekerLogic.java")
    check("isIr()" not in aam and "SUN_SEDUCE_CHANCE" not in aam, "dead IR branches removed from the radar seeker")
    check("flareSeduceChance" not in read("guidance/aam/AamProfile.java"), "unused flareSeduceChance removed")
    anti = read("bread/procedures/AntiairmissiletrailProcedure.java")
    check("findChannelTarget" not in anti and "IrSeekerFlight.tick(irLevel, missile)" in anti, "ship AA trail: legacy channel/heat/UUID path removed")
    for gone in ("IrCueClock", "IrCueKey", "IrLockEpoch", "IrCaptureView"):
        check(not (AAM / (gone + ".java")).exists(), gone + " removed")
    bind = read("airborne/PendingPgBind.java")
    check("com.yourname.radaraddon.guidance.ir.IrCue cue)" in bind and "public static void begin(@Nullable Vec3 gpsAim, long sid, long shot) {" in bind,
          "PendingPgBind: IR cue overload added, old signatures kept")
    print(("FAIL %d" % len(FAILS)) if FAILS else "PASS ir seeker r2")
    return 1 if FAILS else 0


if __name__ == "__main__":
    sys.exit(main())
