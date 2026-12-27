package com.yourname.radaraddon.limb.core;

import com.yourname.radaraddon.limb.LimbKinematics;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

/** Pure JVM test. Use the same CoreSim and this source against both revisions to diff --poses. */
public final class StrideSearchTest {
    private static final double[] COM = {-16.57010582, -.48412698, .49470899};

    private static CoreLeg[] legs(int count) {
        double[][] bases = {{-22,-3,-3}, {-22,-3,3}, {-11,-3,-4}, {-11,-3,4}};
        CoreLeg[] legs = new CoreLeg[count];
        for (int i = 0; i < count; i++) {
            int s = i == 0 || i == 3 ? -1 : 0;
            int[][] h = {{1,s,-1,2,0}, {4,s,-1,2,0}, {7,s,-1,2,0}};
            legs[i] = new CoreLeg(bases[i], i % 2 == 0 ? 2 : 0, LimbKinematics.mounted(h, s == -1 ? -45 : 45),
                    new int[]{13,s,-1}, false);
        }
        return legs;
    }

    private static void poses() {
        for (int count = 3; count <= 4; count++) {
            CoreLeg[] legs = legs(count);
            CorePlanner planner = new CorePlanner(legs, COM, CoreSim.S50_HULL, LimbKinematics.forward(1));
            for (double[] direction : new double[][]{{-1,0,0},{0,0,-1},{1,0,0},{-3,0,-4},{1,0,1}}) {
                planner.setDirection(COM, direction);
                System.out.print(planner.strideMax + " " + planner.vMax + " " + Arrays.toString(planner.group));
                for (int i = 0; i < legs.length; i++)
                    System.out.print(" " + legs[i].standOut + " " + Arrays.toString(planner.home(i)));
                System.out.println();
            }
        }
    }

    /** Unculled point/box reference: all points, including repeated joints and the last endpoint. */
    private static double brute(double[][] p, double r, double[][] boxes, double[] hip, double skip) {
        double worst = 0;
        double[] q = new double[3];
        for (int i = 1; i < p.length; i++) {
            int n = Math.max(1, (int) Math.ceil(CoreClip.dist(p[i - 1], p[i]) * CoreClip.SAMPLE));
            for (int j = 0; j <= n; j++) {
                double f = j / (double)n;
                for (int k = 0; k < 3; k++) q[k] = p[i-1][k] + (p[i][k] - p[i-1][k]) * f;
                if (hip != null && CoreClip.sq(q[0]-hip[0]) + CoreClip.sq(q[1]-hip[1])
                        + CoreClip.sq(q[2]-hip[2]) < skip * skip) continue;
                for (double[] b : boxes) {
                    double distance2 = 0, inside = Double.POSITIVE_INFINITY;
                    for (int k = 0; k < 3; k++) {
                        double margin = Math.min(q[k] - b[k], b[k+3] - q[k]);
                        inside = Math.min(inside, margin);
                        if (margin < 0) distance2 += margin * margin;
                    }
                    worst = Math.max(worst, distance2 > 0 ? r - Math.sqrt(distance2) : r + inside);
                }
            }
        }
        return worst;
    }

    private static void compareClips() {
        Random rng = new Random(108);
        for (int j = 0; j < 2000; j++) {
            double offset = j % 3 == 0 ? 0 : j % 3 == 1 ? 29_900_000 : -29_900_000;
            double[][] p = new double[2 + rng.nextInt(4)][3];
            for (double[] v : p)
                for (int k = 0; k < 3; k++) v[k] = offset + rng.nextDouble() * 12;
            if (j % 5 == 0) p[1] = p[0];
            double[][] boxes = new double[rng.nextInt(32)][6];
            for (double[] b : boxes)
                for (int k = 0; k < 3; k++) {
                    b[k] = offset + rng.nextInt(16) - 2;
                    b[k+3] = b[k] + rng.nextInt(5);
                }
            double[] hip = j % 2 == 0 ? null : p[0];
            double skip = j % 3 == 0 ? Math.sqrt(3) : .9, r = .5 + .5 * (j % 3);
            double depth = brute(p, r, boxes, hip, skip);
            if (depth != CoreClip.hull(p, r, boxes, hip, skip)
                    || CoreClip.clipsHull(p, r, boxes, hip, skip, CorePlanner.CLIP_OK) != (depth > CorePlanner.CLIP_OK)
                    || CoreClip.clipsHull(p, r, boxes, hip, skip, depth))
                throw new AssertionError("clip mismatch " + j);
        }
        System.out.println("2000 unculled depth, collision and exact threshold comparisons passed");
    }

    public static void main(String[] args) {
        if (Arrays.asList(args).contains("--poses")) {
            poses();
            return;
        }
        double[] ms = new double[13];
        long[] bytes = new long[ms.length];
        var mx = java.lang.management.ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long thread = Thread.currentThread().getId();
        for (int i = 0; i < ms.length; i++) {
            CoreLeg[] legs = legs(4);
            long before = mx.getThreadAllocatedBytes(thread);
            long start = System.nanoTime();
            var p = new CorePlanner(legs, COM, CoreSim.S50_HULL, LimbKinematics.forward(1));
            ms[i] = (System.nanoTime() - start) / 1e6;
            bytes[i] = mx.getThreadAllocatedBytes(thread) - before;
            if (!(Math.abs(p.strideMax - 3.5652) < .00005) || !Arrays.equals(p.group, new int[]{1,0,0,1}))
                throw new AssertionError("S50 geometry " + p.strideMax);
        }
        double cold = ms[0];
        Arrays.sort(ms, 4, ms.length);
        Arrays.sort(bytes, 4, bytes.length);
        System.out.printf(Locale.ROOT, "S50 CorePlanner boxes=%d cold=%.2fms median=%.2fms alloc=%d bytes%n",
                CoreSim.S50_HULL.length, cold, ms[8], bytes[8]);
        if (!Arrays.asList(args).contains("--timing-only")) compareClips();
    }
}
