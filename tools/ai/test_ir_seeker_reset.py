#!/usr/bin/env python3
"""IR-R1: run the real IR seeker classes against a Vec3 stub, plus wiring guards."""
import pathlib, subprocess, sys, tempfile, shutil

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
IR = SRC / "guidance/ir"
VEC3 = """package net.minecraft.world.phys;
public class Vec3 { public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);} public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);} public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double dot(Vec3 o){return x*o.x+y*o.y+z*o.z;} public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
 public Vec3 normalize(){double l=length();return l<1e-4?ZERO:new Vec3(x/l,y/l,z/l);} public double distanceTo(Vec3 o){return subtract(o).length();} }
"""
FAILS = []

def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        FAILS.append(what)

def main():
    tmp = pathlib.Path(tempfile.mkdtemp(prefix="irs-"))
    try:
        (tmp / "net/minecraft/world/phys").mkdir(parents=True)
        (tmp / "net/minecraft/world/phys/Vec3.java").write_text(VEC3)
        # IR-R2: IrSeekerSpec picks the dual-mode seeker by AamKind
        (tmp / "com/yourname/radaraddon/guidance/aam").mkdir(parents=True)
        (tmp / "com/yourname/radaraddon/guidance/aam/AamKind.java").write_text(
            "package com.yourname.radaraddon.guidance.aam; public enum AamKind { NONE, IR_FOX2, AA_IR_RADAR, VLS_SAM, SARH_FOX1, ARH_FOX3_MED, ARH_FOX3_FAR }")
        files = [str(IR / n) for n in ("IrSeekerLogic.java", "IrSignature.java", "IrSeekerSpec.java", "IrHeatSource.java", "IrSeekerState.java", "IrSeekerStep.java")]
        files += [str(tmp / "net/minecraft/world/phys/Vec3.java"), str(tmp / "com/yourname/radaraddon/guidance/aam/AamKind.java"),
                  str(ROOT / "tools/ai/ir-tests/IrSeekerChecks.java")]
        r = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stdout + r.stderr); check(False, "seeker classes compile"); return 1
        r = subprocess.run(["java", "-cp", str(tmp / "out"), "IrSeekerChecks"], capture_output=True, text=True)
        print(r.stdout.strip())
        check(r.returncode == 0, "seeker behaviour checks")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    mgs = (SRC / "MissileGuidanceSystem.java").read_text(encoding="utf-8")
    check("queueLaunchInertia(entity); // 冷发射继承载机速度" in mgs and "IrSeekerFlight.cue(entity, shipId);" in mgs, "MGS.register hands pure IR to the seeker as a cue, not a radar track")
    check("boolean aiLock" not in mgs, "AI IR missiles no longer ignore LOST")
    check("IrSeekerFlight.tick(sl, immediatesourceentity)" in (SRC / "bread/procedures/CloseMissile1trailProcedure.java").read_text(encoding="utf-8")
          and "LOCKON_2" not in (SRC / "bread/procedures/CloseMissile1trailProcedure.java").read_text(encoding="utf-8"), "close missile trail: seeker only, no living-target lock/warning")
    check("IrSeekerFlight.tick(irLevel, missile)" in (SRC / "bread/procedures/AntiairmissiletrailProcedure.java").read_text(encoding="utf-8"), "ship AA / MANPADS IR go through the seeker")
    check("IrSeekerFlight.owns(missile)) return; // 红外导引头不吃目标坐标" in (SRC / "ServerEvents.java").read_text(encoding="utf-8"), "ServerEvents stops writing aim coordinates for IR")
    check("!com.yourname.radaraddon.guidance.ir.IrSeekerFlight.owns(e)" in (SRC / "campaign/CampaignCombat.java").read_text(encoding="utf-8"), "campaign no longer converts IR missiles into radar-style logical shots")
    asl = (SRC / "guidance/aam/AamSeekerLogic.java").read_text(encoding="utf-8")
    check("flareBeatsShip" not in asl and "radaraddon_ir_block" not in asl, "old deterministic FOX2 flare rule and MANPADS block counter removed")
    check('"maxThrust"' not in (SRC / "guidance/aam/IrHeatIndex.java").read_text(encoding="utf-8"), "idle engines no longer read as full thrust")
    check("IrLaunchCueService.evaluateAutonomous(sl, rackPos" in (SRC / "network/FcrWeaponActionPacket.java").read_text(encoding="utf-8"), "ship fire-control IR launch no longer stuck in warmup (FC-1: body moved into FcrWeaponActionPacket.fire)")
    check("foxNearPassed" in (SRC / "ai/FighterAirPilot.java").read_text(encoding="utf-8"), "AI near FOX2 roll survives the capture warmup")
    check("NBT_CUE_SHIP) == shipId" in (SRC / "airborne/PendingPgBind.java").read_text(encoding="utf-8"), "HUD handoff accepts the seeker cue")
    print(("FAIL %d" % len(FAILS)) if FAILS else "PASS ir seeker reset")
    return 1 if FAILS else 0

if __name__ == "__main__":
    sys.exit(main())
