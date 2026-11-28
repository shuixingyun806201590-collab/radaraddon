#!/usr/bin/env python3
"""Bomb flight by drag class (user 10-23: "所有炸弹都走空气动力学，不用原版物理；分高阻/低阻/普通即可"; can bombs be tossed?).

Compiles the real BombDrag + BombBallistics (no game types) and checks: terminal speeds per class, that a 30 degree
toss now carries much further than a level release (the old arrow model is the positive control: there a toss fell
short of a level drop), that the high-drag class falls short and steep, that guided steering turns the flight at most
the fin limit without adding speed, and that the impact predictor matches the tick integration. Static checks cover
the hooks in every bomb entity, the release speed cap and the AI drop predictor.
"""
import math
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(ok, name):
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        FAILS.append(name)


HARNESS = r"""
package com.yourname.radaraddon.munition;
public class BallisticsHarness {
  static double range(BombDrag d, double speedMs, double deg){
    double s=speedMs/20, r=Math.toRadians(deg);
    double[] hit=BombBallistics.impact(0,563,0,s*Math.cos(r),s*Math.sin(r),0,63,d.k0,4000);
    return hit==null?Double.NaN:hit[0];
  }
  public static void main(String[] a){
    for(BombDrag d:BombDrag.values()){
      double[] v={0,0,0}; for(int i=0;i<6000;i++){ BombBallistics.step(v,63,d.k0); }
      System.out.printf("VT_%s %.1f%n", d.name(), -v[1]*20);
      System.out.printf("LEVEL_%s %.0f%nTOSS_%s %.0f%n", d.name(), range(d,250,0), d.name(), range(d,250,30));
      double[] w={12.5,0,0}; double y=563; int t=0; while(y+w[1]>63&&t<4000){ y+=w[1]; BombBallistics.step(w,y,d.k0); t++; }
      System.out.printf("DIVE_%s %.1f%nFALL_%s %d%n", d.name(), Math.toDegrees(Math.atan2(-w[1], w[0])), d.name(), t);
    }
    // steering: LOW bomb at 250 m/s asks for a 90 degree turn
    double[] cur={12.5,0,0}, want={0,0,3}, out=new double[3];
    BombBallistics.steer(cur,want,63,BombDrag.LOW.k0,out);
    double turned=Math.toDegrees(Math.acos(out[0]/Math.sqrt(out[0]*out[0]+out[1]*out[1]+out[2]*out[2])));
    System.out.printf("TURN %.3f%nMAXTURN %.3f%nSPEED_AFTER %.4f%n", turned, Math.toDegrees(BombBallistics.maxTurn(12.5,63,BombDrag.LOW.k0)), Math.sqrt(out[0]*out[0]+out[1]*out[1]+out[2]*out[2]));
    // small correction inside the limit is taken in full
    double[] w2={12.5,0,0.02}; BombBallistics.steer(cur,w2,63,BombDrag.LOW.k0,out);
    System.out.printf("SMALL %.7f%n", out[2]/12.5 - 0.02/Math.sqrt(12.5*12.5+0.0004));
    // predictor vs the server's own loop
    double x=0,y=400,z=0; double[] v={10,2,1}; int t=0;
    while(t<4000){ double ny=y+v[1]; if(ny<=63){ x+=v[0]*((63-y)/v[1]); break; } x+=v[0]; y=ny; z+=v[2]; BombBallistics.step(v,y,BombDrag.NORMAL.k0); t++; }
    double[] hit=BombBallistics.impact(0,400,0,10,2,1,63,BombDrag.NORMAL.k0,4000);
    System.out.printf("PRED_DX %.3f%n", Math.abs(hit[0]-x));
    System.out.printf("THIN %.3f%n", BombBallistics.density(63+2300));
  }
}
"""


def arrow_range(deg, speed=250.0):
    vx, vy = speed / 20 * math.cos(math.radians(deg)), speed / 20 * math.sin(math.radians(deg))
    x, y = 0.0, 563.0
    for _ in range(4000):
        if y + vy <= 63:
            return x + vx * max(0.0, min(1.0, (63 - y) / vy))
        x += vx; y += vy; vx *= 0.99; vy *= 0.99; vy -= 0.05
    return float("nan")


def main():
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        check(False, "javac/java available")
        return 1
    with tempfile.TemporaryDirectory() as tmp:
        src = pathlib.Path(tmp) / "src/com/yourname/radaraddon/munition"
        out = pathlib.Path(tmp) / "out"
        src.mkdir(parents=True)
        for n in ("BombDrag", "BombBallistics"):
            shutil.copy2(SRC / "munition" / (n + ".java"), src / (n + ".java"))
        (src / "BallisticsHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), *map(str, src.glob("*.java"))], capture_output=True, text=True)
        check(r.returncode == 0, "BombDrag + BombBallistics compile on their own (no game classes)" + ("" if r.returncode == 0 else ": " + r.stderr[-1500:]))
        if r.returncode != 0:
            return 1
        r = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.munition.BallisticsHarness"], capture_output=True, text=True, timeout=60)
        txt = r.stdout
        print(txt)
        val = lambda k: float(re.search(k + r" (-?[\d.]+)", txt).group(1))
    check(abs(val("VT_LOW") - 160) < 1 and abs(val("VT_NORMAL") - 115) < 1 and abs(val("VT_HIGH") - 35) < 1,
          "terminal speeds at sea level: 0.1.5 low ~160, normal ~115, high ~35 m/s")
    old_level, old_toss = arrow_range(0), arrow_range(30)
    print(f"old arrow model: level {old_level:.0f} toss {old_toss:.0f}")
    check(old_toss <= old_level * 1.05, "positive control: with the old arrow physics a 30 degree toss carried no further than a level drop")
    check(val("TOSS_LOW") > 1.5 * val("LEVEL_LOW") and 3200 < val("TOSS_LOW") < 3400, "low drag: a 30 degree toss at 250 m/s from 500 m carries 3.2-3.4 km with 0.1.5 drag, farther than level")
    check(val("TOSS_NORMAL") > 1.3 * val("LEVEL_NORMAL") and 2300 < val("TOSS_NORMAL") < 2500, "normal drag: tossing still pays")
    check(val("LEVEL_HIGH") < 0.8 * val("LEVEL_LOW") and val("DIVE_HIGH") > val("DIVE_LOW") + 15 and val("FALL_HIGH") > val("FALL_LOW"),
          "high drag (retarded) lands short, steeper and later than a low-drag bomb from the same release")
    check(abs(val("TURN") - val("MAXTURN")) < 1e-3 and 0 < val("MAXTURN") < 3 and abs(val("SPEED_AFTER") - 12.5) < 1e-6,
          "guided: a 90 degree demand turns only the fin limit per tick and adds no speed (JDAM guidance used to set 3 blocks/tick)")
    check(abs(val("SMALL")) < 1e-6, "guided: a correction inside the limit is flown in full")
    check(val("PRED_DX") < 1e-6, "impact predictor = the server's tick integration")
    check(abs(val("THIN") - math.exp(-1)) < 1e-3, "air thins with height like the flight kernel (scale 2300 blocks above y 63)")

    rd = lambda rel: (SRC / rel).read_text(encoding="utf-8")
    bombs = ["bread/entity/Jdam1tansheEntity", "bread/entity/Jdam2TansheEntity", "bread/entity/EarthpenetratorbombtansheEntity",
             "bread/entity/NuclearbombtansheEntity", "bread/entity/HighresistancebombtansheEntity", "bread/entity/BombtansheEntity",
             "bread/entity/MediumBombtansheEntity", "bread/entity/LittlebombEntity", "bread/entity/Littlebomb2Entity",
             "bread/entity/ClusterbombtansheEntity", "bread/entity/FireBombtansheEntity", "bread/entity/GasbombtansheEntity",
             "minefield/MineDispenserTansheEntity", "munitions/heavy/HeavyBombEntity"]
    for b in bombs:
        s = rd(b + ".java")
        ok = re.search(r"BombAero\.before\(this\);\s*super\.tick\(\);\s*com\.yourname\.radaraddon\.munition\.BombAero\.after\(this, this\.inGround\);", s) is not None
        rt = s.find("MunitionRuntime.entityTick(this)")
        check(ok and (rt < 0 or rt < s.find("BombAero.before(this)")), f"{b.split('/')[-1]}: flight step wraps super.tick(), after the munition runtime's own early return")
    aero = rd("munition/BombAero.java")
    for b in bombs:
        check(b.split("/")[-1] in aero, f"{b.split('/')[-1]} has a drag class")
    check("near(v.y, ey - VANILLA_GRAVITY) || near(v.y, ey)" in aero and "a.isInWater()" in aero,
          "only a plain free-flight tick is replaced (a hit, water, penetration or launch no-clip keeps what the tick did)")
    check("Glidebomb" not in aero and "PbkBomb" not in aero, "glide bomb (wings) and PBK bomb (own flight) stay on their own models")
    check("immediatesourceentity.getDeltaMovement().x() * 0.95" not in rd("bread/procedures/HighresistancebombtrailProcedure.java"),
          "high-drag bomb no longer shaves 5 % horizontal speed per tick on top")
    drop = rd("BombDropSafe.java")
    release = rd("munition/BombReleaseKinematics.java")
    check("SPEED_CAP = 64.0" in release and "BombReleaseKinematics.SPEED_CAP" in drop
          and "double cap = RELEASE_SPEED_CAP;" in drop, "release and prediction share a cap above the 1000 m/s carrier case")
    ds = rd("deadlystrike/DsLittleBombBallistics.java")
    check("BombBallistics.impact(x, y, z, vx, vy, vz, ty, DRAG.k0, MAX_TICKS)" in ds and "AIR_DRAG" not in ds and "VEL_CAP = com.yourname.radaraddon.BombDropSafe.RELEASE_SPEED_CAP" in ds,
          "AI bomb release predictor uses the same flight and cap")
    for n in ("BombDrag", "BombBallistics", "BombAero"):
        check(re.search(r"^public (final class|enum) " + n + r"\b", rd("munition/" + n + ".java"), re.M) is not None, f"{n} is top-level")
    return 1 if FAILS else 0


if __name__ == "__main__":
    rc = main()
    print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
    sys.exit(rc)
