#!/usr/bin/env python3
"""CAM-1 / CAM-1b offline tests: compiles the production pure class client/vehcam/VehicleCamRules with javac and runs a Java
harness against it (CAM-1 card 4-1, 4-2; CAM-1b card 4-7).

  python tools/ai/test_vehicle_cam.py              # tests
  python tools/ai/test_vehicle_cam.py --mutate     # tests + mutations (each must make a test fail)
  python tools/ai/test_vehicle_cam.py --old-shake  # regression: the old road-shake formula put back -> must fail
  python tools/ai/test_vehicle_cam.py --old-follow # CAM-1b regression: the camera follows the hull directly again -> must fail
  python tools/ai/test_vehicle_cam.py --old-dt     # CAM-1b review 8.4 high: tracker on the capped frame time -> must fail
  python tools/ai/test_vehicle_cam.py --old-lead   # CAM-1b review 8.4 medium: no lead clamp -> must fail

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
    /** CAM-1b: a hull track run through the Holt tracker at uneven frame times; returns {max |out - true| after 1 s, rms of (out - true) after 1 s}. */
    static double[] track(java.util.function.DoubleUnaryOperator truth, double noise, double fps, double seconds) {
        return track(truth, noise, fps, seconds, 1, 0);
    }

    /** As above, measured after {@code from} s; {@code hz} > 0: the jitter is a sine of that frequency (rms = noise) instead of noise. */
    static double[] track(java.util.function.DoubleUnaryOperator truth, double noise, double fps, double seconds, double from, double hz) {
        java.util.Random rnd = new java.util.Random(7);
        double level = Double.NaN, trend = 0, t = 0, max = 0, sq = 0; int n = 0;
        while (t < seconds) {
            double dt = (1 / fps) * (0.7 + 0.6 * rnd.nextDouble());       // uneven frames, as llvmpipe / a busy game
            t += dt;
            double j = hz > 0 ? noise * Math.sqrt(2) * Math.sin(2 * Math.PI * hz * t) : noise * (rnd.nextDouble() * 2 - 1) * Math.sqrt(3);
            double meas = truth.applyAsDouble(t) + j;                                     // rms of j = noise
            double[] h = VehicleCamRules.track(level, trend, 0, 0, meas, 0, dt);          // the glue's step: Holt + MAX_LEAD
            level = h[0]; trend = h[1];
            if (t > from) { double e = level - truth.applyAsDouble(t); max = Math.max(max, Math.abs(e)); sq += e * e; n++; }
        }
        return new double[]{max, Math.sqrt(sq / Math.max(1, n))};
    }

    /**
     * CAM-1b review 8.4 (high): the glue's chain - render clock (ns) -> frameDt -> track over the real time - on a hull at v m/s
     * along x (z fixed at 3) at {@code fps}, one stall of {@code stall} s at 2 s; {@code noise}: uniform drawing jitter (m).
     * Returns {max |pivot - hull| after the stall}.
     */
    static double[] stall(double stall, double fps, double v, double noise) {
        java.util.Random rnd = new java.util.Random(11);
        long start = 1_000_000_000L, clock = start, last = 0;
        double[] s = {Double.NaN, 0, Double.NaN, 0};
        double max = 0;
        boolean stalled = false;
        while (clock - start < 5_000_000_000L) {
            double step = 1 / fps;
            if (!stalled && clock - start >= 2_000_000_000L) { step = stall; stalled = true; }
            clock += (long) (step * 1e9);
            double t = (clock - start) / 1e9;
            double[] fd = VehicleCamRules.frameDt(last, clock);
            last = clock;
            double j = noise * (rnd.nextDouble() * 2 - 1);
            s = VehicleCamRules.track(s[0], s[1], s[2], s[3], v * t + j, 3.0 + j, fd[0]);
            if (stalled) max = Math.max(max, Math.hypot(s[0] - v * t, s[2] - 3.0));
        }
        return new double[]{max};
    }

    /**
     * CAM-1b review 8.4 (medium): a hull at v m/s along x stops dead at 2 s (a wall). Returns {largest overshoot past the hull
     * along the motion, largest swing back behind it, |pivot - hull| from 1 s after the stop}.
     */
    static double[] stop(double v, double fps) {
        long start = 1_000_000_000L, clock = start, last = 0;
        double[] s = {Double.NaN, 0, Double.NaN, 0};
        double over = 0, back = 0, settle = 0, sg = Math.signum(v);
        while (clock - start < 4_000_000_000L) {
            clock += (long) (1e9 / fps);
            double t = (clock - start) / 1e9, hull = v * Math.min(t, 2);
            double[] fd = VehicleCamRules.frameDt(last, clock);
            last = clock;
            s = VehicleCamRules.track(s[0], s[1], s[2], s[3], hull, 0, fd[0]);
            if (t >= 2) { over = Math.max(over, (s[0] - hull) * sg); back = Math.max(back, -(s[0] - hull) * sg); }
            if (t >= 3) settle = Math.max(settle, Math.hypot(s[0] - hull, s[2]));
        }
        return new double[]{over, back, settle};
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
        for (boolean giant : new boolean[]{false,true}) {
            double radius = giant ? 36 : 14;
            double top = giant ? .9 : .18;
            check("cab limits", VehicleCamRules.driveBump(giant,false,20,8,1)==(giant?.78:.30)
                  && VehicleCamRules.driveBump(giant,true,20,8,1)==(giant?.4:.10), "");
            check("pass-by radius and rest", VehicleCamRules.groundBump(giant,.4,0)==0
                  && VehicleCamRules.groundBump(giant,20,radius)==0 && VehicleCamRules.groundBump(giant,20,0)==top, "");
            check("smooth falloff", VehicleCamRules.groundBump(giant,20,radius*.5)==top*.5
                  && VehicleCamRules.groundBump(giant,2,0)<top, "");
        }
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
        // ---- CAM-1b: Holt tracker (horizontal pivot)
        double[] r22 = track(t -> 10 * t, 0, 22, 8, 4, 0), r144 = track(t -> 10 * t, 0, 144, 8, 4, 0);
        check("holt: 10 m/s ramp, no lag (22 fps)", r22[0] < 0.02, String.format("max %.4f m", r22[0]));
        check("holt: 10 m/s ramp, no lag (144 fps)", r144[0] < 0.02, String.format("max %.4f m", r144[0]));
        // measured 11-18: VS's drawing of a hull at 10 m/s is uneven by 0.13-0.18 m, mostly at 3-4 Hz
        double[] rn = track(t -> 10 * t, 0.15, 22, 12, 4, 3.5), rw = track(t -> 10 * t, 0.15, 22, 12, 4, 0);
        System.out.printf("HOLT jitter 0.150 m rms at 22 fps: 3.5 Hz -> %.3f m, broadband -> %.3f m%n", rn[1], rw[1]);
        check("holt: 3.5 Hz drawing jitter cut to <= 40%", rn[1] <= 0.4 * 0.15, String.format("%.3f of 0.150", rn[1]));
        check("holt: broadband jitter cut to <= 55%", rw[1] <= 0.55 * 0.15, String.format("%.3f of 0.150", rw[1]));
        double[] rs = track(t -> t < 3 ? 0 : 10 * (t - 3), 0, 22, 6);
        check("holt: 0 -> 10 m/s step, deviation <= 1.0 m", rs[0] <= 1.0, String.format("%.3f m", rs[0]));
        double[] h0 = {Double.NaN, 0};
        for (int i = 0; i < 1; i++) h0 = VehicleCamRules.holt(h0[0], h0[1], 5, 0.05, VehicleCamRules.TAU_POS, VehicleCamRules.TAU_VEL);
        check("holt: starts at the measurement", h0[0] == 5 && h0[1] == 0, "");
        double[] hs = VehicleCamRules.holt(0, 3, 50, 0.05, VehicleCamRules.TAU_POS, VehicleCamRules.TAU_VEL);
        check("holt: snaps past SNAP, trend cleared", hs[0] == 50 && hs[1] == 0, "");
        double[] hn = VehicleCamRules.holt(2, 1, Double.NaN, 0.05, VehicleCamRules.TAU_POS, VehicleCamRules.TAU_VEL);
        check("holt: NaN measurement leaves it", hn[0] == 2 && hn[1] == 1, "");
        double[] hz0 = VehicleCamRules.holt(2, 1, 3, 0, VehicleCamRules.TAU_POS, VehicleCamRules.TAU_VEL);
        check("holt: dt 0 (second call in a frame) leaves it", hz0[0] == 2 && hz0[1] == 1, "");
        // settles: 1 s after the step the error is under 0.15 m
        java.util.Random rnd = new java.util.Random(3);
        double lv = Double.NaN, tr = 0, tt = 0, worstAfter = 0;
        while (tt < 6) { double dt = 1 / 22.0; tt += dt; double tru = tt < 3 ? 0 : 10 * (tt - 3); double[] hh = VehicleCamRules.holt(lv, tr, tru, dt, VehicleCamRules.TAU_POS, VehicleCamRules.TAU_VEL); lv = hh[0]; tr = hh[1]; if (tt > 4) worstAfter = Math.max(worstAfter, Math.abs(lv - tru)); }
        check("holt: 1 s after the step within 0.15 m", worstAfter <= 0.15, String.format("%.3f m", worstAfter));
        check("holt: time constants short enough not to trail", VehicleCamRules.TAU_POS <= 0.2 && VehicleCamRules.TAU_VEL <= 0.8, "");
        // container 11-18: a hull reaches its speed over ~1 s (v = 10 (1 - e^-4t)); 1 s after the command the camera must be with it
        double lv2 = Double.NaN, tr2 = 0, t2 = 0, worst2 = 0, worstAll2 = 0;
        while (t2 < 3) {
            double dt = 1 / 22.0; t2 += dt;
            double x = 10 * (t2 - (1 - Math.exp(-4 * t2)) / 4);                    // integral of 10 (1 - e^-4t)
            double[] hh = VehicleCamRules.holt(lv2, tr2, x, dt, VehicleCamRules.TAU_POS, VehicleCamRules.TAU_VEL);
            lv2 = hh[0]; tr2 = hh[1];
            worstAll2 = Math.max(worstAll2, Math.abs(lv2 - x));
            if (t2 >= 1) worst2 = Math.max(worst2, Math.abs(lv2 - x));
        }
        // review 8.4 low: was 0.15 (TAU_VEL 0.25 survived); the pure ramp has no drawing jitter, so tighter than the container's 0.083
        check("holt: a hull speeding up over 1 s, camera within 0.05 m 1 s after", worst2 <= 0.05, String.format("%.3f m (largest %.3f)", worst2, worstAll2));
        // ---- CAM-1b review 8.4: the frame clock, a stall (high), a crash stop (medium); the glue's chain frameDt -> track
        double[] f0 = VehicleCamRules.frameDt(0, 123456789L), f5 = VehicleCamRules.frameDt(1_000_000_000L, 1_500_000_000L), fb = VehicleCamRules.frameDt(2_000_000_000L, 1_900_000_000L);
        check("frameDt: first frame steps nothing", f0[0] == 0 && f0[1] == 0, "");
        check("frameDt: a 0.5 s frame is 0.5 s for the tracker, DT_MAX for the eased filters", Math.abs(f5[0] - 0.5) < 1e-9 && Math.abs(f5[1] - VehicleCamRules.DT_MAX) < 1e-9, f5[0] + " / " + f5[1]);
        check("frameDt: clock not ahead steps nothing", fb[0] == 0 && fb[1] == 0, "");
        for (double st : new double[]{0.3, 0.5}) {
            double[] r = stall(st, 22, 10, 0);
            check("track: 10 m/s, a " + st + " s stall at 22 fps, then within 0.1 m", r[0] <= 0.1, String.format("max %.3f m", r[0]));
        }
        double[] rLong = stall(1.5, 22, 10, 0);   // 15 m: past SNAP, restarts like a teleport (trend cleared) - held within MAX_LEAD
        check("track: 10 m/s, a 1.5 s stall (past SNAP) stays within MAX_LEAD", rLong[0] <= VehicleCamRules.MAX_LEAD + 1e-9, String.format("max %.3f m", rLong[0]));
        double[] rj = stall(0.5, 22, 10, 0.15), r144s = stall(0.5, 144, 10, 0);
        check("track: 10 m/s with 0.15 m drawing jitter, a 0.5 s stall, within 0.3 m", rj[0] <= 0.3, String.format("max %.3f m", rj[0]));
        check("track: 10 m/s, a 0.5 s stall at 144 fps, within 0.1 m", r144s[0] <= 0.1, String.format("max %.3f m", r144s[0]));
        double[] s22 = stop(10, 22), s144 = stop(10, 144), sRev = stop(-5, 22);
        System.out.printf("STOP 10 -> 0: overshoot %.3f m (22 fps) / %.3f m (144 fps), reversing 5 -> 0: %.3f m; swing back %.3f / %.3f / %.3f%n",
                s22[0], s144[0], sRev[0], s22[1], s144[1], sRev[1]);
        check("track: 10 -> 0 dead stop, overshoot <= 0.3 m (22 fps)", s22[0] <= 0.3 + 1e-9, String.format("%.3f m", s22[0]));
        check("track: 10 -> 0 dead stop, overshoot <= 0.3 m (144 fps)", s144[0] <= 0.3 + 1e-9, String.format("%.3f m", s144[0]));
        check("track: reversing 5 -> 0 dead stop, overshoot <= 0.3 m", sRev[0] <= 0.3 + 1e-9, String.format("%.3f m", sRev[0]));
        check("track: after a dead stop a swing back behind the hull <= 0.1 m (under the drawing jitter)", Math.max(s22[1], Math.max(s144[1], sRev[1])) <= 0.1,
                String.format("%.3f / %.3f / %.3f", s22[1], s144[1], sRev[1]));
        check("track: 1 s after a dead stop within 0.02 m", Math.max(s22[2], Math.max(s144[2], sRev[2])) <= 0.02, String.format("%.4f / %.4f / %.4f", s22[2], s144[2], sRev[2]));
        double[] lIn = VehicleCamRules.lead(0.1, 10, 0.1, 0, 0, 0), lAhead = VehicleCamRules.lead(0.5, 10, 0, 0, 0, 0),
                lBehind = VehicleCamRules.lead(-0.5, 10, 0, 0, 0, 0), lSide = VehicleCamRules.lead(0, 10, 0.5, 0, 0, 0), lNan = VehicleCamRules.lead(Double.NaN, 1, 0, 0, 0, 0);
        check("lead: within MAX_LEAD unchanged", lIn[0] == 0.1 && lIn[1] == 10 && lIn[2] == 0.1 && lIn[3] == 0, "");
        check("lead: ahead and moving on -> on the circle, outward trend dropped", Math.abs(lAhead[0] - VehicleCamRules.MAX_LEAD) < 1e-12 && lAhead[1] == 0, lAhead[0] + " " + lAhead[1]);
        check("lead: behind (speeding up) -> on the circle, trend kept", Math.abs(lBehind[0] + VehicleCamRules.MAX_LEAD) < 1e-12 && lBehind[1] == 10, lBehind[0] + " " + lBehind[1]);
        check("lead: off to the side (a turn) -> on the circle, trend along it kept", Math.abs(lSide[2] - VehicleCamRules.MAX_LEAD) < 1e-12 && lSide[1] == 10 && lSide[3] == 0, "");
        double[] lMix = VehicleCamRules.lead(0.5, 10, 0, 5, 0, 0);
        check("lead: ahead with a sideways trend -> only the outward part dropped", lMix[1] == 0 && lMix[3] == 5, lMix[1] + " " + lMix[3]);
        check("lead: NaN passes through", Double.isNaN(lNan[0]) && lNan[1] == 1, "");
        check("lead: MAX_LEAD over the drawing jitter (0.18 m), under the review's 0.4 m", VehicleCamRules.MAX_LEAD > 0.18 && VehicleCamRules.MAX_LEAD <= 0.4, "");
        // ---- CAM-1b: occlusion distance
        double[] c0 = VehicleCamRules.clip(Double.NaN, Double.NaN, 11.6, 0.05);
        check("clip: first frame at the allowed distance", c0[0] == 11.6 && c0[1] == 0, "");
        double[] c1 = VehicleCamRules.clip(11.6, 0, 7.0, 0.05);
        check("clip: nearer -> there at once, hold starts", c1[0] == 7.0 && c1[1] == VehicleCamRules.CLIP_HOLD, "");
        double[] c2 = VehicleCamRules.clip(7.0, VehicleCamRules.CLIP_HOLD, 11.6, 0.05);
        check("clip: farther during the hold -> stays", c2[0] == 7.0 && c2[1] < VehicleCamRules.CLIP_HOLD && c2[1] > 0, "");
        double cur = 7.0, hold = 0; boolean beyond = false, monotone = true;
        for (int i = 0; i < 300; i++) { double[] c = VehicleCamRules.clip(cur, hold, 11.6, 0.05); if (c[0] > 11.6) beyond = true; if (c[0] < cur) monotone = false; cur = c[0]; hold = c[1]; }
        check("clip: eases back out, never past allowed", !beyond && monotone && Math.abs(cur - 11.6) < 0.01, String.format("%.3f", cur));
        // grazing: allowed flickers 11.6 / 9.0 every other frame -> the camera may not follow every flicker out
        cur = Double.NaN; hold = 0; double prevOut = Double.NaN, jumpSq = 0; int nj = 0; boolean violated = false;
        for (int i = 0; i < 200; i++) {
            double allowed = (i % 2 == 0) ? 11.6 : 9.0;
            double[] c = VehicleCamRules.clip(cur, hold, allowed, 1 / 22.0);
            if (c[0] > allowed + 1e-9) violated = true;
            if (i > 20 && !Double.isNaN(prevOut)) { jumpSq += (c[0] - prevOut) * (c[0] - prevOut); nj++; }
            prevOut = c[0]; cur = c[0]; hold = c[1];
        }
        double flick = Math.sqrt(jumpSq / nj);
        System.out.printf("CLIP flicker 11.6/9.0 each frame -> frame-to-frame change rms %.3f m (raw 2.600)%n", flick);
        check("clip: grazing flicker damped (<= 0.1 of raw)", flick <= 0.1 * 2.6, String.format("%.3f", flick));
        check("clip: hold long enough for bumpy ground (>= 0.8 s), ease-out not instant", VehicleCamRules.CLIP_HOLD >= 0.8 && VehicleCamRules.TAU_CLIP_OUT >= 0.3, "");
        check("clip: never behind what the rays allow", !violated, "");
        double[] cnan = VehicleCamRules.clip(5, 0.1, Double.NaN, 0.05);
        check("clip: NaN allowed leaves it", cnan[0] == 5, "");
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
    }
}
'''

OLD_SHAKE = [
    (r"return Math\.min\(BUMP_MAX_DEG, r \* 0\.12 \+ 0\.01 \* e\);", "return Math.min(1.2, r * 0.6) + 0.04 * e;"),
    (r"BUMP_HZ = 2\.6", "BUMP_HZ = 7.48"),
]

OLD_DT = [
    # CAM-1b as reviewed (8.4 high): the tracker stepped over the frame time capped at 0.1 s
    (r"return new double\[\]\{real, Math\.min\(DT_MAX, real\)\};", "return new double[]{Math.min(DT_MAX, real), Math.min(DT_MAX, real)};"),
]

OLD_LEAD = [
    # CAM-1b as reviewed (8.4 medium): nothing held the pivot near the hull
    (r"if \(!\(d > MAX_LEAD\)\) return new double\[\]\{x, vx, z, vz\};", "if (true) return new double[]{x, vx, z, vz};"),
]

OLD_FOLLOW = [
    # CAM-1 followed the drawn hull directly: the tracker returns the measurement
    (r"double pred = level \+ trend \* dt;", "if (true) return new double[]{meas, 0};\n        double pred = level + trend * dt;"),
]

MUTATIONS = [
    ("holt without the trend", r"double pred = level \+ trend \* dt;", "double pred = level;"),
    ("holt follows the measurement", r"double next = pred \+ a \* \(meas - pred\);", "double next = meas;"),
    ("holt position too slow", r"TAU_POS = 0\.15", "TAU_POS = 0.9"),
    ("holt velocity as first chosen (0.35)", r"TAU_VEL = 0\.15", "TAU_VEL = 0.35"),
    ("holt position too fast", r"TAU_POS = 0\.15", "TAU_POS = 0.01"),
    ("holt no snap", r"Math\.abs\(meas - level\) > SNAP\) return new double\[\]\{meas, 0\};", "false) return new double[]{meas, 0};"),
    ("holt dt 0 steps anyway", r"if \(!\(dt > 0\) \|\| !\(tauPos > 0\) \|\| !\(tauVel > 0\)\) return new double\[\]\{level, trend\};", "if (!(tauPos > 0)) return new double[]{level, trend}; if (!(dt > 0)) dt = 0.05;"),
    ("frameDt capped for the tracker too (8.4 high)", r"return new double\[\]\{real, Math\.min\(DT_MAX, real\)\};", "return new double[]{Math.min(DT_MAX, real), Math.min(DT_MAX, real)};"),
    ("frameDt first frame steps", r"if \(lastNanos == 0 \|\| nowNanos <= lastNanos\)", "if (nowNanos <= lastNanos)"),
    ("no lead clamp (8.4 medium)", r"if \(!\(d > MAX_LEAD\)\) return new double\[\]\{x, vx, z, vz\};", "if (true) return new double[]{x, vx, z, vz};"),
    ("lead keeps the push", r"if \(out > 0\) \{", "if (false) {"),
    ("lead drops the whole trend", r"vx -= out \* ux;\s*vz -= out \* uz;", "vx = 0; vz = 0;"),
    ("lead 1 m", r"MAX_LEAD = 0\.3;", "MAX_LEAD = 1.0;"),
    ("holt velocity 0.25 (8.4 low)", r"TAU_VEL = 0\.15", "TAU_VEL = 0.25"),
    ("clip pulls in slowly", r"if \(allowed < cur\) return new double\[\]\{allowed, CLIP_HOLD\};", "if (allowed < cur) return new double[]{smooth(cur, allowed, dt, TAU_CLIP_OUT), CLIP_HOLD};"),
    ("clip no hold", r"if \(left > 0\) return", "if (false) return"),
    ("clip hold too short", r"CLIP_HOLD = 1\.2", "CLIP_HOLD = 0.05"),
    ("clip lets out at once", r"return new double\[\]\{Math\.min\(allowed, smooth\(cur, allowed, dt, TAU_CLIP_OUT\)\), 0\};", "return new double[]{allowed, 0};"),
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
    if "--old-follow" in sys.argv:
        t = base
        for a, b in OLD_FOLLOW:
            t, n = re.subn(a, b, t)
            assert n == 1, a
        out, err = run(t)
        print(out or err)
        print("REGRESSION direct follow (CAM-1):", "fails as expected" if failed(out) else "PASSES (bad: the test does not catch the old follow)")
        return
    for flag, subs, what in (("--old-dt", OLD_DT, "tracker on the capped frame time (CAM-1b 8.4 high)"),
                             ("--old-lead", OLD_LEAD, "no lead clamp (CAM-1b 8.4 medium)")):
        if flag in sys.argv:
            t = base
            for a, b in subs:
                t, n = re.subn(a, b, t)
                assert n == 1, a
            out, err = run(t)
            print(out or err)
            print("REGRESSION " + what + ":", "fails as expected" if failed(out) else "PASSES (bad: the test does not catch it)")
            return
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
