#!/usr/bin/env python3
"""PA-3 user 11-18 "伞兵在飞机上没有脚步动画": offline tests of the real ParaWalkAnim (javac).

  python tools/ai/para/test_para_walk_anim.py            # tests
  python tools/ai/para/test_para_walk_anim.py --mutate   # + mutations (each must make a test fail)
  python tools/ai/para/test_para_walk_anim.py --old      # regression: vanilla's rider stride (always 0) -> must fail

The harness drives a copy of vanilla's WalkAnimationState.update / LivingEntity.updateWalkAnimation / HumanoidModel's leg
swing (1.20.1, the same formulas) with the stride ParatrooperEntity.updateWalkAnimation feeds it on a carrier.
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
J = os.path.join(ROOT, "src/main/java/com/yourname/radaraddon")
SRC = ["para/ParaWalkAnim.java"]

HARNESS = r'''
import com.yourname.radaraddon.para.ParaWalkAnim;

public class WalkTest {
    static int pass, fail;
    static void ok(boolean c, String name) { if (c) pass++; else fail++; System.out.println((c ? "PASS " : "FAIL ") + name); }
    static final boolean OLD = Boolean.getBoolean("old");

    /** vanilla WalkAnimationState (1.20.1) */
    static float speedOld, speed, position;
    static void update(float target, float k) { speedOld = speed; speed += (target - speed) * k; position += speed; }
    /** vanilla LivingEntity.updateWalkAnimation */
    static void updateWalk(float moved) { update(Math.min(moved * 4.0F, 1.0F), 0.4F); }
    /** vanilla HumanoidModel right leg (no riding): cos(pos * 0.6662) * 1.4 * speed */
    static float leg() { return (float) Math.cos(position * 0.6662F) * 1.4F * Math.min(speed, 1.0F); }

    /** One rider tick: ParatrooperEntity.updateWalkAnimation on a carrier (OLD: vanilla's own change, 0 for a rider). */
    static double px = Double.NaN, pz = Double.NaN;
    static void tick(double cx, double cz) {
        float s = OLD ? 0F : ParaWalkAnim.stride(px, pz, cx, cz);
        px = cx; pz = cz;
        updateWalk(s);
    }

    public static void main(String[] a) {
        ok(Math.abs(ParaWalkAnim.stride(0, 0, 0.15, 0) - 0.15F) < 1e-6, "stride along x 0.15");
        ok(Math.abs(ParaWalkAnim.stride(1, 1, 1.09, 1.12) - 0.15F) < 1e-6, "stride diagonal 0.09 / 0.12 = 0.15");
        ok(ParaWalkAnim.stride(5, 5, 5, 5) == 0F, "standing carrier: 0");
        ok(ParaWalkAnim.stride(-2.87e7, 3, 1.2e3, 3) == 0F, "world point -> shipyard point (millions): not a step, 0");
        ok(ParaWalkAnim.stride(0, 0, 1.0, 0) == 1F && ParaWalkAnim.stride(0, 0, 1.01, 0) == 0F, "cap at MAX_STRIDE 1.0 (1.01: 0)");
        ok(ParaWalkAnim.stride(Double.NaN, 0, 1, 0) == 0F && ParaWalkAnim.stride(0, 0, Double.POSITIVE_INFINITY, 0) == 0F, "none known yet / bad: 0");

        // a cabin walk: 10 ticks up and standing, 60 ticks along the floor at CARRIER_SPEED 0.15, 30 ticks in the door queue
        double x = 3.5, z = 1.5;
        float min = 9, max = -9, still = 0, peak = 0;
        boolean nan = false;
        for (int t = 0; t < 100; t++) {
            if (t >= 10 && t < 70) x += 0.15;
            tick(x, z);
            float l = leg();
            nan |= Float.isNaN(l);
            if (t >= 20 && t < 70) { min = Math.min(min, l); max = Math.max(max, l); peak = Math.max(peak, speed); }
            if (t >= 85) still = Math.max(still, Math.abs(l));
        }
        ok(!nan, "no NaN in the walk");
        ok(max - min >= 0.6F, String.format("legs swing while the carrier walks: range %.2f rad (>= 0.6)", max - min));
        ok(peak >= 0.5F && peak <= 0.65F, String.format("walk speed settles at min(0.15 x 4, 1) = 0.6 (peak %.2f)", peak));
        ok(still <= 0.05F, String.format("legs come to rest in the queue: |leg| %.3f (<= 0.05)", still));

        // the plane's flight is not a step: the carrier stays put in the shipyard while the rider's world point flies on
        speed = 0; position = 0; px = Double.NaN;
        for (int t = 0; t < 40; t++) tick(9.5, 2.5);
        ok(Math.abs(leg()) < 1e-6, "carrier standing (plane flying): legs still");

        // the first carrier ticks at a world point, then the shipyard point: no burst of steps
        speed = 0; position = 0; px = Double.NaN;
        tick(-2.87e7 + 4, 64.0);
        tick(1.2e3, 3.5);
        tick(1.2e3, 3.5);
        ok(speed < 0.01F, String.format("world -> shipyard jump: no stride (speed %.3f)", speed));

        System.out.println("RESULT " + pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }
}
'''

MUTATIONS = [
    ("ParaWalkAnim.java", "Math.sqrt(dx * dx + dz * dz)", "(dx * dx + dz * dz)", "squared distance"),
    ("ParaWalkAnim.java", "d <= MAX_STRIDE ? (float) d", "true ? (float) d", "no jump cap"),
    ("ParaWalkAnim.java", "d <= MAX_STRIDE ?", "d < MAX_STRIDE ?", "cap exclusive"),
    ("ParaWalkAnim.java", "MAX_STRIDE = 1.0", "MAX_STRIDE = 0.1", "cap below a walk step"),
    ("ParaWalkAnim.java", "d <= MAX_STRIDE ? (float) d : 0.0F", "d <= MAX_STRIDE ? 0.0F : 0.0F", "always 0 (vanilla rider)"),
    ("ParaWalkAnim.java", "dz = z - pz", "dz = 0", "x only"),
]


def run(srcdir, extra=()):
    with tempfile.TemporaryDirectory() as d:
        files = []
        for s in SRC:
            dst = os.path.join(d, "src", s)
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            shutil.copy(os.path.join(srcdir, s), dst)
            files.append(dst)
        h = os.path.join(d, "src", "WalkTest.java")
        open(h, "w").write(HARNESS)
        out = os.path.join(d, "out")
        r = subprocess.run(["javac", "-nowarn", "-d", out] + files + [h], capture_output=True, text=True)
        if r.returncode:
            return 2, r.stderr
        r = subprocess.run(["java"] + list(extra) + ["-cp", out, "WalkTest"], capture_output=True, text=True)
        return r.returncode, r.stdout


def main():
    if "--old" in sys.argv:
        code, out = run(J, ["-Dold=true"])
        print(out)
        print("OLD (vanilla rider stride): " + ("FAILS as expected" if code else "PASSES - regression test is not effective"))
        sys.exit(0 if code else 1)
    code, out = run(J)
    print(out)
    if code:
        sys.exit(1)
    if "--mutate" in sys.argv:
        killed = 0
        for f, old, new, name in MUTATIONS:
            with tempfile.TemporaryDirectory() as d:
                for s in SRC:
                    dst = os.path.join(d, s)
                    os.makedirs(os.path.dirname(dst), exist_ok=True)
                    shutil.copy(os.path.join(J, s), dst)
                p = os.path.join(d, "para", f)
                txt = open(p).read()
                if old not in txt:
                    print("MUTATION NOT APPLIED " + name)
                    continue
                open(p, "w").write(txt.replace(old, new, 1))
                c, _ = run(d)
                killed += 1 if c else 0
                print(("KILLED   " if c else "SURVIVED ") + name)
        print("mutations killed %d/%d" % (killed, len(MUTATIONS)))
        sys.exit(0 if killed == len(MUTATIONS) else 1)


if __name__ == "__main__":
    main()
