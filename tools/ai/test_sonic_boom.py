#!/usr/bin/env python3
"""Sonic boom redo (user 10-23: "你来重置"): the boom is the Mach cone sweeping the listener, not the moment of Mach 1.

Compiles the real SonicBoomTrack (no game types) and flies scripted paths past a listener at 20 Hz:
- supersonic level pass (Mach 1.5, 300 m up): exactly one boom, when the cone reaches the listener
  (aircraft h*sqrt(M^2-1) past overhead), and the listener hears it after the aircraft has passed;
- subsonic pass: no boom;
- three supersonic passes back and forth at constant speed: three booms (the old rule, which boomed only when the
  speed crossed 340 m/s, gave none: positive control);
- accelerating through Mach 1 while flying away from the listener: no boom (the old rule boomed);
- a missile passing at Mach 2.5 cracks; loudness falls with distance and rises with size; vapour only near Mach 1.
Static checks cover the client wiring and the removal of the server afterburner boom.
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
package com.yourname.radaraddon.client;
public class BoomHarness {
  interface Path { double[] at(double t); }
  static java.util.List<double[]> fly(Path p, double t0, double t1, double[] obs, double c, double len){
    SonicBoomTrack tr=new SonicBoomTrack(); tr.length=len; java.util.List<double[]> out=new java.util.ArrayList<>();
    double prev=t0;
    for(double t=t0;t<=t1+1e-9;t+=0.05){ double[] q=p.at(t); tr.add(t,q[0],q[1],q[2]); double[] b=tr.boom(obs[0],obs[1],obs[2],prev,t,c); if(b!=null){ out.add(new double[]{t,b[0],b[1],b[2],b[3]}); } prev=t; }
    return out;
  }
  public static void main(String[] a){
    double c=340, h=300, M=1.5, v=M*c; double[] obs={0,0,0};
    var r=fly(t->new double[]{-6000+v*t,h,0},0,24,obs,c,15);
    System.out.println("PASS_N "+r.size());
    if(!r.isEmpty()){ double[] b=r.get(0); double heardAt=b[0]; double xPlane=-6000+v*heardAt;
      System.out.printf("PASS_HEARD %.2f%nPASS_PLANEX %.1f%nPASS_EXPECTX %.1f%nPASS_MACH %.2f%n",heardAt,xPlane,h*Math.sqrt(M*M-1),b[3]); }
    var s=fly(t->new double[]{-6000+0.9*c*t,h,0},0,40,obs,c,15);
    System.out.println("SUB_N "+s.size());
    // three passes: 0..24 east, 24..48 west, 48..72 east, constant Mach 1.5 (turn instantly at the ends, 6 km out)
    var p=fly(t->{ double leg=Math.floor(t/24), u=t-leg*24; double x=((int)leg%2==0)?-6000+v*u:-6000+v*24-v*u; return new double[]{x,h,0}; },0,71.9,obs,c,15);
    System.out.println("PASSES_N "+p.size());
    // accelerating through Mach 1 while flying away (listener 500 m behind the start)
    var away=fly(t->{ double x=500+300*t+0.5*12*t*t; return new double[]{x,h,0}; },0,15,obs,c,15);
    System.out.println("AWAY_N "+away.size());
    // missile at Mach 2.5, 40 m to the side, 20 m up
    var m=fly(t->new double[]{-3000+2.5*c*t,20,40},0,8,obs,c,5);
    System.out.println("MISSILE_N "+m.size());
    var close=fly(t->new double[]{-3000+2.5*c*t,3,4},0,8,obs,c,5);
    System.out.println("CLOSE_N "+close.size());
    System.out.printf("LOUD_100 %.3f%nLOUD_1000 %.3f%nLOUD_BIG %.3f%nLOUD_SUB %.3f%n",
      SonicBoomTrack.loudness(1.4,15,100),SonicBoomTrack.loudness(1.4,15,1000),SonicBoomTrack.loudness(1.4,60,1000),SonicBoomTrack.loudness(0.95,15,100));
    System.out.printf("VAP_085 %.2f%nVAP_099 %.2f%nVAP_120 %.2f%nVAP_HIGH %.2f%nVAP_DRY %.2f%n",
      SonicBoomTrack.vapour(0.85,1,0),SonicBoomTrack.vapour(0.99,1,0),SonicBoomTrack.vapour(1.2,1,0),SonicBoomTrack.vapour(0.99,1,4000),SonicBoomTrack.vapour(0.99,0.55,0));
  }
}
"""


def old_rule(speeds, trig=340.0, reset=300.0, hold=100):
    """The old client rule: boom when the speed crosses trig upward, re-armed after `hold` ticks below reset."""
    armed, below, booms, last = None, 0, 0, None
    for s in speeds:
        if last is None:
            armed = s < trig
        else:
            if s < reset:
                below += 1
                if below >= hold:
                    armed = True
            else:
                below = 0
            if armed and last < trig <= s:
                booms += 1
                armed = False
                below = 0
        last = s
    return booms


def main():
    v = 1.5 * 340
    check(old_rule([v] * 1440) == 0, "positive control: the old rule never booms for a constant-speed supersonic flyby")
    check(old_rule([300 + 12 * t / 20 for t in range(300)]) == 1, "positive control: the old rule booms when accelerating through Mach 1, wherever the listener is")
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        check(False, "javac/java available")
        return 1
    with tempfile.TemporaryDirectory() as tmp:
        src, out = pathlib.Path(tmp) / "src/com/yourname/radaraddon/client", pathlib.Path(tmp) / "out"
        src.mkdir(parents=True)
        shutil.copy2(SRC / "client/SonicBoomTrack.java", src / "SonicBoomTrack.java")
        (src / "BoomHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), *map(str, src.glob("*.java"))], capture_output=True, text=True)
        check(r.returncode == 0, "SonicBoomTrack compiles on its own" + ("" if r.returncode == 0 else ": " + r.stderr[-1500:]))
        if r.returncode:
            return 1
        txt = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.client.BoomHarness"], capture_output=True, text=True, timeout=60).stdout
        print(txt)
    val = lambda k: float(re.search(k + r" (-?[\d.]+)", txt).group(1))
    check(val("PASS_N") == 1, "Mach 1.5 pass 300 m overhead: exactly one boom")
    check(abs(val("PASS_PLANEX") - val("PASS_EXPECTX")) < 25, "heard when the aircraft is h*sqrt(M^2-1) past overhead (on the Mach cone), not before it arrives")
    check(abs(val("PASS_MACH") - 1.5) < 0.05, "boom reports the Mach number it was emitted at")
    check(val("SUB_N") == 0, "subsonic pass: no boom")
    check(val("PASSES_N") == 3, "three supersonic passes at constant speed: three booms (one per pass)")
    check(val("AWAY_N") == 0, "accelerating through Mach 1 while flying away: no boom (the cone never reaches the listener)")
    check(val("MISSILE_N") == 1, "a Mach 2.5 missile passing 45 m away cracks once")
    check(val("CLOSE_N") == 1, "a missile skimming 5 m past still cracks once (the minimum is confirmed a few samples late)")
    check(val("LOUD_100") > val("LOUD_1000") > 0 and val("LOUD_BIG") > val("LOUD_1000") and val("LOUD_SUB") == 0,
          "loudness falls with distance, rises with body size, zero when subsonic")
    check(val("VAP_085") == 0 and val("VAP_120") == 0 and val("VAP_099") > 0.9 and val("VAP_HIGH") < val("VAP_099") and val("VAP_DRY") < val("VAP_099"),
          "vapour cone only near Mach 1, thinner high up and in dry air")
    rd = lambda rel: (SRC / rel).read_text(encoding="utf-8")
    cl = rd("client/SonicBoomClient.java")
    check("if (id != rideId) listen(" in cl, "the pilot of a craft does not hear its own boom")
    check("rounds(mc.level, cam, now, from)" in cl and "RadarAddonMod.MOD_ID.equals(key.getNamespace())" in cl, "this mod's supersonic rounds boom too")
    check("WARIUM_SHOCK_RING" not in cl, "no explosion-style shock ring at the nose (a shock is invisible)")
    check("tail.dueTick = tick + SonicBoomTrack.crackGapTicks(t.length)" in cl, "double crack (N-wave head and tail shock)")
    check(not (SRC / "ai/AiSonicBoom.java").exists() and "AiSonicBoom" not in rd("ai/FighterAirPilot.java"),
          "server boom on afterburner light-up removed (AI hulls are VS craft and boom through the client like any other)")
    check(not (ROOT / "src/main/java/com/yourname/radaraddon/client/SonicBoomCommands.java").exists(), "/sonicboom tuning knob removed (10-25 cleanup); the default speed of sound stays")
    for n in ("SonicBoomTrack", "SonicBoomClient", "SonicBoomFx"):
        check(re.search(r"^public final class " + n + r"\b", rd("client/" + n + ".java"), re.M) is not None, f"{n} is top-level")
    return 1 if FAILS else 0


if __name__ == "__main__":
    rc = main()
    print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
    sys.exit(rc)
