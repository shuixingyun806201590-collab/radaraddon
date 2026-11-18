#!/usr/bin/env python3
"""CAM-1 offline tests: compiles the production pure class client/vehcam/VehicleCamRules with javac and runs a Java harness
against it (card 4-1, 4-2).

  python tools/ai/test_vehicle_cam.py            # tests
  python tools/ai/test_vehicle_cam.py --mutate   # tests + mutations (each must make a test fail)
  python tools/ai/test_vehicle_cam.py --old-shake  # regression: the old road-shake formula put back -> must fail

Prints RESULT pass=N fail=M (and MUTATIONS killed=K/N).
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SRC = os.path.join(ROOT, "src/main/java/com/yourname/radaraddon/client/vehcam/VehicleCamRules.java")

HARNESS = r'''
import com.yourname.radaraddon.client.vehcam.VehicleCamRules;
public class CamTest {
    static int pass, fail;
    static void check(String name, boolean ok, String detail) {
        if (ok) pass++; else fail++;
        System.out.println((ok ? "PASS " : "FAIL ") + name + (detail.isEmpty() ? "" : "  " + detail));
    }
    /** Old TrackDriveFx road shake (before CAM-1): amplitude min(1.2, rough*0.6)+0.04*engine, pitch sin(47 t). */
    static double maxShake(double rough, double engine, double[] hz) {
        double bump = VehicleCamRules.roadBump(rough, engine), peak = 0, crossings = 0, prev = 0;
        int n = 20000;
        for (int i = 0; i < n; i++) {
            double t = i / 2000.0;
            double[] s = VehicleCamRules.roadShake(bump, t);
            peak = Math.max(peak, Math.max(Math.abs(s[0]), Math.max(Math.abs(s[1]), Math.abs(s[2]))));
            if (i > 0 && (prev < 0) != (s[0] < 0)) crossings++;
            prev = s[0];
        }
        hz[0] = crossings / 2.0 / (n / 2000.0);
        return peak;
    }
    public static void main(String[] a) {
        // distance: monotone in length, bounded, the three sizes printed
        double d1 = VehicleCamRules.distance(2, 3, 4), d2 = VehicleCamRules.distance(4, 3, 8), d3 = VehicleCamRules.distance(8, 4, 16);
        System.out.printf("SIZES 2x3x4 -> %.2f, 4x3x8 -> %.2f, 8x4x16 -> %.2f, 40x12x120 -> %.2f%n", d1, d2, d3, VehicleCamRules.distance(40, 12, 120));
        check("distance grows with hull length", d1 < d2 && d2 < d3, String.format("%.2f %.2f %.2f", d1, d2, d3));
        check("distance uses the longer horizontal side", VehicleCamRules.distance(16, 3, 4) == VehicleCamRules.distance(4, 3, 16), "");
        check("distance grows with height", VehicleCamRules.distance(4, 8, 8) > VehicleCamRules.distance(4, 2, 8), "");
        check("small hull >= 5", VehicleCamRules.distance(1, 1, 1) >= 5 && VehicleCamRules.distance(0, 0, 0) >= 5, "");
        check("huge hull <= 48", VehicleCamRules.distance(200, 60, 400) <= 48, "");
        check("tank-size hull 9..14", d2 > 9 && d2 < 14, String.format("%.2f", d2));
        check("pivot lift grows with height", VehicleCamRules.pivotLift(6) > VehicleCamRules.pivotLift(2) && VehicleCamRules.pivotLift(0) > 0, "");
        // pitch clamp
        check("pitch clamped down", VehicleCamRules.pitch(89) == VehicleCamRules.PITCH_MAX, "");
        check("pitch clamped up", VehicleCamRules.pitch(-89) == VehicleCamRules.PITCH_MIN, "");
        check("pitch passes inside", VehicleCamRules.pitch(10) == 10 && VehicleCamRules.pitch(-30) == -30, "");
        check("pitch NaN -> 0", VehicleCamRules.pitch(Double.NaN) == 0, "");
        check("pitch range keeps the camera off the ground", VehicleCamRules.PITCH_MAX <= 45 && VehicleCamRules.PITCH_MIN >= -70, "");
        // smoothing: first order, monotone, no overshoot, converges
        double v = 0; boolean mono = true, over = false;
        for (int i = 0; i < 200; i++) { double n = VehicleCamRules.smooth(v, 1, 1 / 60.0, VehicleCamRules.TAU_VERTICAL); if (n < v) mono = false; if (n > 1) over = true; v = n; }
        check("smooth converges", Math.abs(v - 1) < 1e-3, String.format("%.5f", v));
        check("smooth monotone, no overshoot", mono && !over, "");
        double half = VehicleCamRules.smooth(0, 1, VehicleCamRules.TAU_VERTICAL, VehicleCamRules.TAU_VERTICAL);
        check("smooth one tau = 63%", Math.abs(half - (1 - Math.exp(-1))) < 1e-9, String.format("%.4f", half));
        check("smooth same over frame rates", Math.abs(VehicleCamRules.smooth(VehicleCamRules.smooth(0, 1, 0.01, 0.2), 1, 0.01, 0.2) - VehicleCamRules.smooth(0, 1, 0.02, 0.2)) < 1e-9, "");
        check("smooth NaN prev -> target", VehicleCamRules.smooth(Double.NaN, 3, 0.016, 0.2) == 3, "");
        check("smooth zero dt holds", VehicleCamRules.smooth(0, 3, 0, 0.2) == 3 || VehicleCamRules.smooth(0, 3, 0, 0.2) == 0, "");
        // a 3 Hz +-0.4 m bounce of the hull is cut to under 1/3 at the camera
        double y = 0, lo = 1e9, hi = -1e9;
        for (int i = 0; i < 600; i++) { double t = i / 60.0; y = VehicleCamRules.follow(y, 0.4 * Math.sin(2 * Math.PI * 3 * t), 1 / 60.0, VehicleCamRules.TAU_VERTICAL); if (i > 120) { lo = Math.min(lo, y); hi = Math.max(hi, y); } }
        check("3 Hz bounce damped below 1/3", (hi - lo) < 0.8 / 3, String.format("camera %.3f m of 0.800 m", hi - lo));
        check("follow snaps on a big jump", VehicleCamRules.follow(0, 20, 0.016, 0.2) == 20, "");
        // road shake: new amplitude and frequency; the old formula failed both (regression run: --old-shake)
        double[] hz = new double[1];
        double peak = maxShake(2, 1, hz);
        double old = Math.min(1.2, 2 * 0.6) + 0.04;
        System.out.printf("SHAKE rough=2 engine=1: peak %.3f deg at %.2f Hz (old formula %.2f deg at 7.48 Hz)%n", peak, hz[0], old);
        check("road shake <= 0.25 deg", peak <= 0.25 + 1e-9, String.format("%.3f", peak));
        check("road shake <= 1/4 of the old", peak <= old / 4, String.format("%.3f vs %.3f", peak, old));
        check("road shake <= 3 Hz", hz[0] <= 3.0, String.format("%.2f Hz", hz[0]));
        check("road shake capped on very rough ground", VehicleCamRules.roadBump(8, 1) <= 0.25 + 1e-9, String.format("%.3f", VehicleCamRules.roadBump(8, 1)));
        check("road shake grows with roughness", VehicleCamRules.roadBump(0.5, 0) < VehicleCamRules.roadBump(1.5, 0), "");
        check("road shake zero on a smooth road, engine idle", VehicleCamRules.roadBump(0, 0) == 0, "");
        check("road shake NaN safe", VehicleCamRules.roadBump(Double.NaN, Double.NaN) == 0, "");
        check("kick / hit halved", VehicleCamRules.KICK_SCALE <= 0.5 && VehicleCamRules.HIT_SCALE <= 0.5, "");
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
    }
}
'''

OLD_SHAKE = [
    (r"return Math\.min\(BUMP_MAX_DEG, r \* 0\.12 \+ 0\.01 \* e\);", "return Math.min(1.2, r * 0.6) + 0.04 * e;"),
    (r"BUMP_HZ = 2\.6", "BUMP_HZ = 7.48"),
]

MUTATIONS = [
    ("distance ignores length", r"0\.9 \* l \+", "0 * l +"),
    ("no max distance", r"MAX_DISTANCE = 48", "MAX_DISTANCE = 4800"),
    ("no min distance", r"MIN_DISTANCE = 5,", "MIN_DISTANCE = 0,"),
    ("only x side", r"Math\.max\(Math\.max\(lx, lz\), 0\)", "Math.max(lx, 0)"),
    ("pitch not clamped", r"return clamp\(p, PITCH_MIN, PITCH_MAX\);", "return p;"),
    ("smooth overshoots", r"double a = 1 - Math\.exp\(-dt / tau\);", "double a = 2.2 * (1 - Math.exp(-dt / tau));"),
    ("smooth linear in dt", r"double a = 1 - Math\.exp\(-dt / tau\);", "double a = Math.min(1, dt / tau);"),
    ("tau too short", r"TAU_VERTICAL = 0\.18", "TAU_VERTICAL = 0.01"),
    ("no snap", r"Math\.abs\(target - prev\) > SNAP", "false"),
    ("shake amplitude cap off", r"Math\.min\(BUMP_MAX_DEG, ", "(0 + "),
    ("shake back to 7.5 Hz", r"BUMP_HZ = 2\.6", "BUMP_HZ = 7.48"),
    ("hit not halved", r"HIT_SCALE = 0\.5", "HIT_SCALE = 1.0"),
    ("pivot lift ignores height", r"0\.55 \* Math\.max\(ly, 0\)", "0 * ly"),
]


def run(src_text):
    d = tempfile.mkdtemp(prefix="camtest")
    try:
        pkg = os.path.join(d, "src/com/yourname/radaraddon/client/vehcam")
        os.makedirs(pkg)
        open(os.path.join(pkg, "VehicleCamRules.java"), "w").write(src_text)
        open(os.path.join(d, "src/CamTest.java"), "w").write(HARNESS)
        out = os.path.join(d, "out")
        c = subprocess.run(["javac", "-nowarn", "-d", out, os.path.join(pkg, "VehicleCamRules.java"), os.path.join(d, "src/CamTest.java")],
                           capture_output=True, text=True)
        if c.returncode != 0:
            return None, c.stdout + c.stderr
        r = subprocess.run(["java", "-cp", out, "CamTest"], capture_output=True, text=True)
        return r.stdout, r.stderr
    finally:
        shutil.rmtree(d, ignore_errors=True)


def failed(out):
    m = re.search(r"RESULT pass=(\d+) fail=(\d+)", out or "")
    return m is None or int(m.group(2)) > 0


def main():
    base = open(SRC).read()
    if "--old-shake" in sys.argv:
        t = base
        for a, b in OLD_SHAKE:
            t, n = re.subn(a, b, t)
            assert n == 1, a
        out, err = run(t)
        print(out or err)
        print("REGRESSION old road shake:", "fails as expected" if failed(out) else "PASSES (bad: the test does not catch the old shake)")
        return
    out, err = run(base)
    if out is None:
        print(err)
        sys.exit(2)
    print(out, end="")
    if "--mutate" in sys.argv:
        killed = 0
        for name, a, b in MUTATIONS:
            t, n = re.subn(a, b, base)
            if n != 1:
                print("MUTATION anchor missing:", name)
                continue
            o, e = run(t)
            k = failed(o)
            killed += k
            print(("KILLED  " if k else "SURVIVED ") + name)
        print("MUTATIONS killed=%d/%d" % (killed, len(MUTATIONS)))
    if failed(out):
        sys.exit(1)


if __name__ == "__main__":
    main()
