#!/usr/bin/env python3
"""PA-5 item 1: closed-loop check of the transport's flight (real GaDropRun / AirdropCatalog / TacV).

A crude TAOV ai_flight stand-in turns the nose toward the commanded direction at fighter rates (40 deg/s,
0.5 s lag) over rolling ground. Checks: the flown heading never turns faster than ~3 deg/s (no fighter
reversal), height stays within 8 m of the hold height (no see-saw), never under 40 m over the ground,
the zone is overflown on the line on two runs (racetrack return) and the trip ends. Mutants must fail.
"""
from __future__ import annotations

import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[3]
TAC = ROOT / "src/main/java/com/yourname/radaraddon/ai/tac"
CAT = ROOT / "src/main/java/com/yourname/radaraddon/radionet/AirdropCatalog.java"
FILES = [TAC / n for n in ("TacV.java", "GaMode.java", "GaCommand.java", "GaMemory.java", "GaPicture.java",
                           "GaDropOrder.java", "GaDropRun.java")] + [CAT]

SIM = r"""
package com.yourname.radaraddon.ai.tac;
public final class TransportSim {
    static double ground(double x, double z) { return 64 + 15 * Math.sin(x / 150.0) * Math.cos(z / 200.0); }
    public static void main(String[] a) {
        if (GaDropRun.clearance(Double.NaN,320) < 360 || GaDropRun.clearance(288,320) < 368)
            throw new AssertionError("ridge clearance");
        for (int i=0;i<360;i++) {
            double nose=Math.toRadians(i), course=Math.toRadians(164);
            double yaw=GaDropRun.stagingYaw(course,Math.sin(nose),Math.cos(nose));
            if (Math.abs(GaDropRun.wrap(nose+yaw-course))>1e-7) throw new AssertionError(i);
        }
        TacV zone = new TacV(0, ground(0, 0), 0);
        for (boolean cargo : new boolean[]{false,true}) {
            GaPicture test = new GaPicture();
            test.pos=new TacV(0,180,-2400);
            test.nose=new TacV(0,0,1);
            test.vel=test.nose.scale(55);
            test.drop=new GaDropOrder(zone,0);
            test.drop.since=1;
            test.drop.heavyCargo=cargo;
            test.cruise=cargo?GaDropRun.CARGO_CRUISE:55;
            test.dt=0.05;
            if(GaDropRun.command(test,new GaMemory()).speed!=(cargo?100:55))throw new AssertionError("cruise");
            test.drop.phase=GaDropRun.RUN;
            if(GaDropRun.command(test,new GaMemory()).speed!=(cargo?75:35))throw new AssertionError("drop");
        }
        double hdgRun = Math.toRadians(30);
        GaDropOrder o = new GaDropOrder(zone, hdgRun);
        o.since = 1;
        GaMemory m = new GaMemory();
        TacV d0 = GaDropRun.direction(hdgRun);
        double x = -d0.x * 2400, z = -d0.z * 2400, y = zone.y + 120;
        double nh = hdgRun + Math.toRadians(25), gam = 0, v = 55, dt = 0.05;
        double maxRate = 0, maxDev = 0, minAgl = 1e9, prevCmd = Double.NaN;
        int overflights = 0, lastPhase = -1; double lastAlong = -1e9; boolean gone = false;
        double[] hist = new double[41]; int hi = 0;
        for (int t = 0; t < 20 * 900; t++) {
            GaPicture p = new GaPicture();
            TacV vel = new TacV(Math.sin(nh) * Math.cos(gam) * v, Math.sin(gam) * v, Math.cos(nh) * Math.cos(gam) * v);
            p.pos = new TacV(x, y, z); p.vel = vel; p.nose = vel.unit();
            p.agl = y - ground(x, z); p.aglAhead = y - ground(x + vel.x * 4, z + vel.z * 4);
            p.cruise = 55; p.dt = dt; p.drop = o; p.t = t * dt;
            GaCommand c = GaDropRun.command(p, m);
            TacV cd = c.dir.unit();
            double ch = Math.atan2(cd.x, cd.z);
            // fighter-like flight control: nose heading toward the command at up to 40 deg/s with a 0.5 s lag
            double err = GaDropRun.wrap(ch - nh), rate = Math.max(-Math.toRadians(40), Math.min(Math.toRadians(40), err / 0.5));
            nh = GaDropRun.wrap(nh + rate * dt);
            gam += (Math.asin(Math.max(-1, Math.min(1, cd.y))) - gam) * dt / 1.0;
            v += (c.speed - v) * dt / 3.0;
            x += vel.x * dt; y += vel.y * dt; z += vel.z * dt;
            hist[hi++ % hist.length] = nh;
            if (t > 20 * 20 && hi > hist.length) {
                double r = Math.abs(GaDropRun.wrap(nh - hist[hi % hist.length])) / ((hist.length - 1) * dt);
                maxRate = Math.max(maxRate, Math.toDegrees(r));
            }
            double hold = GaDropRun.targetY(zone, y, y - ground(x, z), 500);
            if (t > 20 * 40) maxDev = Math.max(maxDev, Math.abs(y - (zone.y + 80)));
            minAgl = Math.min(minAgl, y - ground(x, z));
            double al = GaDropRun.along(new TacV(x, y, z), zone, hdgRun), xt = GaDropRun.cross(new TacV(x, y, z), zone, hdgRun);
            if (o.phase == GaDropRun.RUN && lastAlong < 0 && al >= 0 && Math.abs(xt) < 150) overflights++;
            lastAlong = al;
            if (o.phase == GaDropRun.EGRESS && o.passes == 1 && t > 20 * 200) o.anyAboard = true;
            if (o.passes >= 2 && o.phase == GaDropRun.EGRESS) o.anyAboard = false;
            if (o.phase == GaDropRun.GONE) { gone = true; break; }
        }
        System.out.printf("maxTurn=%.2f deg/s maxDev=%.1f m minAgl=%.1f overflights=%d gone=%s passes=%d%n", maxRate, maxDev, minAgl, overflights, gone, o.passes);
        boolean ok = maxRate <= 3.6 && maxDev <= 8 && minAgl >= 40 && overflights >= 2 && gone;
        System.out.println(ok ? "PASS transport flight" : "FAIL transport flight");
        System.exit(ok ? 0 : 1);
    }
}
"""

MUTANTS = [
    ("GaDropRun.java", "TURN_RATE = Math.toRadians(3)", "TURN_RATE = Math.toRadians(20)"),
    ("GaDropRun.java", "            o.leg = 1;\n", ""),
    ("GaDropRun.java", "Math.max(zone.y + AirdropCatalog.DROP_AGL,", "Math.max(y - agl + AirdropCatalog.DROP_AGL,"),
    ("GaDropRun.java", "o.cmdHeading = turn(o.cmdHeading, want, noseH, dt);", "o.cmdHeading = want;"),
]


def run(files_override: dict[str, str] | None) -> subprocess.CompletedProcess:
    with tempfile.TemporaryDirectory() as td:
        src = pathlib.Path(td) / "src"; out = pathlib.Path(td) / "out"
        for f in FILES:
            rel = f.relative_to(ROOT / "src/main/java")
            dst = src / rel; dst.parent.mkdir(parents=True, exist_ok=True)
            text = f.read_text(encoding="utf-8")
            if files_override and f.name in files_override:
                text = files_override[f.name]
            dst.write_text(text, encoding="utf-8")
        (src / "com/yourname/radaraddon/ai/tac/TransportSim.java").write_text(SIM, encoding="utf-8")
        out.mkdir()
        c = subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", str(out), *map(str, src.rglob("*.java"))],
                           capture_output=True, text=True)
        if c.returncode != 0:
            return c
        return subprocess.run(["java", "-cp", str(out), "com.yourname.radaraddon.ai.tac.TransportSim"], capture_output=True, text=True)


def main() -> int:
    r = run(None)
    print(r.stdout.strip() or r.stderr.strip()[:2000])
    if r.returncode != 0:
        return 1
    killed = 0
    for name, old, new in MUTANTS:
        path = next(f for f in FILES if f.name == name)
        text = path.read_text(encoding="utf-8")
        assert old in text, old
        mr = run({name: text.replace(old, new, 1)})
        if mr.returncode != 0:
            killed += 1
        else:
            print("SURVIVED", old, "->", new, mr.stdout.strip())
    print(f"mutants killed {killed}/{len(MUTANTS)}")
    return 0 if killed == len(MUTANTS) else 1


if __name__ == "__main__":
    sys.exit(main())
