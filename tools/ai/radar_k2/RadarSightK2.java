package com.yourname.radaraddon.sensor;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Random;

/**
 * /radarsight terrain return vs the K2 clutter rays. Compiles against the real sensor package.
 * Prints one line per failed check, then PASS/FAIL; exit 1 on any failure.
 */
public final class RadarSightK2 {
    private static final int AZ = ClutterSample.AZ_BINS;
    private static final int RNG = ClutterSample.RNG_BINS;
    private static Method hitM;
    private static Method elM;
    private static int checks;
    private static int frameChecks;
    private static int fails;
    private static int hillHits;
    private static int hillMiss;
    private static final StringBuilder notes = new StringBuilder();

    private RadarSightK2() {}

    public static void main(String[] args) throws Exception {
        hitM = RadarKernelWork.class.getDeclaredMethod("firstHit",
                SensorSnapshot.class, RadarQuery.class, double.class, double.class, double[].class);
        hitM.setAccessible(true);
        elM = RadarKernelWork.class.getDeclaredMethod("sampleEl", RadarQuery.class, int.class, int.class);
        elM.setAccessible(true);

        SensorSnapshot ring = ring(5000.0, 7000.0, 900);
        scene("ring-pencil48", ring, q(48, false, 8000, 180, 0));
        scene("ring-fan48", ring, q(48, true, 8000, 180, 0));
        // B=24 has no sample inside 5000..7000; use the K2 2b ring that covers its 4683 sample.
        SensorSnapshot thick = ring(4675.424671611234, 8025.424671611234, 1006);
        scene("ring-fan24", thick, q(24, true, 8000, 180, 0));
        SensorSnapshot nearRing = ring(178.0, 2008.0, 260);
        scene("ring-fan8-2000", nearRing, q(8, true, 2000, 180, 0));

        SensorSnapshot hills = hills(7L, 300);
        Random rnd = new Random(20261016L);
        int[] budgets = {8, 24, 48};
        double[] ranges = {480, 1500, 2000};
        double[] halves = {180, 60, 20, 5};
        for (int i = 0; i < 72; i++) {
            int b = budgets[i % 3];
            boolean fan = (i / 3) % 2 == 0;
            double range = ranges[(i / 6) % 3];
            double half = halves[(i / 18) % 4];
            RadarQuery q = q(b, fan, range, half, rnd.nextDouble() * 360.0);
            q.dwellPaint = rnd.nextBoolean();
            if (q.dwellPaint) q.prevHeadingDeg = q.headingDeg - 10.0 - rnd.nextDouble() * 40.0;
            if (rnd.nextInt(4) == 0) {
                q.pitchDeg = -3.0 - rnd.nextDouble() * 4.0;
                q.lookDown = true;
                q.oy = 140;
            }
            scene("hills#" + i, hills, q);
        }

        // No dwell bin at all: the clutter map is empty, /radarsight still gets a one-ray return.
        RadarQuery none = q(48, false, 2000, 1.0, 0.0);
        ClutterRayPlan nonePlan = RadarKernelWork.clutterPlan(none, AZ);
        SensorSnapshot wall = ring(600.0, 900.0, 140);
        float r0 = RadarKernelWork.firstReturn(wall, none, 0.0, 0.0);
        if (nonePlan.rays != 0) fail("nodwell expected 0 rays, got " + nonePlan.rays);
        if (!(r0 >= 600.0f && r0 <= 900.0f)) fail("nodwell first return " + r0 + " not inside 600..900");
        notes.append("nodwell rays=0 firstReturn=").append(r0).append('\n');

        long t = timing(hills);
        System.out.print(notes);
        System.out.println("firstReturn median ns " + t);
        System.out.println("checks " + checks + " frame " + frameChecks + " fails " + fails
                + " hills hit " + hillHits + " miss " + hillMiss);
        if (fails > 0 || checks == 0 || frameChecks == 0 || hillHits == 0 || hillMiss == 0) {
            System.out.println("FAIL radarsight-k2");
            System.exit(1);
        }
        System.out.println("PASS radarsight-k2");
    }

    /** Every azimuth bin and every planned elevation, plus a cross-check against the real clutter map. */
    private static void scene(String name, SensorSnapshot snap, RadarQuery q) throws Exception {
        ClutterRayPlan plan = RadarKernelWork.clutterPlan(q, AZ);
        RadarFrame frame = RadarKernelWork.query(snap, q);
        int[] minBin = new int[AZ];
        Arrays.fill(minBin, Integer.MAX_VALUE);
        for (ClutterSample s : frame.clutter) minBin[s.az()] = Math.min(minBin[s.az()], s.rng());
        int els = Math.max(1, plan.elSamples);
        int sceneHits = 0;
        int firstBad = -1;
        for (int a = 0; a < AZ; a++) {
            double az = (a + 0.5) * (360.0 / AZ);
            int want = Integer.MAX_VALUE;
            for (int e = 0; e < els; e++) {
                double el = (double) elM.invoke(null, q, e, els);
                double k2 = (double) hitM.invoke(null, snap, q, az, el, plan.ranges.length > 0
                        ? plan.ranges : oneRay(q, plan));
                float expect = k2 <= 0 || k2 >= q.maxRange ? -1f : (float) k2;
                float got = RadarKernelWork.firstReturn(snap, q, az, el);
                checks++;
                if (Float.compare(got, expect) != 0) {
                    if (firstBad < 0) {
                        firstBad = a;
                        fail(name + " az " + a + " el " + fmt(el) + " radarsight " + got + " != K2 " + expect);
                    }
                    continue;
                }
                if (name.startsWith("hills")) {
                    if (got > 0) hillHits++;
                    else hillMiss++;
                }
                if (got > 0) {
                    sceneHits++;
                    want = Math.min(want, SensorMath.clampi((int) (got / q.maxRange * RNG), 0, RNG - 1));
                }
            }
            if (!leader(plan, a)) continue;
            frameChecks++;
            int have = minBin[a];
            if (want == Integer.MAX_VALUE) {
                if (have != Integer.MAX_VALUE) fail(name + " az " + a + " map has bin " + have + " but no return");
            } else if (have != Integer.MAX_VALUE && have != want) {
                fail(name + " az " + a + " map first bin " + have + " != radarsight bin " + want);
            }
        }
        if (name.startsWith("ring")) {
            notes.append(name).append(" N=").append(plan.rays).append(" s=").append(plan.stepsPerRay)
                    .append(" hits=").append(sceneHits).append(" bin0=")
                    .append(minBin[0] == Integer.MAX_VALUE ? -1 : minBin[0]).append('\n');
            for (int a = 0; a < AZ; a++) {
                if (minBin[a] == Integer.MAX_VALUE) {
                    fail(name + " az " + a + " has no clutter");
                    break;
                }
            }
        }
    }

    /** Azimuth bins whose own ray fills the clutter map (decimated groups copy the leader's ray). */
    private static boolean leader(ClutterRayPlan plan, int a) {
        for (int g = 0; g < plan.azimuths.length; g += plan.azStride) {
            if (plan.azimuths[g] == a) return true;
        }
        return false;
    }

    private static double[] oneRay(RadarQuery q, ClutterRayPlan plan) {
        return ClutterRayPlan.of(plan.budget, 1, plan.baseStep, q.maxRange, new int[]{0}).ranges;
    }

    private static long timing(SensorSnapshot snap) {
        RadarQuery q = q(48, true, 8000, 40, 30);
        for (int i = 0; i < 2000; i++) RadarKernelWork.firstReturn(snap, q, i % 360, 0.0);
        long[] ns = new long[2000];
        for (int i = 0; i < ns.length; i++) {
            long t0 = System.nanoTime();
            RadarKernelWork.firstReturn(snap, q, i % 360, 0.0);
            ns[i] = System.nanoTime() - t0;
        }
        Arrays.sort(ns);
        return ns[ns.length / 2];
    }

    private static void fail(String msg) {
        fails++;
        if (fails <= 20) System.out.println(msg);
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    static RadarQuery q(int budget, boolean fan, double maxRange, double halfAz, double heading) {
        RadarQuery q = new RadarQuery();
        q.oy = 80;
        q.seaLevel = 63;
        q.headingDeg = heading;
        q.halfAzDeg = halfAz;
        q.rayBudget = budget;
        q.maxRange = maxRange;
        q.dwellPaint = false;
        q.pitchDeg = 0;
        q.lookDown = false;
        q.elPattern = fan ? RadarQuery.EL_FAN : RadarQuery.EL_PENCIL;
        return q;
    }

    /** Same ring as K2 2a: inside r0..outer is sea+60, the rest unknown. */
    static SensorSnapshot ring(double r0, double outer, int half) {
        int sea = 63;
        int side = half * 2 + 1;
        short[] h = new short[side * side];
        short high = (short) (sea + 60 + 1);
        for (int cz = 0; cz < side; cz++) {
            for (int cx = 0; cx < side; cx++) {
                double x = (cx - half) * 8.0 + 4.0;
                double z = (cz - half) * 8.0 + 4.0;
                double r = Math.hypot(x, z);
                if (r >= r0 && r <= outer) h[cz * side + cx] = high;
            }
        }
        return new SensorSnapshot(0, 1, 0, 0, 0, 1, sea, new SensorBody[0],
                new SensorHeightGrid(0, 0, half, sea, h), new SensorJamSource[0]);
    }

    /** Known sea everywhere plus seeded cone hills of mixed size and height out to ~2.3 km. */
    static SensorSnapshot hills(long seed, int half) {
        int sea = 63;
        int side = half * 2 + 1;
        short[] h = new short[side * side];
        Random rnd = new Random(seed);
        int n = 40;
        double[] hx = new double[n], hz = new double[n], hr = new double[n], hh = new double[n];
        for (int i = 0; i < n; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2.0;
            double dist = 60.0 + rnd.nextDouble() * 2200.0;
            hx[i] = Math.cos(ang) * dist;
            hz[i] = Math.sin(ang) * dist;
            hr[i] = 24.0 + rnd.nextDouble() * 220.0;
            hh[i] = 4.0 + rnd.nextDouble() * 130.0;
        }
        for (int cz = 0; cz < side; cz++) {
            for (int cx = 0; cx < side; cx++) {
                double x = (cx - half) * 8.0 + 4.0;
                double z = (cz - half) * 8.0 + 4.0;
                double top = sea;
                for (int i = 0; i < n; i++) {
                    double d = Math.hypot(x - hx[i], z - hz[i]);
                    if (d < hr[i]) top = Math.max(top, sea + hh[i] * (1.0 - d / hr[i]));
                }
                h[cz * side + cx] = (short) ((int) Math.round(top) + 1);
            }
        }
        return new SensorSnapshot(0, 1, 0, 0, 0, 1, sea, new SensorBody[0],
                new SensorHeightGrid(0, 0, half, sea, h), new SensorJamSource[0]);
    }
}
